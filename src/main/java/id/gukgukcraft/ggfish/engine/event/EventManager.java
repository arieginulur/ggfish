package id.gukgukcraft.ggfish.engine.event;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.api.event.GGFishEventStartEvent;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.config.model.EventDefinition;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.PlayerSettingsEnums.EventAlertMode;
import id.gukgukcraft.ggfish.engine.loot.RolledFish;
import id.gukgukcraft.ggfish.engine.zone.ZoneEngine;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.MonthDay;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Mesin Periodic World Events, Rare Hunt Vortex (seperti Megalodon Hunt), &amp; Seasonal Events (Asia/Jakarta).
 */
public final class EventManager {

    private static final long ACTIVE_FISHING_WINDOW_MS = 10L * 60L * 1000L; // 10 menit
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    public record ActiveEvent(
        EventDefinition definition,
        Instant startedAt,
        Instant endsAt,
        Location huntCenter,
        AtomicInteger remainingCatches
    ) {
        public long remainingSeconds() {
            return Math.max(0L, Duration.between(Instant.now(), endsAt).getSeconds());
        }

        public String formattedRemaining() {
            long sec = remainingSeconds();
            if (sec >= 86400L) {
                long days = sec / 86400L;
                long hours = (sec % 86400L) / 3600L;
                return days + "d " + hours + "h";
            }
            if (sec >= 3600L) {
                long hours = sec / 3600L;
                long mins = (sec % 3600L) / 60L;
                return hours + "h " + mins + "m";
            }
            return String.format("%dm %02ds", sec / 60L, sec % 60L);
        }

        public boolean isInsideHuntVortex(Location loc) {
            if (huntCenter == null || !definition.hasHuntVortex() || loc == null || loc.getWorld() == null) {
                return false;
            }
            if (!loc.getWorld().equals(huntCenter.getWorld())) return false;
            double dx = loc.getX() - huntCenter.getX();
            double dz = loc.getZ() - huntCenter.getZ();
            double r = definition.huntRadius();
            return (dx * dx + dz * dz) <= (r * r);
        }

        public double horizontalDistanceTo(Location loc) {
            if (huntCenter == null || loc == null || loc.getWorld() == null || !loc.getWorld().equals(huntCenter.getWorld())) {
                return Double.MAX_VALUE;
            }
            double dx = loc.getX() - huntCenter.getX();
            double dz = loc.getZ() - huntCenter.getZ();
            return Math.sqrt(dx * dx + dz * dz);
        }

        public String formattedCoordinates() {
            if (huntCenter == null) return "";
            return "X: " + huntCenter.getBlockX() + ", Z: " + huntCenter.getBlockZ();
        }
    }

    private final GGFish plugin;
    private final HuntVortexVisualizer vortexVisualizer;
    private final Map<String, ActiveEvent> activeEvents = new ConcurrentHashMap<>();
    private final Map<String, Long> nextScheduledAtMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastFishingActivityMs = new ConcurrentHashMap<>();
    private final Map<String, LocalDate> manuallyStoppedSeasonalDate = new ConcurrentHashMap<>();
    private int secondTickCounter;

    public EventManager(GGFish plugin) {
        this.plugin = plugin;
        this.vortexVisualizer = new HuntVortexVisualizer(plugin);
    }

    public void initializeSchedules() {
        long now = System.currentTimeMillis();
        for (EventDefinition def : plugin.getConfigManager().registry().events().values()) {
            if (def.intervalMinutes() > 0) {
                nextScheduledAtMs.putIfAbsent(def.id(), now + def.intervalMinutes() * 60_000L);
            }
        }
        checkSeasonalEvents();
    }

    public void recordFishingActivity(UUID playerUuid) {
        if (playerUuid != null) {
            lastFishingActivityMs.put(playerUuid, System.currentTimeMillis());
        }
    }

    /** Dipanggil setiap 4 tick (5x/detik) di Main Thread untuk animasi Hunt Vortex. */
    public void tickVortexVisuals() {
        vortexVisualizer.tick();
    }

    /** Dipanggil setiap 1 detik (20 tick) di Main Thread. */
    public void tickSecond() {
        Instant now = Instant.now();
        long nowMs = now.toEpochMilli();

        List<ActiveEvent> expired = new ArrayList<>();
        for (ActiveEvent active : activeEvents.values()) {
            if (now.isAfter(active.endsAt())) {
                expired.add(active);
            }
        }
        for (ActiveEvent active : expired) {
            if (activeEvents.remove(active.definition().id(), active)) {
                vortexVisualizer.stopVortex(active.definition().id());
                announceEventEnd(active.definition(), false);
                if (plugin.getDiscordWebhookService() != null) {
                    plugin.getDiscordWebhookService().sendEventEnd(active.definition(), "Durasi habis");
                }
            }
        }

        for (EventDefinition def : plugin.getConfigManager().registry().events().values()) {
            if (def.intervalMinutes() <= 0) continue;
            if (activeEvents.containsKey(def.id())) continue;

            long nextAt = nextScheduledAtMs.computeIfAbsent(def.id(), id -> nowMs + def.intervalMinutes() * 60_000L);
            if (nowMs >= nextAt) {
                if (!Bukkit.getOnlinePlayers().isEmpty()) {
                    boolean started = startEvent(def.id(), null, "Otomatis (Jadwal)");
                    if (!started) {
                        // Jika tidak ada pemain di dekat air untuk Hunt Vortex, coba lagi 5 menit kemudian
                        nextScheduledAtMs.put(def.id(), nowMs + 5L * 60_000L);
                    }
                } else {
                    nextScheduledAtMs.put(def.id(), nowMs + def.intervalMinutes() * 60_000L);
                }
            }
        }

        if (++secondTickCounter >= 60) {
            secondTickCounter = 0;
            checkSeasonalEvents();
            pruneFishingActivity(nowMs);
        }
    }

    public boolean startEvent(String eventId) {
        return startEvent(eventId, null, "Manual (Admin)");
    }

    public boolean startEvent(String eventId, Location forcedHuntLocation) {
        return startEvent(eventId, forcedHuntLocation, "Manual (Admin)");
    }

    public boolean startEvent(String eventId, Location forcedHuntLocation, String triggerSource) {
        EventDefinition def = plugin.getConfigManager().registry().event(eventId).orElse(null);
        if (def == null) return false;

        Location huntCenter = null;
        if (def.hasHuntVortex()) {
            huntCenter = resolveHuntCenter(def, forcedHuntLocation);
            if (huntCenter == null) {
                return false;
            }
        }

        // Bersihkan instance lama jika event yang sama di-restart manual
        vortexVisualizer.stopVortex(def.id());
        manuallyStoppedSeasonalDate.remove(def.id());

        Instant now = Instant.now();
        Instant endsAt = now.plusSeconds(Math.max(1, def.durationMinutes()) * 60L);
        AtomicInteger remaining = new AtomicInteger(def.hasCatchLimit() ? def.maxCatches() : -1);
        ActiveEvent active = new ActiveEvent(def, now, endsAt, huntCenter, remaining);
        activeEvents.put(def.id(), active);

        if (def.intervalMinutes() > 0) {
            long cooldownMs = (Math.max(1L, def.durationMinutes()) + def.intervalMinutes()) * 60_000L;
            nextScheduledAtMs.put(def.id(), now.toEpochMilli() + cooldownMs);
        }

        if (huntCenter != null) {
            vortexVisualizer.startVortex(def, huntCenter);
        }

        Bukkit.getPluginManager().callEvent(new GGFishEventStartEvent(def, endsAt));
        announceEventStart(active);

        if (plugin.getDiscordWebhookService() != null) {
            String scope = huntCenter != null
                ? resolveZoneNamesPlain(def) + " (" + active.formattedCoordinates() + ")"
                : resolveZoneNamesPlain(def);
            plugin.getDiscordWebhookService().sendEventStart(def, scope, triggerSource, endsAt);
        }
        return true;
    }

    public boolean stopEvent(String eventId) {
        ActiveEvent removed = activeEvents.remove(eventId);
        if (removed == null) return false;
        if (removed.definition().isSeasonalCalendar()) {
            manuallyStoppedSeasonalDate.put(eventId, todayInConfiguredTz());
        }
        vortexVisualizer.stopVortex(eventId);
        announceEventEnd(removed.definition(), false);
        if (plugin.getDiscordWebhookService() != null) {
            plugin.getDiscordWebhookService().sendEventEnd(removed.definition(), "Dihentikan Admin");
        }
        return true;
    }

    /** Hentikan seluruh event secara senyap (dipakai saat {@code onDisable()} server shutdown). */
    public void stopAll() {
        stopAll(false);
    }

    /**
     * Hentikan seluruh event aktif.
     *
     * @param announce {@code true} untuk perintah admin {@code /ggfish event stop all} (mengirim notifikasi &amp; Discord);
     *                 {@code false} untuk shutdown server senyap.
     */
    public void stopAll(boolean announce) {
        List<ActiveEvent> snapshot = new ArrayList<>(activeEvents.values());
        activeEvents.clear();
        vortexVisualizer.stopAll();
        if (!announce) return;

        LocalDate today = todayInConfiguredTz();
        for (ActiveEvent active : snapshot) {
            EventDefinition def = active.definition();
            if (def.isSeasonalCalendar()) {
                manuallyStoppedSeasonalDate.put(def.id(), today);
            }
            announceEventEnd(def, false);
            if (plugin.getDiscordWebhookService() != null) {
                plugin.getDiscordWebhookService().sendEventEnd(def, "Dihentikan Admin");
            }
        }
    }

    /** Dipanggil saat ikan berhasil ditangkap (0.0m) untuk mengurangi stok Limited Rare Hunt (mis. Megalodon max-catches: 1). */
    public void recordHuntCatch(Player catcher, RolledFish fish) {
        if (catcher == null || fish == null || activeEvents.isEmpty()) return;
        String fishId = fish.definition().id();

        for (ActiveEvent active : new ArrayList<>(activeEvents.values())) {
            EventDefinition def = active.definition();
            if (!def.hasCatchLimit() || !def.unlockFishIds().contains(fishId)) continue;

            int left = active.remainingCatches().decrementAndGet();
            Messages msg = plugin.getConfigManager().messages();
            if (left <= 0) {
                // Atomic remove agar jika 2 pemain mendaratkan ikan di tick bersamaan, broadcast & webhook tidak dobel!
                if (!activeEvents.remove(def.id(), active)) continue;
                vortexVisualizer.stopVortex(def.id());

                Bukkit.broadcast(msg.parse(
                    msg.raw("prefix", "") + "<gold><bold>★ HUNT DITAKLUKKAN!</bold></gold> <white><bold>"
                        + catcher.getName() + "</bold></white> berhasil menaklukkan "
                        + fish.definition().displayName() + " <yellow><bold>" + fish.formattedWeight()
                        + "</bold></yellow> <gray>[" + fish.weightTier().name() + "]! Event selesai!</gray>"
                ));
                for (Player online : Bukkit.getOnlinePlayers()) {
                    online.playSound(online.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.05f);
                }
                if (plugin.getDiscordWebhookService() != null) {
                    plugin.getDiscordWebhookService().sendHuntConquered(catcher.getName(), def, fish);
                }
            } else {
                Bukkit.broadcast(msg.parse(
                    msg.raw("prefix", "") + "<gold>★</gold> <white>" + catcher.getName() + "</white> <gray>menangkap</gray> "
                        + fish.definition().displayName() + " <yellow>" + fish.formattedWeight()
                        + "</yellow> <dark_gray>|</dark_gray> <aqua>Sisa stok Hunt: <white>" + left + " ekor</white>!</aqua>"
                ));
            }
        }
    }

    public List<ActiveEvent> activeEvents() {
        return Collections.unmodifiableList(new ArrayList<>(activeEvents.values()));
    }

    /** Daftar fish_id event yang terbuka pada lokasi bobber tertentu (memeriksa radius Hunt Vortex!). */
    public Set<String> activeEventFishIdsAt(Location bobberLoc, String zoneId) {
        if (activeEvents.isEmpty()) return Set.of();
        Set<String> fish = new LinkedHashSet<>();
        for (ActiveEvent active : activeEvents.values()) {
            EventDefinition def = active.definition();
            if (def.hasCatchLimit() && active.remainingCatches().get() <= 0) continue;
            if (def.hasHuntVortex()) {
                if (active.isInsideHuntVortex(bobberLoc)) {
                    fish.addAll(def.unlockFishIds());
                }
            } else if (def.appliesToZone(zoneId)) {
                fish.addAll(def.unlockFishIds());
            }
        }
        return fish;
    }

    public Optional<ActiveEvent> findHuntEventAt(Location loc) {
        for (ActiveEvent active : activeEvents.values()) {
            if (active.isInsideHuntVortex(loc)) return Optional.of(active);
        }
        return Optional.empty();
    }

    public Optional<ActiveEvent> findNearestHuntEvent(Location loc) {
        ActiveEvent best = null;
        double bestDist = Double.MAX_VALUE;
        for (ActiveEvent active : activeEvents.values()) {
            if (!active.definition().hasHuntVortex() || active.huntCenter() == null) continue;
            double d = active.horizontalDistanceTo(loc);
            if (d < bestDist) {
                bestDist = d;
                best = active;
            }
        }
        return Optional.ofNullable(best);
    }

    public double biteSpeedMultiplierAt(Location loc, String zoneId) {
        double mult = 1.0;
        for (ActiveEvent active : activeEvents.values()) {
            EventDefinition def = active.definition();
            boolean activeHere = def.hasHuntVortex()
                ? active.isInsideHuntVortex(loc)
                : def.appliesToZone(zoneId);
            if (activeHere) {
                mult = Math.max(mult, def.biteSpeedBonus());
            }
        }
        return mult;
    }

    public double weightBonusMultiplierAt(Location loc, String zoneId) {
        double mult = 1.0;
        for (ActiveEvent active : activeEvents.values()) {
            EventDefinition def = active.definition();
            boolean activeHere = def.hasHuntVortex()
                ? active.isInsideHuntVortex(loc)
                : def.appliesToZone(zoneId);
            if (activeHere) {
                mult = Math.max(mult, def.weightBonus());
            }
        }
        return mult;
    }

    public String primaryActiveEventSummary() {
        if (activeEvents.isEmpty()) return "";
        ActiveEvent first = activeEvents.values().iterator().next();
        String name = PLAIN.serialize(MM.deserialize(first.definition().displayName()));
        String scope = first.huntCenter() != null
            ? first.formattedCoordinates()
            : resolveZoneNamesPlain(first.definition());
        return name + " (" + scope + " · " + first.formattedRemaining() + ")";
    }

    // ------------------------------------------------------------------ hunt center resolution

    private Location resolveHuntCenter(EventDefinition def, Location forced) {
        if (forced != null && forced.getWorld() != null) {
            Location nearWater = findNearestWaterSurface(forced, 12, 1);
            return nearWater != null ? nearWater : snapToWaterSurface(forced);
        }
        if (!def.spawnPoints().isEmpty()) {
            List<Location> valid = new ArrayList<>();
            for (String raw : def.spawnPoints()) {
                Location parsed = parseSpawnPoint(raw);
                if (parsed != null) valid.add(parsed);
            }
            if (!valid.isEmpty()) {
                Location chosen = valid.get(ThreadLocalRandom.current().nextInt(valid.size()));
                Location water = findNearestWaterSurface(chosen, 8, 1);
                return water != null ? water : snapToWaterSurface(chosen);
            }
        }
        // Fallback otomatis: cari perairan ASLI (depth >= 2) di sekitar pemain online — JANGAN pernah spawn di daratan!
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        Collections.shuffle(online);
        for (Player anchor : online) {
            Location preview = plugin.getZoneEngine().findPreviewWater(anchor);
            if (preview != null && preview.getWorld() != null) {
                Location water = findNearestWaterSurface(preview, 6, 2);
                if (water != null) return water;
            }
            Location around = findNearestWaterSurface(anchor.getLocation(), 24, 2);
            if (around != null) return around;
        }
        return null;
    }

    private static Location parseSpawnPoint(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String[] parts = raw.split(",");
        if (parts.length < 4) return null;
        World w = Bukkit.getWorld(parts[0].trim());
        if (w == null) return null;
        try {
            double x = Double.parseDouble(parts[1].trim());
            double y = Double.parseDouble(parts[2].trim());
            double z = Double.parseDouble(parts[3].trim());
            return new Location(w, x, y, z);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Mencari permukaan air asli terdekat secara spiral dalam radius blok tertentu (anti-spawn di darat!). */
    private static Location findNearestWaterSurface(Location origin, int maxRadius, int minDepth) {
        World w = origin.getWorld();
        if (w == null) return null;
        int ox = origin.getBlockX();
        int oy = origin.getBlockY();
        int oz = origin.getBlockZ();

        for (int r = 0; r <= maxRadius; r += 2) {
            int steps = r == 0 ? 1 : Math.max(8, r * 4);
            for (int i = 0; i < steps; i++) {
                double angle = (2.0 * Math.PI * i) / steps;
                int x = ox + (int) Math.round(Math.cos(angle) * r);
                int z = oz + (int) Math.round(Math.sin(angle) * r);
                if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;

                int startY = Math.max(w.getMinHeight() + 2, Math.min(w.getMaxHeight() - 2, oy + 6));
                int endY = Math.max(w.getMinHeight() + 1, oy - 12);
                for (int y = startY; y >= endY; y--) {
                    if (ZoneEngine.isWaterBlock(w.getBlockAt(x, y, z)) && !ZoneEngine.isWaterBlock(w.getBlockAt(x, y + 1, z))) {
                        boolean deepEnough = true;
                        for (int d = 1; d < minDepth; d++) {
                            if (!ZoneEngine.isWaterBlock(w.getBlockAt(x, y - d, z))) {
                                deepEnough = false;
                                break;
                            }
                        }
                        if (deepEnough) {
                            return new Location(w, x + 0.5, y + 1.0, z + 0.5);
                        }
                    }
                }
            }
        }
        return null;
    }

    private static Location snapToWaterSurface(Location origin) {
        World w = origin.getWorld();
        if (w == null) return origin;
        int x = origin.getBlockX();
        int z = origin.getBlockZ();
        int startY = Math.max(w.getMinHeight() + 2, Math.min(w.getMaxHeight() - 2, origin.getBlockY() + 6));
        for (int y = startY; y >= Math.max(w.getMinHeight() + 1, origin.getBlockY() - 12); y--) {
            if (ZoneEngine.isWaterBlock(w.getBlockAt(x, y, z)) && !ZoneEngine.isWaterBlock(w.getBlockAt(x, y + 1, z))) {
                return new Location(w, x + 0.5, y + 1.0, z + 0.5);
            }
        }
        return new Location(w, x + 0.5, origin.getY(), z + 0.5);
    }

    // ------------------------------------------------------------------ seasonal & announcements

    private void checkSeasonalEvents() {
        ZoneId tz = plugin.getConfigManager().settings().harbourDemand().timezone();
        LocalDate today = LocalDate.now(tz);
        MonthDay todayMd = MonthDay.from(today);

        for (EventDefinition def : plugin.getConfigManager().registry().events().values()) {
            if (!def.isSeasonalCalendar()) continue;
            if (isWithinMonthDayRange(todayMd, def.startDateMmDd(), def.endDateMmDd())) {
                if (activeEvents.containsKey(def.id())) continue;
                // Jangan hidupkan ulang otomatis di hari yang sama jika baru dihentikan manual oleh admin
                if (today.equals(manuallyStoppedSeasonalDate.get(def.id()))) continue;

                Instant now = Instant.now();
                Instant ends = computeSeasonalEndInstant(today, tz, def.startDateMmDd(), def.endDateMmDd());
                ActiveEvent active = new ActiveEvent(def, now, ends, null, new AtomicInteger(-1));
                activeEvents.put(def.id(), active);

                Bukkit.getPluginManager().callEvent(new GGFishEventStartEvent(def, ends));
                announceEventStart(active);
                if (plugin.getDiscordWebhookService() != null) {
                    plugin.getDiscordWebhookService().sendEventStart(def, resolveZoneNamesPlain(def), "Musiman (Kalender)", ends);
                }
            }
        }
    }

    private static Instant computeSeasonalEndInstant(LocalDate today, ZoneId tz, String startStr, String endStr) {
        try {
            MonthDay start = parseMonthDay(startStr);
            MonthDay end = parseMonthDay(endStr);
            int endYear = today.getYear();
            // Jika event melintasi pergantian tahun (mis. 12-24 s.d. 01-02) dan sekarang masih Desember -> berakhir tahun depan
            if (start.isAfter(end) && !MonthDay.from(today).isBefore(start)) {
                endYear++;
            }
            LocalDate endDate = end.atYear(endYear);
            return ZonedDateTime.of(endDate, LocalTime.of(23, 59, 59), tz).toInstant();
        } catch (RuntimeException e) {
            return Instant.now().plusSeconds(24L * 3600L);
        }
    }

    private LocalDate todayInConfiguredTz() {
        ZoneId tz = plugin.getConfigManager().settings().harbourDemand().timezone();
        return LocalDate.now(tz);
    }

    private void pruneFishingActivity(long nowMs) {
        long cutoff = nowMs - ACTIVE_FISHING_WINDOW_MS;
        lastFishingActivityMs.entrySet().removeIf(e -> e.getValue() < cutoff);
    }

    private static boolean isWithinMonthDayRange(MonthDay today, String startStr, String endStr) {
        try {
            MonthDay start = parseMonthDay(startStr);
            MonthDay end = parseMonthDay(endStr);
            if (!start.isAfter(end)) {
                return !today.isBefore(start) && !today.isAfter(end);
            }
            return !today.isBefore(start) || !today.isAfter(end);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static MonthDay parseMonthDay(String raw) {
        String s = raw.trim();
        if (s.length() == 10 && s.charAt(4) == '-') s = s.substring(5);
        return MonthDay.parse("--" + s);
    }

    private void announceEventStart(ActiveEvent active) {
        EventDefinition def = active.definition();
        Messages msg = plugin.getConfigManager().messages();
        String locationInfo = active.huntCenter() != null
            ? "<yellow><bold>" + active.formattedCoordinates() + "</bold></yellow> <gray>(Radius " + (int) def.huntRadius() + "m)</gray>"
            : resolveZoneNamesRich(def);
        String stockTag = def.hasCatchLimit() ? " <dark_gray>|</dark_gray> <red>Stok: " + def.maxCatches() + " ekor!</red>" : "";
        String durLabel = def.isSeasonalCalendar() ? active.formattedRemaining() : (def.durationMinutes() + "m");
        Component line = msg.parse(
            msg.raw("prefix", "") + "<gold><bold>★ EVENT DIMULAI:</bold></gold> " + def.displayName()
                + " <dark_gray>|</dark_gray> " + locationInfo
                + " <dark_gray>|</dark_gray> <aqua>" + durLabel + "</aqua>" + stockTag
        );

        long nowMs = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            EventAlertMode mode = plugin.getPlayerDataCache().get(player.getUniqueId())
                .map(PlayerProfile::eventAlertMode)
                .orElse(EventAlertMode.ACTIVE_ONLY);

            if (mode == EventAlertMode.OFF) continue;
            if (!def.major() && mode == EventAlertMode.ACTIVE_ONLY && !isActivelyFishing(player, nowMs)) continue;

            player.sendMessage(line);
            Sound sfx = def.hasHuntVortex()
                ? Sound.ENTITY_WARDEN_ROAR
                : (def.major() ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.BLOCK_NOTE_BLOCK_CHIME);
            player.playSound(player.getLocation(), sfx, def.hasHuntVortex() ? 0.45f : 0.7f, def.hasHuntVortex() ? 0.75f : 1.2f);
        }
    }

    private void announceEventEnd(EventDefinition def, boolean conquered) {
        if (conquered) return;
        Messages msg = plugin.getConfigManager().messages();
        Component line = msg.parse(
            msg.raw("prefix", "") + "<gray>Event berakhir:</gray> " + def.displayName()
                + (def.hasHuntVortex() ? " <dark_gray>— pusaran air telah menghilang.</dark_gray>" : "")
        );
        long nowMs = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            EventAlertMode mode = plugin.getPlayerDataCache().get(player.getUniqueId())
                .map(PlayerProfile::eventAlertMode)
                .orElse(EventAlertMode.ACTIVE_ONLY);
            if (mode == EventAlertMode.OFF) continue;
            if (mode == EventAlertMode.ACTIVE_ONLY && !isActivelyFishing(player, nowMs)) continue;
            player.sendMessage(line);
        }
    }

    private boolean isActivelyFishing(Player player, long nowMs) {
        if (plugin.getRigItemService().isEquippedRod(player.getInventory().getItemInMainHand())
            || plugin.getRigItemService().isEquippedRod(player.getInventory().getItemInOffHand())) {
            return true;
        }
        Long last = lastFishingActivityMs.get(player.getUniqueId());
        return last != null && (nowMs - last) <= ACTIVE_FISHING_WINDOW_MS;
    }

    private String resolveZoneNamesRich(EventDefinition def) {
        if (def.isGlobal()) return "<white>Global (Semua Perairan)</white>";
        List<String> names = new ArrayList<>();
        for (String zid : def.targetZones()) {
            names.add(plugin.getConfigManager().registry().zone(zid).map(ZoneDefinition::displayName).orElse("<white>" + zid + "</white>"));
        }
        return String.join("<gray>, </gray>", names);
    }

    private String resolveZoneNamesPlain(EventDefinition def) {
        if (def.isGlobal()) return "Global";
        List<String> names = new ArrayList<>();
        for (String zid : def.targetZones()) {
            String rich = plugin.getConfigManager().registry().zone(zid).map(ZoneDefinition::displayName).orElse(zid);
            names.add(PLAIN.serialize(MM.deserialize(rich)));
        }
        return String.join(", ", names);
    }
}
