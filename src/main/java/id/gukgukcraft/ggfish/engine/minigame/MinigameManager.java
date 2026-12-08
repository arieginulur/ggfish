package id.gukgukcraft.ggfish.engine.minigame;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.api.event.GGFishLineSnapEvent;
import id.gukgukcraft.ggfish.config.MainSettings.MinigameHudMode;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.config.model.Enums.DepthLayer;
import id.gukgukcraft.ggfish.config.model.Enums.FishNature;
import id.gukgukcraft.ggfish.config.model.WeightTier;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.PlayerSettingsEnums.ControlMode;
import id.gukgukcraft.ggfish.database.model.RigLoadout;
import id.gukgukcraft.ggfish.engine.loot.LootEngine;
import id.gukgukcraft.ggfish.engine.loot.RolledFish;
import id.gukgukcraft.ggfish.engine.minigame.FishingSession.FightPhase;
import id.gukgukcraft.ggfish.engine.minigame.FishingSession.Stage;
import id.gukgukcraft.ggfish.engine.visual.BobberAnimator;
import id.gukgukcraft.ggfish.engine.visual.CatchRevealAnimator;
import id.gukgukcraft.ggfish.engine.visual.FishingSoundEngine;
import id.gukgukcraft.ggfish.engine.visual.HudRenderer;
import id.gukgukcraft.ggfish.engine.zone.ZoneEngine;
import id.gukgukcraft.ggfish.engine.zone.ZoneResult;
import id.gukgukcraft.ggfish.mechanics.progression.XpScaler;
import id.gukgukcraft.ggfish.mechanics.rig.DurabilityService;
import id.gukgukcraft.ggfish.mechanics.rig.RigBalanceEvaluator;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Orkestrator seluruh sesi memancing aktif (tick 1-tick sync):
 * Casting → Waiting (+ Active Retrieve Lure) → Nibble → Strike (Perfect Hook-Set) → Tactical Fight → Catch / Escape / Line Snap.
 */
public final class MinigameManager {

    @FunctionalInterface
    public interface CatchCompletionHandler {
        void onCatch(
            Player player,
            PlayerProfile profile,
            RolledFish fish,
            RigBalanceEvaluator.Assessment rig,
            id.gukgukcraft.ggfish.config.model.ZoneDefinition zone,
            Location bobberLoc
        );
    }

    private static final double DT = 0.05; // 1 tick = 0.05 detik
    private static final int APPROACH_TRAIL_TICKS = 44; // 2.2 detik riak ikan mendekat
    private static final int STRIKE_WINDOW_TICKS = 34;  // 1.7 detik
    private static final int PERFECT_HOOK_TICKS = 11;   // 0.55 detik pertama
    private static final double SLACK_GRACE_SECONDS = 2.4;

    private final GGFish plugin;
    private final CatchRevealAnimator catchRevealAnimator;
    private final ConcurrentHashMap<UUID, FishingSession> sessions = new ConcurrentHashMap<>();
    private CatchCompletionHandler catchCompletionHandler;

    public MinigameManager(GGFish plugin, CatchRevealAnimator catchRevealAnimator) {
        this.plugin = plugin;
        this.catchRevealAnimator = catchRevealAnimator;
        this.catchCompletionHandler = this::defaultCatchCompletion;
    }

    public void setCatchCompletionHandler(CatchCompletionHandler handler) {
        if (handler != null) this.catchCompletionHandler = handler;
    }

    public Optional<FishingSession> getSession(UUID playerUuid) {
        return Optional.ofNullable(sessions.get(playerUuid));
    }

    public boolean hasActiveSession(UUID playerUuid) {
        return sessions.containsKey(playerUuid);
    }

    public boolean isInFight(UUID playerUuid) {
        FishingSession s = sessions.get(playerUuid);
        return s != null && s.stage() == Stage.FIGHTING;
    }

    public boolean needsDismountLock(UUID playerUuid) {
        FishingSession s = sessions.get(playerUuid);
        return s != null && s.needsBoatDismountLock();
    }

    public void startSession(Player player, FishHook hook, int rigSlot, PlayerProfile profile, RigBalanceEvaluator.Assessment rig) {
        cancelSession(player.getUniqueId(), false);

        // Nonaktifkan gigitan acak vanilla agar GGFish mengontrol Nibble → Strike 100%
        // Wajib setMaxWaitTime dulu sebelum setMinWaitTime agar tidak melanggar Preconditions CraftFishHook
        hook.setMaxWaitTime(60000);
        hook.setMinWaitTime(60000);

        // Skala jarak lempar ringan berdasarkan kelas Rod (max-weight)
        double rodWeight = rig.rod() != null ? rig.rod().maxWeightKg() : 5.0;
        double castBoost = 1.0 + Math.min(0.32, (rodWeight / 45.0) * 0.30);
        hook.setVelocity(hook.getVelocity().multiply(castBoost));

        boolean bedrock = plugin.getHookManager().platform().isBedrock(player);
        ControlMode effectiveControl = profile.effectiveControlMode(bedrock);

        FishingSession session = new FishingSession(
            player.getUniqueId(), hook, rigSlot, rig, effectiveControl, bedrock
        );
        session.setHoldingSneak(player.isSneaking());
        sessions.put(player.getUniqueId(), session);
    }

    /** Dipanggil saat pemain menekan Right-Click (PlayerFishEvent.State.REEL_IN). */
    public boolean handleReelInAttempt(Player player) {
        FishingSession session = sessions.get(player.getUniqueId());
        if (session == null) return false;

        switch (session.stage()) {
            case FIGHTING -> {
                // Jangan biarkan bobber ditarik pulang selama duel aktif!
                return true;
            }
            case STRIKE -> {
                if (plugin.getAntiMacroService() != null) {
                    plugin.getAntiMacroService().recordHookSetReaction(player, session.strikeReactionMs());
                }
                boolean perfect = session.strikeTicksElapsed() <= PERFECT_HOOK_TICKS;
                beginFight(player, session, perfect);
                return true; // Cancel vanilla REEL_IN agar bobber tetap di air
            }
            case NIBBLE -> {
                player.sendActionBar(plugin.getConfigManager().messages().parse(
                    "<yellow>Terlalu cepat!</yellow> <gray>Tunggu hingga <gold>STRIKE!</gold></gray>"
                ));
                FishingSoundEngine.playTooEarly(player);
                cancelSession(player.getUniqueId(), false);
                return false;
            }
            default -> {
                // Tarik pulang normal saat CASTING / WAITING
                cancelSession(player.getUniqueId(), false);
                return false;
            }
        }
    }

    public void handleLureActiveRetrieve(Player player) {
        FishingSession session = sessions.get(player.getUniqueId());
        if (session == null || session.stage() != Stage.WAITING || !session.isLureRig()) return;
        if (!session.canTriggerLureRetrieve()) return;

        FishHook hook = session.hook();
        if (hook == null || !hook.isValid()) return;

        // Jika Lure sudah dekat dengan pemain tanpa sambaran -> tarik pulang diam-diam (tanpa teks!)
        if (hook.getLocation().distanceSquared(player.getLocation()) < 7.84) { // < 2.8 blok
            cancelSession(player.getUniqueId(), true);
            return;
        }
        session.markLureRetrieved();
        BobberAnimator.playLureRetrievePull(player, hook);

        // Gaya Fishing Planet: peluang sambaran predator diuji per tarikan Lure (bukan langsung dapat tiap lemparan!)
        if (!session.isDeadWater() && session.fish() != null) {
            if (ThreadLocalRandom.current().nextDouble() < session.lureAmbushChance()) {
                triggerStrike(player, session);
            }
        }
    }

    // ------------------------------------------------------------------ 1-tick loop

    public void tickAll() {
        Iterator<Map.Entry<UUID, FishingSession>> it = sessions.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, FishingSession> entry = it.next();
            UUID uuid = entry.getKey();
            FishingSession session = entry.getValue();

            Player player = Bukkit.getPlayer(uuid);
            FishHook hook = session.hook();
            if (player == null || !player.isOnline() || player.isDead()
                || hook == null || !hook.isValid() || !hook.getWorld().equals(player.getWorld())) {
                cleanupSessionVisuals(player, session, false);
                it.remove();
                continue;
            }

            session.incrementTicks();

            switch (session.stage()) {
                case CASTING -> tickCasting(player, session);
                case WAITING -> tickWaiting(player, session);
                case NIBBLE -> tickNibble(player, session);
                case STRIKE -> tickStrike(player, session);
                case FIGHTING -> tickFight(player, session);
            }
        }
    }

    private void tickCasting(Player player, FishingSession session) {
        FishHook hook = session.hook();
        if (session.stageTicks() > 120) { // 6 detik tidak menyentuh air
            cancelSession(player.getUniqueId(), true);
            return;
        }
        boolean landedInWater = hook.isInWater() || ZoneEngine.isWaterBlock(hook.getLocation().getBlock());
        if (!landedInWater) return;

        int level = plugin.getPlayerDataCache().get(player.getUniqueId())
            .map(PlayerProfile::fishingLevel).orElse(1);
        ZoneResult zoneRes = plugin.getZoneEngine().evaluate(player, hook.getLocation(), level);
        if (zoneRes.isBlocked()) {
            plugin.getConfigManager().messages().send(player, "zone.blocked",
                Placeholder.unparsed("reason", zoneRes.blockReason()));
            cancelSession(player.getUniqueId(), true);
            return;
        }

        DepthLayer effectiveDepth = plugin.getDepthSelector().resolveEffective(
            player.getUniqueId(), Math.max(1, zoneRes.water().depth())
        );
        session.setZoneResult(zoneRes);
        session.setEffectiveDepth(effectiveDepth);

        // Pre-roll ikan saat bobber mendarat (strict zona & rig — jika tidak cocok, bobber mengapung diam tanpa teks!)
        Location hookLoc = hook.getLocation();
        String zoneId = zoneRes.zone() != null ? zoneRes.zone().id() : null;
        var forecastSlot = plugin.getForecastService().currentForecast(zoneRes.zone());
        double eventWeightMod = plugin.getEventManager().weightBonusMultiplierAt(hookLoc, zoneId);
        double eventBiteMod = plugin.getEventManager().biteSpeedMultiplierAt(hookLoc, zoneId);
        Set<String> activeEventFish = plugin.getEventManager().activeEventFishIdsAt(hookLoc, zoneId);

        var auraCfg = plugin.getConfigManager().settings().auraSkills();
        var skills = plugin.getHookManager().skills();
        double auraLuckBonus = (auraCfg.enabled() && skills.isAvailable())
            ? auraCfg.computeLuckBonus(skills.getLuckStat(player))
            : 0.0;

        LootEngine.Context lootCtx = new LootEngine.Context(
            zoneRes.zone(),
            LootEngine.inferWaterType(hookLoc),
            zoneRes.water(),
            effectiveDepth,
            LootEngine.detectWeather(player.getWorld()),
            session.rig(),
            forecastSlot.weightBonus() * eventWeightMod,
            plugin.getFishingClock().currentMinuteOfDay(),
            activeEventFish,
            auraLuckBonus
        );
        Optional<RolledFish> preRolled = plugin.getLootEngine().roll(lootCtx);
        if (preRolled.isEmpty()) {
            // Zona tidak dikenal / tidak ada ikan yang cocok untuk Rig ini -> bobber mengapung tenang tanpa pemberitahuan!
            session.setFish(null);
            session.setDeadWater(true);
            session.setWaitTicksRemaining(Integer.MAX_VALUE);
            session.setStage(Stage.WAITING);
            BobberAnimator.playSplashdown(player, hook, effectiveDepth);
            HudRenderer.showWaitingActionBar(player, session, session.isLureRig(), session.isBedrock());
            return;
        }
        RolledFish targetFish = preRolled.get();
        session.setFish(targetFish);
        session.setDeadWater(false);

        // Variasi durasi tunggu autentik (Young cepat -> Unique & Apex Event penuh ketegangan)
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double baseWaitSec;
        if (targetFish.definition().eventOnly()) {
            baseWaitSec = rng.nextDouble(25.0, 40.0);
        } else {
            baseWaitSec = switch (targetFish.weightTier()) {
                case YOUNG -> rng.nextDouble(7.0, 12.0);
                case COMMON -> rng.nextDouble(10.0, 18.0);
                case TROPHY -> rng.nextDouble(16.0, 25.0);
                case UNIQUE -> rng.nextDouble(22.0, 34.0);
            };
        }
        double speedMod = Math.max(0.65, session.rig().totalLureSpeed() * forecastSlot.biteSpeedBonus() * eventBiteMod);
        int waitTicks = Math.max(APPROACH_TRAIL_TICKS + 25, (int) Math.round(Math.max(5.5, baseWaitSec / speedMod) * 20.0));
        session.setWaitTicksRemaining(waitTicks);

        // Peluang sambaran per tarikan Lure (rata-rata 1–4 lemparan seperti Fishing Planet!)
        double baseAmbush = targetFish.definition().eventOnly()
            ? 0.075
            : switch (targetFish.weightTier()) {
                case YOUNG -> 0.22;
                case COMMON -> 0.18;
                case TROPHY -> 0.13;
                case UNIQUE -> 0.09;
            };
        double ambushChance = Math.max(0.05, Math.min(0.34, baseAmbush * Math.min(1.45, speedMod)));
        session.setLureAmbushChance(ambushChance);

        session.setApproachAngle(rng.nextDouble(0.0, Math.PI * 2.0));
        session.setStage(Stage.WAITING);

        BobberAnimator.playSplashdown(player, hook, effectiveDepth);
        HudRenderer.showWaitingActionBar(player, session, session.isLureRig(), session.isBedrock());
    }

    private void tickWaiting(Player player, FishingSession session) {
        if (session.isLureRig()) {
            // Lure tidak disambar jika didiamkan di air — hanya menyambar saat Active Retrieve!
            if (session.stageTicks() % 20 == 0) {
                HudRenderer.showWaitingActionBar(player, session, true, session.isBedrock());
            }
            return;
        }
        if (session.isDeadWater()) {
            // Bobber mengapung tenang selamanya di perairan kosong / rig salah
            return;
        }

        int remaining = session.waitTicksRemaining() - 1;
        session.setWaitTicksRemaining(remaining);

        if (remaining <= APPROACH_TRAIL_TICKS && remaining > 0 && remaining % 2 == 0) {
            BobberAnimator.playPreBiteRipple(
                player, session.hook(), session.approachAngle(), remaining, APPROACH_TRAIL_TICKS
            );
        }

        if (remaining <= 0) {
            session.setNibblesRemaining(ThreadLocalRandom.current().nextInt(1, 3)); // 1–2 nibble
            session.setStage(Stage.NIBBLE);
            BobberAnimator.playNibble(player, session.hook());
        }
    }

    private void tickNibble(Player player, FishingSession session) {
        if (session.stageTicks() >= 18) { // jeda ~0.9s antar nibble
            int left = session.nibblesRemaining() - 1;
            if (left > 0) {
                session.setNibblesRemaining(left);
                session.setStage(Stage.NIBBLE);
                BobberAnimator.playNibble(player, session.hook());
            } else {
                triggerStrike(player, session);
            }
        }
    }

    private void triggerStrike(Player player, FishingSession session) {
        session.setStage(Stage.STRIKE);
        session.markStrikeTriggered();
        BobberAnimator.playStrike(player, session.hook());
        boolean isApexEvent = session.fish() != null && session.fish().definition().eventOnly();
        if (isApexEvent) {
            player.playSound(player.getLocation(), Sound.ENTITY_WARDEN_ROAR, 0.45f, 0.85f);
            player.sendActionBar(plugin.getConfigManager().messages().parse("<red><bold>⚡ APEX STRIKE! ⚡</bold></red>"));
        } else {
            HudRenderer.showStrikeActionBar(player);
        }
    }

    private void tickStrike(Player player, FishingSession session) {
        session.incrementStrikeTicks();
        if (session.strikeTicksElapsed() % 5 == 0) {
            HudRenderer.showStrikeActionBar(player);
        }
        if (session.strikeTicksElapsed() > STRIKE_WINDOW_TICKS) {
            player.sendActionBar(plugin.getConfigManager().messages().parse(
                "<gray>Gigitan terlepas — terlalu lambat Hook-Set</gray>"
            ));
            BobberAnimator.playFishEscaped(player, session.hook().getLocation());
            cancelSession(player.getUniqueId(), true);
        }
    }

    private void beginFight(Player player, FishingSession session, boolean perfectHookSet) {
        RolledFish fish = session.fish();
        if (fish == null) {
            plugin.getConfigManager().messages().send(player, "minigame.no-matching-fish");
            cancelSession(player.getUniqueId(), true);
            return;
        }

        // Hitung parameter pertarungan secara deterministik (skala jarak sesuai tier, berat, & status Apex Boss!)
        double baseDist = switch (fish.weightTier()) {
            case YOUNG -> 9.5;
            case COMMON -> 13.5;
            case TROPHY -> 18.5;
            case UNIQUE -> 23.0;
        };
        double weightBonusDist = Math.min(15.0, Math.max(0.0, (fish.weightKg() - 15.0) * 0.14));
        double bossBonusDist = fish.definition().eventOnly() ? 4.0 : 0.0;
        session.setInitialDistanceMeters(baseDist + weightBonusDist + bossBonusDist);
        session.setFishStamina(perfectHookSet ? 85.0 : 100.0);
        session.setTension(40.0);
        session.setSurgeCooldownTicks(80); // 4 detik awal tanpa surprise surge agar pemain sempat membaca fase
        session.setFlipCooldownTicks(50);

        double lineMax = session.rig().line() != null ? session.rig().line().maxLoadKg() : 4.0;
        double rodMax = session.rig().rod() != null ? session.rig().rod().maxWeightKg() : 5.0;
        double effectiveCap = Math.min(lineMax, rodMax * 1.15);
        double loadRatio = fish.weightKg() / Math.max(0.5, effectiveCap);

        // Lebar zona merah peringatan dinamis berdasarkan rasio berat ikan ÷ kapasitas Line & Rod
        // Zona merah = Danger / High Strain Zone; Line Snap hanya aktif saat bar benar-benar mentok di puncak (>= 96%)!
        double overloadStart = Math.max(62.0, Math.min(84.0, 84.0 - Math.max(0.0, loadRatio - 0.70) * 28.0));
        session.setOverloadThreshold(overloadStart);
        double cfgGrace = plugin.getConfigManager().settings().rig().overloadGraceSeconds();
        session.setOverloadGraceSeconds(Math.max(0.85, cfgGrace));

        int initialDir = ThreadLocalRandom.current().nextBoolean() ? 1 : -1;
        session.setSwimDirection(initialDir);
        session.setFightPhase(FightPhase.RUN, randomPhaseDuration(fish.definition().nature(), FightPhase.RUN, session.fishStamina()));

        MinigameHudMode hudMode = plugin.getConfigManager().settings().hud().minigameMode();
        if (hudMode == MinigameHudMode.SPLIT_BOSSBAR || hudMode == MinigameHudMode.BOSSBAR_ONLY) {
            BossBar bar = HudRenderer.createFightBossBar();
            session.setBossBar(bar);
            player.showBossBar(bar);
        }
        session.setStage(Stage.FIGHTING);

        if (perfectHookSet) {
            BobberAnimator.playPerfectHookSet(plugin, player, session.hook());
            player.showTitle(Title.title(
                Component.empty(),
                plugin.getConfigManager().messages().parse("<aqua><bold>★ PERFECT HOOK-SET!</bold></aqua> <gray>(-15% Stamina)</gray>"),
                Title.Times.times(
                    java.time.Duration.ofMillis(100),
                    java.time.Duration.ofMillis(700),
                    java.time.Duration.ofMillis(250)
                )
            ));
        }
        HudRenderer.updateFightHud(player, session, session.isBedrock(), plugin.getHookManager().fonts(), hudMode);
    }

    private void tickFight(Player player, FishingSession session) {
        RolledFish fish = session.fish();
        if (fish == null) {
            cancelSession(player.getUniqueId(), true);
            return;
        }

        // 1. Double Last Stand untuk Apex Boss (< 12.0m) & Final Last Stand untuk Trophy/Unique/Boss (< 4.5m)
        double rodControl = session.rig().rod() != null ? Math.max(0.8, session.rig().rod().control()) : 1.0;
        double controlDamp = Math.sqrt(rodControl);

        if (session.isApexBoss()
            && !session.isMidLastStandTriggered()
            && session.distanceMeters() < 12.0) {
            session.markMidLastStandTriggered();
            session.setFightPhase(FightPhase.THRASH, 32);
            session.setSwimDirection(ThreadLocalRandom.current().nextBoolean() ? 1 : -1);
            // Spike dibatasi maksimal 92% agar pemain selalu punya jendela reaksi visual sebelum bar penuh!
            session.setTension(Math.min(92.0, session.tension() + (12.0 / controlDamp)));
            session.triggerSurgeBanner(24);
            player.playSound(player.getLocation(), Sound.ENTITY_WARDEN_ROAR, 0.45f, 0.9f);
        }
        if (!session.isLastStandTriggered()
            && (fish.weightTier().isTrophyEligible() || session.isApexBoss())
            && session.distanceMeters() < 4.5) {
            session.markLastStandTriggered();
            session.setFightPhase(FightPhase.LAST_STAND, session.isApexBoss() ? 48 : 40);
            session.setSwimDirection(ThreadLocalRandom.current().nextBoolean() ? 1 : -1);
            session.setTension(Math.min(92.0, session.tension() + (10.0 / controlDamp)));
            player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.42f, 1.35f);
        }

        // 2. Transisi fase ikan berdasarkan durasi & stamina + Kejutan Mendadak (Sudden Surge & Direction Flip!)
        session.decrementPhaseTicks();
        if (session.phaseTicksRemaining() <= 0) {
            advanceFightPhase(session);
        } else {
            maybeTriggerSurprise(player, session, controlDamp);
        }

        // 3. Evaluasi Counter-Steer (arah pandang berlawanan arah renang ikan)
        boolean counterSteer = computeCounterSteer(player, session);
        session.setCounterSteering(counterSteer);

        // 4. Fisika Tension, Stamina, dan Jarak (dengan Rod Control, Stamina Resistance, & Drag taktis nyata)
        double difficulty = fish.definition().minigame().difficulty();
        double pullBase = fish.definition().minigame().baseTensionPull();
        double lineCap = Math.max(0.5, session.rig().effectiveMaxWeightKg());
        double loadRatio = fish.weightKg() / lineCap;
        double overloadPressure = loadRatio > 1.0 ? Math.min(1.75, 1.0 + (loadRatio - 1.0) * 1.05) : 1.0;

        double reelSpeed = session.rig().reel() != null ? session.rig().reel().reelSpeed() : 1.0;
        double resilience = session.rig().reel() != null ? session.rig().reel().resilience() : 1.0;
        double lineTolerance = session.rig().line() != null ? session.rig().line().tensionTolerance() : 1.0;
        double dragMult = session.dragLevel().multiplier();
        double dragPull = session.dragLevel().pullMultiplier();
        boolean reeling = session.isReeling();
        boolean isTapMode = session.effectiveControlMode() == ControlMode.LEFT_CLICK;

        // Anti-Shift-Spam Line Jerk & Reel Engagement Ramp-Up (khusus mode Hold/Release Shift; Bedrock Tap bebas penalti!)
        double reelEngage;
        if (!isTapMode) {
            boolean wasReeling = session.wasReelingLastTick();
            if (reeling && !wasReeling) {
                if (session.ticksSinceRelease() <= 10) {
                    // Menekan Shift berulang cepat (< 0.50 detik setelah lepas) -> sentakan sentrifugal (Line Jerk), sangat keras pada DRAG III!
                    double nextHeat = Math.min(3.0, session.spamHeat() + 1.0);
                    session.setSpamHeat(nextHeat);
                    double jerk = (2.6 + nextHeat * 2.2) * (dragMult * dragMult) * overloadPressure / lineTolerance;
                    session.addTension(jerk);
                } else {
                    session.setSpamHeat(session.spamHeat() - 0.5);
                }
            }
            if (!reeling) {
                session.setTicksSinceRelease(!wasReeling ? session.ticksSinceRelease() + 1 : 1);
                session.setReelEngagement(session.reelEngagement() - DT * 3.8);
                session.setSpamHeat(session.spamHeat() - DT * 0.75);
            } else {
                // Spool butuh ~0.30 detik untuk menyangkut penuh -> spam mikro kehilangan efisiensi tarikan
                session.setReelEngagement(Math.max(0.25, session.reelEngagement()) + DT * 2.6);
                session.setSpamHeat(session.spamHeat() - DT * 0.35);
            }
            session.setWasReelingLastTick(reeling);
            reelEngage = session.reelEngagement();
        } else {
            reelEngage = reeling ? 1.0 : 0.0;
        }

        // Stamina Resistance: saat ikan masih segar (100%), tarikan jauh lebih berat; saat lelah (0%), penuh 100%!
        double freshResist = 0.48 + 0.52 * (1.0 - session.fishStamina() / 100.0);
        // Di dalam Zona Merah (< 96%), menggulung paksa mendorong ketegangan sedikit lebih cepat menuju ujung bar
        double redEscalation = (reeling && session.tension() >= session.overloadThreshold()) ? 1.18 : 1.0;
        // Fisika Rem Drag Asli (Fishing Planet): semakin ketat DRAG (III), semakin lambat ketegangan turun saat ikan melawan!
        double brakeCoolFactor = 1.0 / Math.pow(dragMult, 1.35);

        double tensionDeltaPerSec;
        double distanceDeltaPerSec;
        double staminaDrainPerSec;

        switch (session.fightPhase()) {
            case TIRED -> {
                if (reeling) {
                    tensionDeltaPerSec = (19.0 * dragMult * overloadPressure * redEscalation) / (lineTolerance * controlDamp);
                    distanceDeltaPerSec = -(1.95 * reelSpeed * freshResist * dragPull * reelEngage);
                    staminaDrainPerSec = 5.5 * dragMult * reelEngage;
                } else {
                    tensionDeltaPerSec = -23.0 * controlDamp * (dragMult > 1.1 ? 0.85 : 1.0);
                    distanceDeltaPerSec = 0.25;
                    staminaDrainPerSec = 0.0;
                }
            }
            case RUN -> {
                double steerRelief = counterSteer ? (0.64 / controlDamp) : 1.0;
                double fishForce = (27.0 * pullBase * overloadPressure * steerRelief) / resilience;
                if (reeling) {
                    tensionDeltaPerSec = (fishForce + (24.0 * dragMult) / lineTolerance) * redEscalation;
                    distanceDeltaPerSec = -(0.42 * reelSpeed * freshResist * dragPull * reelEngage) + 0.68 * difficulty * steerRelief;
                    staminaDrainPerSec = (counterSteer ? 18.5 : 9.0) * dragMult * reelEngage;
                } else {
                    // Rem DRAG III menahan ikan lari bahkan saat Shift dilepas -> tension sulit turun jika tidak turunkan Drag!
                    double brakeStrain = fishForce * (0.24 * Math.pow(dragMult, 1.6));
                    tensionDeltaPerSec = (-20.0 * controlDamp * brakeCoolFactor) + brakeStrain;
                    distanceDeltaPerSec = (1.15 * difficulty * steerRelief) / (0.85 + 0.15 * dragMult);
                    staminaDrainPerSec = (counterSteer ? 12.0 : 4.5) * (0.9 + 0.15 * dragMult);
                }
            }
            case THRASH, LAST_STAND -> {
                double burstMult = session.fightPhase() == FightPhase.LAST_STAND ? 1.22 : 1.0;
                double steerRelief = counterSteer ? 0.80 : 1.0;
                if (reeling) {
                    tensionDeltaPerSec = (46.0 * pullBase * burstMult * overloadPressure * dragMult * steerRelief * redEscalation)
                        / (lineTolerance * controlDamp);
                    distanceDeltaPerSec = 0.45 * burstMult;
                    staminaDrainPerSec = 9.0;
                } else {
                    // Meronta melawan rem DRAG III tetap memberi tekanan balik pada senar
                    double thrashBrake = (10.5 * pullBase * burstMult * overloadPressure * Math.max(0.0, dragMult - 0.90)) / lineTolerance;
                    tensionDeltaPerSec = (-18.5 * controlDamp * brakeCoolFactor) + thrashBrake;
                    distanceDeltaPerSec = 0.72 * burstMult;
                    staminaDrainPerSec = counterSteer ? 14.5 : 8.0;
                }
            }
            default -> {
                tensionDeltaPerSec = 0.0;
                distanceDeltaPerSec = 0.0;
                staminaDrainPerSec = 0.0;
            }
        }

        // Faktor tier & Apex Boss agar duel Trophy/Unique/Megalodon tahan lama & taktis
        double staminaFactor = switch (fish.weightTier()) {
            case YOUNG -> 1.40;
            case COMMON -> 1.08;
            case TROPHY -> 0.72;
            case UNIQUE -> 0.55;
        };
        if (session.isApexBoss()) {
            staminaFactor *= 0.68;
        }

        session.addTension(tensionDeltaPerSec * DT);
        session.addDistance(distanceDeltaPerSec * DT);
        session.drainStamina(staminaDrainPerSec * staminaFactor * DT);

        // 5. Cek Victory (0.0m)
        if (session.distanceMeters() <= 0.0) {
            completeCatch(player, session);
            return;
        }

        // 6. Cek Peak Overload -> Line Snap HANYA aktif ketika bar benar-benar mentok di ujung puncak (>= 96%)!
        //    Berada di ambang merah (< 96%) adalah zona peringatan (High Strain) dan TIDAK langsung memutus senar.
        if (session.isPeakOverload()) {
            double depthAtPeak = (session.tension() - 96.0) / 4.0; // 0.0 (96%) .. 1.0 (100%)
            double stressRate = 0.75 + depthAtPeak * 0.45;         // 0.75x .. 1.20x (~0.80–0.90s di bar penuh 100%)
            session.addOverloadTime(DT * stressRate);
            if (session.overloadElapsedSeconds() >= session.overloadGraceSeconds()) {
                triggerLineSnap(player, session);
                return;
            }
        } else {
            session.decayOverloadTime(DT * 1.8);
        }

        // 7. Cek Slack -> Fish Escaped
        if (session.tension() <= 5.0) {
            session.addSlackTime(DT);
            if (session.slackElapsedSeconds() >= SLACK_GRACE_SECONDS) {
                triggerFishEscaped(player, session, "Senar terlalu kendur");
                return;
            }
        } else {
            session.resetSlackTime();
        }

        // 8. Cek Spool-Out Escape (ikan kabur melewati batas jarak maksimal > 2.2 detik!)
        if (session.distanceMeters() >= session.maxEscapeDistanceMeters()) {
            session.addSpoolOutTime(DT);
            if (session.spoolOutSeconds() >= 2.2) {
                triggerFishEscaped(player, session, "Ikan kabur terlalu jauh (Spool-Out!)");
                return;
            }
        } else {
            session.resetSpoolOutTime();
        }

        // 9. Update visual bobber, pause ActionBar AuraSkills (jika aktif), & HUD
        BobberAnimator.tickFightPhysics(player, session);
        var auraCfg = plugin.getConfigManager().settings().auraSkills();
        if (auraCfg.enabled() && auraCfg.pauseActionBarDuringFight() && session.tickCount() % 10 == 0) {
            plugin.getHookManager().skills().pauseActionBar(player, 25);
        }
        HudRenderer.updateFightHud(
            player,
            session,
            session.isBedrock(),
            plugin.getHookManager().fonts(),
            plugin.getConfigManager().settings().hud().minigameMode()
        );
    }

    /** Kejutan mendadak selama pertarungan: Sudden Surge (+tension & thrash) dan Direction Flip (banting arah). */
    private void maybeTriggerSurprise(Player player, FishingSession session, double controlDamp) {
        RolledFish fish = session.fish();
        if (fish == null || session.fishStamina() < 15.0) return;

        FishNature nature = session.fishNature();
        boolean agile = nature == FishNature.AGGRESSIVE || nature == FishNature.ERRATIC;
        boolean boss = session.isApexBoss();
        boolean trophy = fish.weightTier().isTrophyEligible();
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        // 1. Sudden Surge / Headshake (mendorong tension masuk ke zona bahaya, namun dibatasi <= 92% agar selalu adil!)
        if (session.surgeCooldownTicks() <= 0
            && (session.fightPhase() == FightPhase.RUN || session.fightPhase() == FightPhase.TIRED)
            && (boss || trophy || agile)) {
            double surgeChance = boss ? 0.0035 : (trophy ? 0.0020 : 0.0012);
            if (rng.nextDouble() < surgeChance) {
                double rawSpike = rng.nextDouble(10.0, 15.0)
                    + (session.isReeling() && session.dragLevel() == FishingSession.DragLevel.HIGH ? 3.0 : 0.0);
                double spike = rawSpike / Math.max(0.8, controlDamp);
                // Jangan pernah langsung teleport ke 100% snap dalam 1 tick — beri pemain ruang reaksi nyata
                if (session.tension() < 92.0) {
                    session.setTension(Math.min(92.0, session.tension() + spike));
                }
                session.setSwimDirection(session.swimDirection() == 0
                    ? (rng.nextBoolean() ? 1 : -1)
                    : -session.swimDirection());
                session.setFightPhase(FightPhase.THRASH, rng.nextInt(16, 24));
                session.setSurgeCooldownTicks(boss ? 140 : 200);
                session.triggerSurgeBanner(22);
                Location hookLoc = session.hook() != null ? session.hook().getLocation() : player.getLocation();
                player.playSound(hookLoc, Sound.ENTITY_DOLPHIN_SPLASH, 0.85f, boss ? 0.72f : 1.05f);
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.75f, 0.65f);
                return;
            }
        }

        // 2. Direction Flip mendadak saat RUN (menuntut Counter-Steer aktif!)
        if (session.fightPhase() == FightPhase.RUN
            && session.flipCooldownTicks() <= 0
            && (boss || trophy || agile)
            && session.swimDirection() != 0) {
            double flipChance = (nature == FishNature.ERRATIC || boss) ? 0.0075 : 0.0045;
            if (rng.nextDouble() < flipChance) {
                session.setSwimDirection(-session.swimDirection());
                session.setFlipCooldownTicks(boss ? 55 : 75);
                Location hookLoc = session.hook() != null ? session.hook().getLocation() : player.getLocation();
                player.playSound(hookLoc, Sound.ENTITY_FISH_SWIM, 0.7f, 1.25f);
            }
        }
    }

    private void advanceFightPhase(FishingSession session) {
        FishNature nature = session.fishNature();
        double stm = session.fishStamina();
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        FightPhase next;
        if (session.fightPhase() == FightPhase.TIRED) {
            if (stm <= 12.0 && rng.nextDouble() < 0.65) {
                next = FightPhase.TIRED;
            } else if ((nature == FishNature.ERRATIC || nature == FishNature.AGGRESSIVE) && rng.nextDouble() < 0.35) {
                next = FightPhase.THRASH;
            } else {
                next = FightPhase.RUN;
            }
        } else if (session.fightPhase() == FightPhase.RUN) {
            double thrashChance = switch (nature) {
                case CALM -> 0.10;
                case STEADY -> 0.20;
                case ERRATIC -> 0.45;
                case AGGRESSIVE -> 0.40;
                case HEAVY -> 0.22;
            };
            if (stm > 20.0 && rng.nextDouble() < thrashChance) {
                next = FightPhase.THRASH;
            } else {
                next = FightPhase.TIRED;
            }
        } else {
            // Setelah THRASH atau LAST_STAND -> ikan kehabisan napas sejenak (TIRED)
            next = FightPhase.TIRED;
        }

        if (next == FightPhase.TIRED) {
            session.setSwimDirection(0);
        } else {
            session.setSwimDirection(rng.nextBoolean() ? 1 : -1);
        }
        session.setFightPhase(next, randomPhaseDuration(nature, next, stm));
    }

    private int randomPhaseDuration(FishNature nature, FightPhase phase, double stamina) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double fatigueFactor = 1.0 - (stamina / 100.0); // 0.0 segar -> 1.0 lelah
        return switch (phase) {
            case TIRED -> (int) Math.round((2.2 + fatigueFactor * 2.0 + rng.nextDouble(0.0, 1.0)) * 20.0);
            case RUN -> {
                double base = switch (nature) {
                    case CALM -> 1.8;
                    case STEADY -> 2.3;
                    case ERRATIC -> 1.9;
                    case AGGRESSIVE -> 2.8;
                    case HEAVY -> 3.0;
                };
                yield (int) Math.round(Math.max(1.2, base * (1.1 - fatigueFactor * 0.45) + rng.nextDouble(-0.3, 0.4)) * 20.0);
            }
            case THRASH -> rng.nextInt(18, 30); // 0.9–1.5 detik
            case LAST_STAND -> 45;
        };
    }

    private boolean computeCounterSteer(Player player, FishingSession session) {
        int dir = session.swimDirection();
        if (dir == 0) return false;
        FishHook hook = session.hook();
        if (hook == null || !hook.isValid()) return false;

        Vector toBobber = hook.getLocation().toVector().subtract(player.getLocation().toVector()).setY(0);
        Vector look = player.getLocation().getDirection().setY(0);
        if (toBobber.lengthSquared() < 0.01 || look.lengthSquared() < 0.01) return false;

        toBobber.normalize();
        look.normalize();
        // Cross product Y: positif berarti pemain menengok ke KIRI dari arah bobber, negatif ke KANAN
        double crossY = toBobber.getX() * look.getZ() - toBobber.getZ() * look.getX();
        // Jika ikan berenang ke KANAN (+1), Counter-Steer = menengok ke KIRI (crossY < -0.18) atau sebaliknya
        // (Di koordinat Minecraft XZ: right = (-z, x), sehingga dot(look, right) > 0.18 = menengok ke kanan)
        double rightDot = (-toBobber.getZ()) * look.getX() + toBobber.getX() * look.getZ();
        return dir > 0 ? rightDot < -0.18 : rightDot > 0.18;
    }

    // ------------------------------------------------------------------ Outcomes

    private void completeCatch(Player player, FishingSession session) {
        Location bobberLoc = session.hook() != null ? session.hook().getLocation().clone() : player.getLocation();
        RolledFish fish = session.fish();
        cleanupSessionVisuals(player, session, true);
        sessions.remove(player.getUniqueId());

        Optional<PlayerProfile> profileOpt = plugin.getPlayerDataCache().get(player.getUniqueId());
        if (profileOpt.isEmpty() || fish == null) return;

        PlayerProfile profile = profileOpt.get();
        RigLoadout rig = profile.rig(session.rigSlot());

        // 1. Visual Catch Reveal 3D/2D ItemDisplay + Tiered Catch Audio Fanfare
        catchRevealAnimator.play(player, bobberLoc, fish);
        FishingSoundEngine.playCatchFanfare(plugin, player, fish.weightTier());

        // 2. Durability wear & konsumsi 1 Bait
        DurabilityService.WearReport wear = plugin.getDurabilityService().applyCatchWear(
            player, profile, rig, session.rig(), fish
        );
        for (String w : wear.warnings()) {
            player.sendMessage(plugin.getConfigManager().messages().parse(
                plugin.getConfigManager().messages().raw("prefix", "") + "<gold>⚠ " + w + "</gold>"
            ));
        }

        // 3. Delegasikan penyimpanan Fish Net / Auto-Release & pemberian XP ke handler
        catchCompletionHandler.onCatch(
            player,
            profile,
            fish,
            session.rig(),
            session.zoneResult() != null ? session.zoneResult().zone() : null,
            bobberLoc
        );
    }

    private void defaultCatchCompletion(
        Player player,
        PlayerProfile profile,
        RolledFish fish,
        RigBalanceEvaluator.Assessment rig,
        id.gukgukcraft.ggfish.config.model.ZoneDefinition zone,
        Location bobberLoc
    ) {
        XpScaler.Result xp = XpScaler.calculate(
            fish, rig.rod(), zone, profile.fishingLevel(), false,
            plugin.getConfigManager().settings().progression()
        );
        plugin.getLevelService().awardXp(player, profile, xp.finalXp());

        Messages msg = plugin.getConfigManager().messages();
        String tierColor = switch (fish.weightTier()) {
            case YOUNG -> "<gray>";
            case COMMON -> "<white>";
            case TROPHY -> "<gold><bold>";
            case UNIQUE -> "<light_purple><bold>";
        };
        player.sendMessage(msg.parse(
            msg.raw("prefix", "")
                + "<green>Tertangkap!</green> " + fish.definition().displayName()
                + " " + tierColor + "[" + fish.weightTier().name() + "]</reset>"
                + " <white>" + fish.formattedWeight() + "</white> <gray>(" + fish.formattedLength() + ")</gray>"
                + " <dark_gray>|</dark_gray> <yellow>+" + xp.finalXp() + " XP</yellow> " + xp.rating().displayTag()
        ));
    }

    private void triggerLineSnap(Player player, FishingSession session) {
        Location bobberLoc = session.hook() != null ? session.hook().getLocation().clone() : player.getLocation();
        cleanupSessionVisuals(player, session, true);
        sessions.remove(player.getUniqueId());

        BobberAnimator.playLineSnap(player, bobberLoc);
        plugin.getPlayerDataCache().get(player.getUniqueId()).ifPresent(profile -> {
            RigLoadout rig = profile.rig(session.rigSlot());
            String lostLineId = rig.lineId();
            String lostHookId = rig.hookOrLureId();
            rig.applyLineSnap();
            profile.markDirty();
            plugin.getRigItemService().refreshEquippedRod(player, profile);
            plugin.getPlayerDataCache().saveProfileAsync(profile);
            Bukkit.getPluginManager().callEvent(new GGFishLineSnapEvent(player, lostLineId, lostHookId));
        });
        player.showTitle(Title.title(
            plugin.getConfigManager().messages().parse("<red><bold>LINE SNAP!</bold></red>"),
            plugin.getConfigManager().messages().parse("<gray>Senar & Hook putus · Rod & Reel tetap aman</gray>"),
            Title.Times.times(
                java.time.Duration.ofMillis(100),
                java.time.Duration.ofMillis(1400),
                java.time.Duration.ofMillis(400)
            )
        ));
    }

    private void triggerFishEscaped(Player player, FishingSession session, String reason) {
        Location bobberLoc = session.hook() != null ? session.hook().getLocation().clone() : player.getLocation();
        cleanupSessionVisuals(player, session, true);
        sessions.remove(player.getUniqueId());

        BobberAnimator.playFishEscaped(player, bobberLoc);
        player.sendActionBar(plugin.getConfigManager().messages().parse(
            "<yellow><bold>Fish Escaped!</bold></yellow> <gray>" + reason + "</gray>"
        ));
    }

    public void cancelSession(UUID playerUuid, boolean removeHook) {
        FishingSession session = sessions.remove(playerUuid);
        if (session == null) return;
        cleanupSessionVisuals(Bukkit.getPlayer(playerUuid), session, removeHook);
    }

    public void shutdownAll() {
        for (Map.Entry<UUID, FishingSession> entry : sessions.entrySet()) {
            cleanupSessionVisuals(Bukkit.getPlayer(entry.getKey()), entry.getValue(), true);
        }
        sessions.clear();
        catchRevealAnimator.cleanupAll();
    }

    private void cleanupSessionVisuals(Player player, FishingSession session, boolean removeHook) {
        if (player != null && session.bossBar() != null) {
            player.hideBossBar(session.bossBar());
        }
        if (removeHook && session.hook() != null && session.hook().isValid()) {
            session.hook().remove();
        }
    }
}
