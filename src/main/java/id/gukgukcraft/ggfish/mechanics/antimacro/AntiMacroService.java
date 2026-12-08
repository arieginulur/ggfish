package id.gukgukcraft.ggfish.mechanics.antimacro;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.ui.LineTangledGui;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Anti-Macro Ringan ("Line Tangled!") — Soft Friction, ZERO auto-ban / auto-kick.
 * <p>
 * Mendeteksi pola bot/macro mencurigakan secara presisi:
 * <ul>
 *     <li>Interval lempar terlalu seragam (variansi &lt; 45ms selama 6+ kali)</li>
 *     <li>Waktu reaksi Hook-Set wall-clock (ms presisi, bukan kelipatan tick) terlalu identik (&lt; 20ms selama 7+ kali)</li>
 *     <li>Lemparan stasioner beruntun tanpa gerak sudut pandang/posisi (14x Java / 18x Bedrock touch)</li>
 *     <li>Klik untangle instan (&lt; 180ms setelah GUI terbuka — packet/macro click)</li>
 * </ul>
 * Status kusut dipertahankan selama 30 menit saat relog (anti-relog bypass) namun otomatis dibersihkan untuk mencegah memory leak.
 * Kegagalan/pengabaian berulang hanya mengirim Staff Alert ({@code ggfish.admin.alerts} + Discord Webhook) dengan cooldown anti-spam 60 detik.
 */
public final class AntiMacroService implements Listener {

    public static final String BYPASS_PERMISSION = "ggfish.antimacro.bypass";

    private static final int WINDOW_SIZE = 8;
    private static final int STATIONARY_CAST_TRIGGER_JAVA = 14;
    private static final int STATIONARY_CAST_TRIGGER_BEDROCK = 18;
    private static final int SUSPICION_THRESHOLD = 3;
    private static final int STAFF_ALERT_FAIL_THRESHOLD = 3;
    private static final long MIN_HUMAN_UNTANGLE_MS = 180L;
    private static final long STAFF_ALERT_COOLDOWN_MS = 60_000L;
    private static final long STALE_TRACKER_TTL_MS = 30L * 60L * 1000L;

    public record StatusSnapshot(
        boolean tangled,
        String reason,
        int suspicionPoints,
        int stationaryStreak,
        int consecutiveFails,
        int castSamples,
        int reactionSamples
    ) {}

    private static final class Tracker {
        final Deque<Long> castIntervalsMs = new ArrayDeque<>();
        final Deque<Long> reactionTimesMs = new ArrayDeque<>();
        long lastCastMs;
        long lastActivityMs = System.currentTimeMillis();
        long lastStaffAlertMs;
        float lastYaw;
        float lastPitch;
        int lastBlockX;
        int lastBlockZ;
        int stationaryStreak;
        int suspicionPoints;
        boolean tangled;
        String tangledReason = "";
        int consecutiveFails;
    }

    private final GGFish plugin;
    private final Map<UUID, Tracker> trackers = new ConcurrentHashMap<>();

    public AntiMacroService(GGFish plugin) {
        this.plugin = plugin;
    }

    public boolean isTangled(UUID playerUuid) {
        Tracker t = trackers.get(playerUuid);
        return t != null && t.tangled;
    }

    public StatusSnapshot status(UUID playerUuid) {
        Tracker t = trackers.get(playerUuid);
        if (t == null) {
            return new StatusSnapshot(false, "", 0, 0, 0, 0, 0);
        }
        return new StatusSnapshot(
            t.tangled,
            t.tangledReason,
            t.suspicionPoints,
            t.stationaryStreak,
            t.consecutiveFails,
            t.castIntervalsMs.size(),
            t.reactionTimesMs.size()
        );
    }

    /** Dipanggil pada setiap percobaan cast. Mengembalikan {@code true} jika pemain sedang kusut &amp; perlu diurai dulu. */
    public boolean handleCastAttempt(Player player) {
        Tracker t = trackers.computeIfAbsent(player.getUniqueId(), k -> new Tracker());
        long now = System.currentTimeMillis();
        t.lastActivityMs = now;

        if (t.tangled) {
            t.consecutiveFails++;
            openTanglePrompt(player, t);
            maybeNotifyStaff(player, t, now);
            return true;
        }
        if (player.hasPermission(BYPASS_PERMISSION)) {
            return false;
        }

        Location loc = player.getLocation();
        boolean bedrock = plugin.getHookManager().platform().isBedrock(player);
        int stationaryLimit = bedrock ? STATIONARY_CAST_TRIGGER_BEDROCK : STATIONARY_CAST_TRIGGER_JAVA;

        if (t.lastCastMs > 0) {
            long delta = now - t.lastCastMs;
            if (delta > 500 && delta < 45_000) {
                pushWindow(t.castIntervalsMs, delta);
                if (t.castIntervalsMs.size() >= 6 && stdDev(t.castIntervalsMs) < 45.0) {
                    t.suspicionPoints += 2;
                    t.tangledReason = "Robotic cast interval uniformity";
                }
            }
            boolean sameLook = Math.abs(loc.getYaw() - t.lastYaw) < 0.05f
                && Math.abs(loc.getPitch() - t.lastPitch) < 0.05f;
            boolean sameBlock = loc.getBlockX() == t.lastBlockX && loc.getBlockZ() == t.lastBlockZ;
            if (sameLook && sameBlock) {
                t.stationaryStreak++;
                if (t.stationaryStreak >= stationaryLimit) {
                    t.suspicionPoints += 2;
                    t.stationaryStreak = 0;
                    t.tangledReason = "Zero-movement stationary cast streak";
                }
            } else {
                t.stationaryStreak = 0;
                if (t.suspicionPoints > 0) t.suspicionPoints--;
            }
        }

        t.lastCastMs = now;
        t.lastYaw = loc.getYaw();
        t.lastPitch = loc.getPitch();
        t.lastBlockX = loc.getBlockX();
        t.lastBlockZ = loc.getBlockZ();

        if (t.suspicionPoints >= SUSPICION_THRESHOLD) {
            triggerLineTangled(player, t.tangledReason.isBlank() ? "Suspicious macro pattern" : t.tangledReason);
            return true;
        }
        return false;
    }

    /** Mencatat jeda reaksi Hook-Set wall-clock presisi (ms dari saat STRIKE muncul hingga pemain klik kanan). */
    public void recordHookSetReaction(Player player, long reactionMs) {
        if (reactionMs <= 0 || reactionMs > 5000 || player.hasPermission(BYPASS_PERMISSION)) return;
        Tracker t = trackers.computeIfAbsent(player.getUniqueId(), k -> new Tracker());
        t.lastActivityMs = System.currentTimeMillis();
        pushWindow(t.reactionTimesMs, reactionMs);
        if (t.reactionTimesMs.size() >= 7 && stdDev(t.reactionTimesMs) < 20.0) {
            t.suspicionPoints += 2;
            t.tangledReason = "Identical hook-set reaction timing";
        }
    }

    /** Dipanggil otomatis saat mencurigakan atau manual oleh admin ({@code /ggfish antimacro test <player>}). */
    public void triggerLineTangled(Player player, String reason) {
        if (plugin.getMinigameManager() != null) {
            plugin.getMinigameManager().cancelSession(player.getUniqueId(), true);
        }
        Tracker t = trackers.computeIfAbsent(player.getUniqueId(), k -> new Tracker());
        t.lastActivityMs = System.currentTimeMillis();
        t.tangled = true;
        t.tangledReason = reason;
        t.suspicionPoints = 0;
        openTanglePrompt(player, t);
    }

    /**
     * Memverifikasi klik untangle: menolak klik instan &lt; 180ms (bot packet-click) dan memicu reshuffle.
     *
     * @return {@code true} jika lolos verifikasi manusia dan senar berhasil diurai.
     */
    public boolean tryUntangle(Player player, long guiOpenedAtMs) {
        long elapsed = System.currentTimeMillis() - guiOpenedAtMs;
        if (elapsed < MIN_HUMAN_UNTANGLE_MS) {
            Tracker t = trackers.computeIfAbsent(player.getUniqueId(), k -> new Tracker());
            t.lastActivityMs = System.currentTimeMillis();
            t.consecutiveFails++;
            t.tangledReason = "Instant packet-click untangle (" + elapsed + "ms)";
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
            maybeNotifyStaff(player, t, System.currentTimeMillis());
            return false;
        }
        markUntangled(player);
        return true;
    }

    public void markUntangled(Player player) {
        Tracker t = trackers.get(player.getUniqueId());
        if (t != null) {
            t.tangled = false;
            t.tangledReason = "";
            t.suspicionPoints = 0;
            t.consecutiveFails = 0;
            t.stationaryStreak = 0;
            t.castIntervalsMs.clear();
            t.reactionTimesMs.clear();
            t.lastActivityMs = System.currentTimeMillis();
        }
        Messages msg = plugin.getConfigManager().messages();
        player.sendMessage(msg.parse(msg.raw("prefix", "") + "<green>✔ Senar berhasil diurai! Kamu bisa melanjutkan memancing.</green>"));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
    }

    /** Dipanggil admin via {@code /ggfish antimacro clear <player>} untuk mereset status kusut &amp; kecurigaan. */
    public void forceClear(Player player) {
        trackers.remove(player.getUniqueId());
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof LineTangledGui) {
            player.closeInventory();
        }
    }

    public void markWrongClick(Player player) {
        Tracker t = trackers.computeIfAbsent(player.getUniqueId(), k -> new Tracker());
        long now = System.currentTimeMillis();
        t.lastActivityMs = now;
        t.consecutiveFails++;
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
        maybeNotifyStaff(player, t, now);
    }

    public void clearPlayer(UUID playerUuid) {
        trackers.remove(playerUuid);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        Tracker t = trackers.get(uuid);
        if (t != null && !t.tangled && t.suspicionPoints == 0) {
            trackers.remove(uuid);
        }
        purgeStaleTrackers();
    }

    private void purgeStaleTrackers() {
        long cutoff = System.currentTimeMillis() - STALE_TRACKER_TTL_MS;
        trackers.entrySet().removeIf(entry ->
            entry.getValue().lastActivityMs < cutoff && Bukkit.getPlayer(entry.getKey()) == null
        );
    }

    private void openTanglePrompt(Player player, Tracker t) {
        Messages msg = plugin.getConfigManager().messages();
        player.sendMessage(msg.parse(
            msg.raw("prefix", "") + "<gold><bold>⚠ Senar Kusut!</bold></gold> <gray>Klik ikon <gold>Senar Kusut yang bersinar</gold> untuk mengurainya.</gray>"
        ));
        player.playSound(player.getLocation(), Sound.BLOCK_TRIPWIRE_DETACH, 0.8f, 0.9f);
        new LineTangledGui(plugin, player, this).open(player);
    }

    private void maybeNotifyStaff(Player suspect, Tracker t, long now) {
        if (t.consecutiveFails < STAFF_ALERT_FAIL_THRESHOLD) return;
        if (t.consecutiveFails % STAFF_ALERT_FAIL_THRESHOLD != 0) return;
        if ((now - t.lastStaffAlertMs) < STAFF_ALERT_COOLDOWN_MS) return;
        t.lastStaffAlertMs = now;
        notifyStaff(suspect, t);
    }

    private void notifyStaff(Player suspect, Tracker t) {
        Location loc = suspect.getLocation();
        String locText = String.format("%s (%d, %d, %d)",
            loc.getWorld() != null ? loc.getWorld().getName() : "world",
            loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());

        Messages msg = plugin.getConfigManager().messages();
        Component staffAlert = msg.parse(
            msg.raw("prefix", "") + "<red><bold>[Staff Alert]</bold></red> <white>" + suspect.getName()
                + "</white> <gray>gagal/abaikan verifikasi Line Tangled (<white>" + t.consecutiveFails
                + "x</white>) — " + t.tangledReason + " @ " + locText + "</gray>"
        );
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("ggfish.admin.alerts")) {
                online.sendMessage(staffAlert);
            }
        }
        plugin.getSLF4JLogger().warn("[Anti-Macro Alert] {} failed Line Tangled {}x ({}) at {}",
            suspect.getName(), t.consecutiveFails, t.tangledReason, locText);

        if (plugin.getDiscordWebhookService() != null) {
            plugin.getDiscordWebhookService().sendAntiMacroAlert(suspect.getName(), t.tangledReason, t.consecutiveFails, locText);
        }
    }

    private static void pushWindow(Deque<Long> q, long value) {
        q.addLast(value);
        while (q.size() > WINDOW_SIZE) {
            q.removeFirst();
        }
    }

    private static double stdDev(Deque<Long> values) {
        if (values.size() < 2) return Double.MAX_VALUE;
        double mean = 0.0;
        for (long v : values) mean += v;
        mean /= values.size();
        double sumSq = 0.0;
        for (long v : values) {
            double d = v - mean;
            sumSq += d * d;
        }
        return Math.sqrt(sumSq / values.size());
    }
}
