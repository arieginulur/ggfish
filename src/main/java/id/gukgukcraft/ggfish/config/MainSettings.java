package id.gukgukcraft.ggfish.config;

import dev.dejvokep.boostedyaml.YamlDocument;
import dev.dejvokep.boostedyaml.block.implementation.Section;
import id.gukgukcraft.ggfish.config.model.Enums.RigBalance;
import id.gukgukcraft.ggfish.config.model.WeightTier;
import id.gukgukcraft.ggfish.database.DatabaseManager;

import java.time.ZoneId;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Immutable strongly-typed snapshot dari config.yml. */
public record MainSettings(
    DatabaseManager.Config database,
    Progression progression,
    Rig rig,
    HarbourDemand harbourDemand,
    Hud hud,
    boolean starterGearEnabled,
    FishStorage fishStorage,
    DiscordWebhooks discordWebhooks,
    AuraSkills auraSkills
) {

    public enum FishStorageMode {
        PHYSICAL,
        VIRTUAL
    }

    public record FishStorage(
        FishStorageMode mode,
        boolean preventVanillaUse,
        boolean use3dModelWhenAvailable
    ) {
        public boolean isPhysical() {
            return mode == FishStorageMode.PHYSICAL;
        }
    }

    public enum MinigameHudMode {
        BOTTOM_ONLY,
        SPLIT_BOSSBAR,
        BOSSBAR_ONLY
    }

    public record Hud(MinigameHudMode minigameMode) {}

    public record Progression(
        int maxLevel,
        double xpBase,
        double xpExponent,
        boolean outOfZoneXpCapEnabled,
        int outOfZoneMaxLevelDiff
    ) {
        public long xpRequiredForLevel(int level) {
            if (level <= 1) return 0L;
            return Math.round(xpBase * Math.pow(level, xpExponent));
        }
    }

    public record RigSlotRequirement(int requiredLevel, double unlockCost) {}

    public record Rig(
        Map<Integer, RigSlotRequirement> slots,
        double baseWear,
        Map<WeightTier, Double> tierWearFactors,
        Map<RigBalance, Double> mismatchWearFactors,
        double overloadGraceSeconds,
        double lowDurabilityWarnPct
    ) {
        public RigSlotRequirement slotRequirement(int slot) {
            return slots.getOrDefault(slot, new RigSlotRequirement(1, 0.0));
        }
    }

    public record HarbourDemand(ZoneId timezone, double bonusMultiplier, int dailyQuotaPerHarbour) {}

    public record DiscordWebhooks(
        String serverName,
        String broadcastUrl,
        String eventsUrl,
        String staffAlertsUrl,
        boolean announceAllEvents,
        boolean announceEventEnd
    ) {
        public String effectiveEventsUrl() {
            return (eventsUrl != null && !eventsUrl.isBlank()) ? eventsUrl : broadcastUrl;
        }
    }

    public record AuraSkills(
        boolean enabled,
        double xpMultiplier,
        boolean applyAuraMultipliers,
        boolean luckSynergyEnabled,
        double luckPerStatPoint,
        double maxLuckBonus,
        boolean pauseActionBarDuringFight
    ) {
        public double computeLuckBonus(double rawLuckStat) {
            if (!enabled || !luckSynergyEnabled || rawLuckStat <= 0.0) return 0.0;
            return Math.max(0.0, Math.min(maxLuckBonus, rawLuckStat * luckPerStatPoint));
        }
    }

    public static MainSettings fromYaml(YamlDocument doc) {
        DatabaseManager.Config db = new DatabaseManager.Config(
            doc.getString("database.host", "127.0.0.1"),
            doc.getInt("database.port", 3306),
            doc.getString("database.name", "ggfish_dev"),
            doc.getString("database.username", "root"),
            doc.getString("database.password", ""),
            doc.getBoolean("database.use-ssl", false),
            doc.getInt("database.pool.maximum-pool-size", 10),
            doc.getInt("database.pool.minimum-idle", 2),
            doc.getLong("database.pool.connection-timeout-ms", 5000L),
            doc.getLong("database.pool.max-lifetime-ms", 1800000L),
            doc.getLong("database.pool.keepalive-time-ms", 300000L)
        );

        Progression progression = new Progression(
            Math.max(1, doc.getInt("progression.max-level", 50)),
            doc.getDouble("progression.xp-curve.base", 100.0),
            doc.getDouble("progression.xp-curve.exponent", 1.65),
            doc.getBoolean("progression.out-of-zone-xp-cap.enabled", true),
            Math.max(1, doc.getInt("progression.out-of-zone-xp-cap.max-level-diff", 5))
        );

        Map<Integer, RigSlotRequirement> slots = new LinkedHashMap<>();
        Section slotsSection = doc.getSection("rig.slots");
        if (slotsSection != null) {
            for (String key : slotsSection.getRoutesAsStrings(false)) {
                try {
                    int slotNum = Integer.parseInt(key);
                    Section slotSec = slotsSection.getSection(key);
                    if (slotSec != null) {
                        slots.put(slotNum, new RigSlotRequirement(
                            Math.max(1, slotSec.getInt("required-level", 1)),
                            Math.max(0.0, slotSec.getDouble("unlock-cost", 0.0))
                        ));
                    }
                } catch (NumberFormatException ignored) {
                    // skip invalid slot key
                }
            }
        }
        if (slots.isEmpty()) {
            slots.put(1, new RigSlotRequirement(1, 0.0));
            slots.put(2, new RigSlotRequirement(10, 5000.0));
            slots.put(3, new RigSlotRequirement(20, 15000.0));
            slots.put(4, new RigSlotRequirement(30, 35000.0));
        }

        Map<WeightTier, Double> tierFactors = new EnumMap<>(WeightTier.class);
        tierFactors.put(WeightTier.YOUNG, doc.getDouble("rig.wear.tier-factors.YOUNG", 0.8));
        tierFactors.put(WeightTier.COMMON, doc.getDouble("rig.wear.tier-factors.COMMON", 1.0));
        tierFactors.put(WeightTier.TROPHY, doc.getDouble("rig.wear.tier-factors.TROPHY", 1.35));
        tierFactors.put(WeightTier.UNIQUE, doc.getDouble("rig.wear.tier-factors.UNIQUE", 1.75));

        Map<RigBalance, Double> mismatchFactors = new EnumMap<>(RigBalance.class);
        mismatchFactors.put(RigBalance.BALANCED, doc.getDouble("rig.wear.mismatch-factors.BALANCED", 1.0));
        mismatchFactors.put(RigBalance.MISMATCHED, doc.getDouble("rig.wear.mismatch-factors.MISMATCHED", 1.4));
        mismatchFactors.put(RigBalance.RISKY, doc.getDouble("rig.wear.mismatch-factors.RISKY", 2.0));

        Rig rig = new Rig(
            Collections.unmodifiableMap(slots),
            doc.getDouble("rig.wear.base-wear", 0.9),
            Collections.unmodifiableMap(tierFactors),
            Collections.unmodifiableMap(mismatchFactors),
            doc.getDouble("rig.line-snap.overload-grace-seconds", 0.7),
            doc.getDouble("rig.line-snap.low-durability-warn-pct", 20.0)
        );

        String tzRaw = doc.getString("harbour-demand.timezone", "Asia/Jakarta");
        ZoneId zoneId;
        try {
            zoneId = ZoneId.of(tzRaw);
        } catch (RuntimeException e) {
            zoneId = ZoneId.of("Asia/Jakarta");
        }

        HarbourDemand harbourDemand = new HarbourDemand(
            zoneId,
            doc.getDouble("harbour-demand.bonus-multiplier", 1.15),
            Math.max(1, doc.getInt("harbour-demand.daily-quota-per-harbour", 15))
        );

        String hudModeRaw = doc.getString("hud.minigame-mode", "BOTTOM_ONLY");
        MinigameHudMode hudMode;
        try {
            hudMode = MinigameHudMode.valueOf(hudModeRaw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            hudMode = MinigameHudMode.BOTTOM_ONLY;
        }
        Hud hud = new Hud(hudMode);
        boolean starterGearEnabled = doc.getBoolean("starter-gear.enabled", true);

        String storageModeRaw = doc.getString("fish-storage.mode", "PHYSICAL");
        FishStorageMode storageMode;
        try {
            storageMode = FishStorageMode.valueOf(storageModeRaw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            storageMode = FishStorageMode.PHYSICAL;
        }
        FishStorage fishStorage = new FishStorage(
            storageMode,
            doc.getBoolean("fish-storage.prevent-vanilla-use", true),
            doc.getBoolean("fish-storage.use-3d-model-when-available", true)
        );

        DiscordWebhooks webhooks = new DiscordWebhooks(
            doc.getString("discord-webhooks.server-name", "GukGukCraft"),
            doc.getString("discord-webhooks.broadcast-url", ""),
            doc.getString("discord-webhooks.events-url", ""),
            doc.getString("discord-webhooks.staff-alerts-url", ""),
            doc.getBoolean("discord-webhooks.announce-all-events", true),
            doc.getBoolean("discord-webhooks.announce-event-end", true)
        );

        AuraSkills auraSkills = new AuraSkills(
            doc.getBoolean("auraskills.enabled", true),
            Math.max(0.0, doc.getDouble("auraskills.xp-multiplier", 0.35)),
            doc.getBoolean("auraskills.apply-auraskills-multipliers", true),
            doc.getBoolean("auraskills.luck-synergy.enabled", true),
            Math.max(0.0, doc.getDouble("auraskills.luck-synergy.luck-per-stat-point", 0.15)),
            Math.max(0.0, doc.getDouble("auraskills.luck-synergy.max-luck-bonus", 8.0)),
            doc.getBoolean("auraskills.pause-actionbar-during-fight", true)
        );

        return new MainSettings(db, progression, rig, harbourDemand, hud, starterGearEnabled, fishStorage, webhooks, auraSkills);
    }
}
