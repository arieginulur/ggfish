package id.gukgukcraft.ggfish.database;

import id.gukgukcraft.ggfish.GGFish;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Layanan administrasi data pemain 100% asynchronous &amp; transaksional:
 * <ul>
 *     <li><b>Reset Data:</b> {@code all | level | gear | fishnet | bestiary}</li>
 *     <li><b>Account Migration (Import akun lama yang hilang → akun baru):</b>
 *         mode {@code progress | gear | full} — <b>MOVE atomik (bukan copy)</b> untuk mencegah duplikasi!</li>
 * </ul>
 */
public final class PlayerDataAdminService {

    public enum ResetScope {
        ALL("all", "Reset TOTAL seluruh data memancing (profil, level, gear, tas, bestiary, missions)"),
        LEVEL("level", "Reset Fishing Level ke Lv 1, XP 0, & statistik tangkapan"),
        GEAR("gear", "Hapus Rod/Reel Locker, Line/Hook Stock, Bait Bag, & Rig Presets"),
        FISHNET("fishnet", "Kosongkan seluruh ikan di Fish Net"),
        BESTIARY("bestiary", "Reset Bestiary & progres Zone Missions");

        private final String key;
        private final String description;

        ResetScope(String key, String description) {
            this.key = key;
            this.description = description;
        }

        public String key() { return key; }
        public String description() { return description; }

        public static Optional<ResetScope> parse(String raw) {
            if (raw == null || raw.isBlank()) return Optional.empty();
            String s = raw.trim().toLowerCase(Locale.ROOT);
            for (ResetScope sc : values()) {
                if (sc.key.equals(s)) return Optional.of(sc);
            }
            return Optional.empty();
        }
    }

    public enum MigrateMode {
        PROGRESS("progress", "Level, XP, Tier Tas/Slot, Bestiary, Missions, Badges, & Global Records (TANPA gear/ikan)"),
        GEAR("gear", "Semua di progress + Rod & Reel permanen (TANPA ikan di Fish Net & consumables)"),
        FULL("full", "SELURUH data termasuk Rod/Reel, Line/Hook, Bait Bag, & Fish Net (akun lama dihapus total!)");

        private final String key;
        private final String description;

        MigrateMode(String key, String description) {
            this.key = key;
            this.description = description;
        }

        public String key() { return key; }
        public String description() { return description; }

        public static Optional<MigrateMode> parse(String raw) {
            if (raw == null || raw.isBlank()) return Optional.empty();
            String s = raw.trim().toLowerCase(Locale.ROOT);
            for (MigrateMode m : values()) {
                if (m.key.equals(s)) return Optional.of(m);
            }
            return Optional.empty();
        }
    }

    public record TargetIdentity(UUID uuid, String username, boolean existsInDb) {}
    public record AdminResult(boolean success, String message) {}

    private final GGFish plugin;
    private final DatabaseManager db;

    public PlayerDataAdminService(GGFish plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    /** Menjalankan reset data pemain secara async, mengevict cache online SEBELUM SQL agar auto-save tidak menimpa balik. */
    public CompletableFuture<AdminResult> resetPlayerAsync(String targetQuery, ResetScope scope) {
        // Jika target sedang online, hentikan sesi & keluarkan cache terlebih dahulu sebelum transaksi SQL berjalan
        Player onlineHint = Bukkit.getPlayerExact(targetQuery);
        if (onlineHint == null) {
            UUID parsed = tryParseUuid(targetQuery.trim());
            if (parsed != null) onlineHint = Bukkit.getPlayer(parsed);
        }
        CompletableFuture<Void> preFlush = CompletableFuture.completedFuture(null);
        if (onlineHint != null) {
            UUID hintUuid = onlineHint.getUniqueId();
            if (plugin.getMinigameManager() != null) {
                plugin.getMinigameManager().cancelSession(hintUuid, true);
            }
            preFlush = plugin.getPlayerDataCache().awaitPendingAndEvict(hintUuid);
        }

        return preFlush.thenCompose(ignored -> db.supplyAsync(conn -> {
            try {
                Optional<TargetIdentity> idOpt = resolveExisting(conn, targetQuery);
                if (idOpt.isEmpty()) {
                    return new AdminResult(false, "Data pemain '" + targetQuery + "' tidak ditemukan di database GGFish.");
                }
                TargetIdentity target = idOpt.get();
                String uuidStr = target.uuid().toString();
                plugin.getPlayerDataCache().evictWithoutSave(target.uuid());

                boolean prevAuto = conn.getAutoCommit();
                conn.setAutoCommit(false);
                try {
                    switch (scope) {
                        case ALL -> {
                            execUpdate(conn, "DELETE FROM gf_global_records WHERE holder_uuid = ?", uuidStr);
                            execUpdate(conn, "DELETE FROM gf_players WHERE uuid = ?", uuidStr);
                        }
                        case LEVEL -> execUpdate(conn,
                            "UPDATE gf_players SET fishing_level = 1, fishing_xp = 0, total_caught = 0, total_weight_caught = 0.0 WHERE uuid = ?",
                            uuidStr);
                        case GEAR -> {
                            execUpdate(conn, "DELETE FROM gf_player_rods WHERE player_uuid = ?", uuidStr);
                            execUpdate(conn, "DELETE FROM gf_player_reels WHERE player_uuid = ?", uuidStr);
                            execUpdate(conn, "DELETE FROM gf_player_rigs WHERE player_uuid = ?", uuidStr);
                            execUpdate(conn, "DELETE FROM gf_player_tackle_stock WHERE player_uuid = ?", uuidStr);
                            execUpdate(conn, "DELETE FROM gf_bait_bag WHERE player_uuid = ?", uuidStr);
                        }
                        case FISHNET -> execUpdate(conn, "DELETE FROM gf_fish_net WHERE player_uuid = ?", uuidStr);
                        case BESTIARY -> {
                            execUpdate(conn, "DELETE FROM gf_bestiary WHERE player_uuid = ?", uuidStr);
                            execUpdate(conn, "DELETE FROM gf_player_missions WHERE player_uuid = ?", uuidStr);
                        }
                    }
                    conn.commit();
                } catch (SQLException e) {
                    conn.rollback();
                    throw e;
                } finally {
                    conn.setAutoCommit(prevAuto);
                }

                // Sinkronisasi ke Main Thread untuk pemain online + refresh cache global
                Bukkit.getScheduler().runTask(plugin, () -> {
                    Player online = Bukkit.getPlayer(target.uuid());
                    if (online != null && online.isOnline()) {
                        if (plugin.getMinigameManager() != null) {
                            plugin.getMinigameManager().cancelSession(target.uuid(), true);
                        }
                        if (scope == ResetScope.ALL || scope == ResetScope.GEAR) {
                            plugin.getRigItemService().unequipRod(online);
                        }
                        if (scope == ResetScope.ALL || scope == ResetScope.FISHNET) {
                            plugin.getHoldFishService().clearHoldFish(online);
                        }
                        plugin.getPlayerDataCache().evictWithoutSave(target.uuid());
                        plugin.getPlayerDataCache().loadAsync(target.uuid(), online.getName());
                    }
                    plugin.getProgressionService().loadGlobalRecordsAsync();
                    if (plugin.getLeaderboardService() != null) {
                        plugin.getLeaderboardService().refreshAsync();
                    }
                });

                return new AdminResult(true, "Berhasil reset [" + scope.key() + "] untuk " + target.username() + " (" + uuidStr + ").");
            } catch (SQLException e) {
                plugin.getSLF4JLogger().error("Admin reset failed for {}", targetQuery, e);
                return new AdminResult(false, "Gagal reset database: " + e.getMessage());
            }
        }));
    }

    /**
     * Migrasi (MOVE atomik — bukan copy) data akun lama ke akun baru.
     * Menolak jika akun lama sedang online atau UUID sama.
     */
    public CompletableFuture<AdminResult> migrateAccountAsync(String oldQuery, String newQuery, MigrateMode mode) {
        // Pre-resolve online player on main/calling thread & flush/evict sebelum transaksi SQL agar auto-save tidak menimpa migrasi
        Player onlineNewHint = Bukkit.getPlayerExact(newQuery);
        if (onlineNewHint == null) {
            UUID parsedNew = tryParseUuid(newQuery.trim());
            if (parsedNew != null) onlineNewHint = Bukkit.getPlayer(parsedNew);
        }
        UUID onlineNewUuid = onlineNewHint != null ? onlineNewHint.getUniqueId() : null;
        String onlineNewName = onlineNewHint != null ? onlineNewHint.getName() : null;

        CompletableFuture<Void> preFlushNew = CompletableFuture.completedFuture(null);
        if (onlineNewUuid != null) {
            if (plugin.getMinigameManager() != null) {
                plugin.getMinigameManager().cancelSession(onlineNewUuid, true);
            }
            preFlushNew = plugin.getPlayerDataCache().awaitPendingAndEvict(onlineNewUuid);
        }

        return preFlushNew.thenCompose(ignored -> db.supplyAsync(conn -> {
            try {
                Optional<TargetIdentity> oldOpt = resolveExisting(conn, oldQuery);
                if (oldOpt.isEmpty()) {
                    return new AdminResult(false, "Akun lama '" + oldQuery + "' tidak ditemukan di database GGFish.");
                }
                TargetIdentity oldId = oldOpt.get();

                if (Bukkit.getPlayer(oldId.uuid()) != null) {
                    return new AdminResult(false, "Akun lama '" + oldId.username()
                        + "' sedang ONLINE! Kick/logout akun lama terlebih dahulu sebelum migrasi.");
                }

                TargetIdentity newId = resolveNewTarget(conn, newQuery, onlineNewUuid, onlineNewName);
                if (newId == null) {
                    return new AdminResult(false, "Akun baru '" + newQuery
                        + "' tidak dikenali. Pastikan akun baru sedang online, pernah login, atau masukkan UUID valid.");
                }
                if (oldId.uuid().equals(newId.uuid())) {
                    return new AdminResult(false, "Akun lama dan akun baru memiliki UUID yang sama!");
                }

                String oldU = oldId.uuid().toString();
                String newU = newId.uuid().toString();
                String newName = newId.username();

                boolean prevAuto = conn.getAutoCommit();
                conn.setAutoCommit(false);
                try {
                    ensurePlayerRowExists(conn, newU, newName);

                    // 1. Progress (selalu ikut di PROGRESS, GEAR, FULL)
                    copyCoreProgress(conn, oldU, newU);
                    mergeBestiary(conn, oldU, newU);
                    mergeMissions(conn, oldU, newU);
                    mergeBadges(conn, oldU, newU);
                    execUpdate(conn, "UPDATE gf_global_records SET holder_uuid = ?, holder_name = ? WHERE holder_uuid = ?",
                        newU, newName, oldU);

                    // 2. Permanent Soulbound Gear (GEAR & FULL)
                    if (mode == MigrateMode.GEAR || mode == MigrateMode.FULL) {
                        mergeRods(conn, oldU, newU);
                        mergeReels(conn, oldU, newU);
                    }

                    // 3. Consumables, Rigs, & Fish Net (hanya FULL)
                    if (mode == MigrateMode.FULL) {
                        execUpdate(conn, "DELETE FROM gf_player_rigs WHERE player_uuid = ?", newU);
                        execUpdate(conn, "UPDATE gf_player_rigs SET player_uuid = ? WHERE player_uuid = ?", newU, oldU);
                        mergeTackleStock(conn, oldU, newU);
                        mergeBaitBag(conn, oldU, newU);
                        execUpdate(conn, "UPDATE gf_fish_net SET player_uuid = ? WHERE player_uuid = ?", newU, oldU);
                    } else if (mode == MigrateMode.GEAR) {
                        // Pindahkan preset Rod/Reel saja (tanpa consumable line/hook/bait di rig)
                        copyRodReelPresetsOnly(conn, oldU, newU);
                    }

                    // 4. Anti-Dupe Cleanup pada akun lama (MOVE, bukan COPY!)
                    if (mode == MigrateMode.FULL) {
                        execUpdate(conn, "DELETE FROM gf_players WHERE uuid = ?", oldU);
                    } else {
                        execUpdate(conn,
                            "UPDATE gf_players SET fishing_level = 1, fishing_xp = 0, total_caught = 0, total_weight_caught = 0.0, "
                                + "fish_net_level = 1, bait_bag_level = 1, unlocked_rig_slots = 1, active_rig_slot = 1, active_badge_id = NULL "
                                + "WHERE uuid = ?", oldU);
                        execUpdate(conn, "DELETE FROM gf_bestiary WHERE player_uuid = ?", oldU);
                        execUpdate(conn, "DELETE FROM gf_player_missions WHERE player_uuid = ?", oldU);
                        execUpdate(conn, "DELETE FROM gf_player_badges WHERE player_uuid = ?", oldU);
                        if (mode == MigrateMode.GEAR) {
                            execUpdate(conn, "DELETE FROM gf_player_rods WHERE player_uuid = ?", oldU);
                            execUpdate(conn, "DELETE FROM gf_player_reels WHERE player_uuid = ?", oldU);
                            execUpdate(conn, "UPDATE gf_player_rigs SET rod_id = NULL, reel_id = NULL WHERE player_uuid = ?", oldU);
                        }
                    }

                    conn.commit();
                } catch (SQLException e) {
                    conn.rollback();
                    throw e;
                } finally {
                    conn.setAutoCommit(prevAuto);
                }

                Bukkit.getScheduler().runTask(plugin, () -> {
                    Player onlineNew = Bukkit.getPlayer(newId.uuid());
                    if (onlineNew != null && onlineNew.isOnline()) {
                        plugin.getRigItemService().unequipRod(onlineNew);
                        plugin.getHoldFishService().clearHoldFish(onlineNew);
                        plugin.getPlayerDataCache().evictWithoutSave(newId.uuid());
                        plugin.getPlayerDataCache().loadAsync(newId.uuid(), onlineNew.getName());
                    }
                    plugin.getProgressionService().loadGlobalRecordsAsync();
                    if (plugin.getLeaderboardService() != null) {
                        plugin.getLeaderboardService().refreshAsync();
                    }
                });

                return new AdminResult(true, "Migrasi [" + mode.key().toUpperCase(Locale.ROOT) + "] berhasil! "
                    + oldId.username() + " (" + oldU + ") → " + newName + " (" + newU + ").");
            } catch (SQLException e) {
                plugin.getSLF4JLogger().error("Account migration failed {} -> {}", oldQuery, newQuery, e);
                return new AdminResult(false, "Gagal migrasi database: " + e.getMessage());
            }
        }));
    }

    // ------------------------------------------------------------------ SQL Helpers

    private Optional<TargetIdentity> resolveExisting(Connection conn, String query) throws SQLException {
        if (query == null || query.isBlank()) return Optional.empty();
        String trimmed = query.trim();
        UUID parsed = tryParseUuid(trimmed);
        if (parsed != null) {
            try (PreparedStatement ps = conn.prepareStatement("SELECT uuid, username FROM gf_players WHERE uuid = ?")) {
                ps.setString(1, parsed.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return Optional.of(new TargetIdentity(UUID.fromString(rs.getString("uuid")), rs.getString("username"), true));
                    }
                }
            }
            return Optional.empty();
        }
        try (PreparedStatement ps = conn.prepareStatement(
            "SELECT uuid, username FROM gf_players WHERE LOWER(username) = LOWER(?) ORDER BY last_seen DESC LIMIT 1")) {
            ps.setString(1, trimmed);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(new TargetIdentity(UUID.fromString(rs.getString("uuid")), rs.getString("username"), true));
                }
            }
        }
        return Optional.empty();
    }

    private TargetIdentity resolveNewTarget(Connection conn, String query, UUID onlineUuid, String onlineName) throws SQLException {
        if (onlineUuid != null) {
            return new TargetIdentity(onlineUuid, onlineName, resolveExisting(conn, onlineUuid.toString()).isPresent());
        }
        Optional<TargetIdentity> fromDb = resolveExisting(conn, query);
        if (fromDb.isPresent()) return fromDb.get();
        UUID parsed = tryParseUuid(query.trim());
        if (parsed != null) {
            return new TargetIdentity(parsed, parsed.toString().substring(0, 8), false);
        }
        return null;
    }

    private static void ensurePlayerRowExists(Connection conn, String uuid, String username) throws SQLException {
        execUpdate(conn, "INSERT IGNORE INTO gf_players (uuid, username) VALUES (?, ?)", uuid, username);
    }

    private static void copyCoreProgress(Connection conn, String oldU, String newU) throws SQLException {
        final String sql = """
            UPDATE gf_players dst
            JOIN gf_players src ON src.uuid = ?
            SET dst.fishing_level = GREATEST(dst.fishing_level, src.fishing_level),
                dst.fishing_xp = CASE WHEN src.fishing_level > dst.fishing_level THEN src.fishing_xp ELSE GREATEST(dst.fishing_xp, src.fishing_xp) END,
                dst.total_caught = dst.total_caught + src.total_caught,
                dst.total_weight_caught = dst.total_weight_caught + src.total_weight_caught,
                dst.fish_net_level = GREATEST(dst.fish_net_level, src.fish_net_level),
                dst.bait_bag_level = GREATEST(dst.bait_bag_level, src.bait_bag_level),
                dst.unlocked_rig_slots = GREATEST(dst.unlocked_rig_slots, src.unlocked_rig_slots),
                dst.active_badge_id = COALESCE(dst.active_badge_id, src.active_badge_id)
            WHERE dst.uuid = ?
            """;
        execUpdate(conn, sql, oldU, newU);
    }

    private static void mergeBestiary(Connection conn, String oldU, String newU) throws SQLException {
        final String sql = """
            INSERT INTO gf_bestiary (player_uuid, fish_id, caught_count, max_weight_kg, max_length_cm, highest_tier, first_caught_at)
            SELECT ?, fish_id, caught_count, max_weight_kg, max_length_cm, highest_tier, first_caught_at
            FROM gf_bestiary WHERE player_uuid = ?
            ON DUPLICATE KEY UPDATE
                caught_count = gf_bestiary.caught_count + VALUES(caught_count),
                max_weight_kg = GREATEST(gf_bestiary.max_weight_kg, VALUES(max_weight_kg)),
                max_length_cm = GREATEST(gf_bestiary.max_length_cm, VALUES(max_length_cm)),
                highest_tier = ELT(
                    GREATEST(
                        FIELD(gf_bestiary.highest_tier, 'YOUNG', 'COMMON', 'TROPHY', 'UNIQUE'),
                        FIELD(VALUES(highest_tier), 'YOUNG', 'COMMON', 'TROPHY', 'UNIQUE')
                    ),
                    'YOUNG', 'COMMON', 'TROPHY', 'UNIQUE'
                )
            """;
        execUpdate(conn, sql, newU, oldU);
    }

    private static void mergeMissions(Connection conn, String oldU, String newU) throws SQLException {
        final String sql = """
            INSERT INTO gf_player_missions (player_uuid, mission_id, progress, completed, claimed)
            SELECT ?, mission_id, progress, completed, claimed
            FROM gf_player_missions WHERE player_uuid = ?
            ON DUPLICATE KEY UPDATE
                progress = GREATEST(gf_player_missions.progress, VALUES(progress)),
                completed = (gf_player_missions.completed OR VALUES(completed)),
                claimed = (gf_player_missions.claimed OR VALUES(claimed))
            """;
        execUpdate(conn, sql, newU, oldU);
    }

    private static void mergeBadges(Connection conn, String oldU, String newU) throws SQLException {
        execUpdate(conn,
            "INSERT IGNORE INTO gf_player_badges (player_uuid, badge_id, unlocked_at) "
                + "SELECT ?, badge_id, unlocked_at FROM gf_player_badges WHERE player_uuid = ?",
            newU, oldU);
    }

    private static void mergeRods(Connection conn, String oldU, String newU) throws SQLException {
        final String sql = """
            INSERT INTO gf_player_rods (player_uuid, rod_id, durability, total_caught, unlocked_at)
            SELECT ?, rod_id, durability, total_caught, unlocked_at
            FROM gf_player_rods WHERE player_uuid = ?
            ON DUPLICATE KEY UPDATE
                durability = GREATEST(gf_player_rods.durability, VALUES(durability)),
                total_caught = gf_player_rods.total_caught + VALUES(total_caught)
            """;
        execUpdate(conn, sql, newU, oldU);
    }

    private static void mergeReels(Connection conn, String oldU, String newU) throws SQLException {
        final String sql = """
            INSERT INTO gf_player_reels (player_uuid, reel_id, durability, unlocked_at)
            SELECT ?, reel_id, durability, unlocked_at
            FROM gf_player_reels WHERE player_uuid = ?
            ON DUPLICATE KEY UPDATE
                durability = GREATEST(gf_player_reels.durability, VALUES(durability))
            """;
        execUpdate(conn, sql, newU, oldU);
    }

    private static void copyRodReelPresetsOnly(Connection conn, String oldU, String newU) throws SQLException {
        final String sql = """
            INSERT INTO gf_player_rigs (player_uuid, rig_slot, rod_id, reel_id, line_id, line_durability, hook_or_lure_id, hook_or_lure_durability, bait_id, bait_amount)
            SELECT ?, rig_slot, rod_id, reel_id, NULL, 100.0, NULL, 100.0, NULL, 0
            FROM gf_player_rigs WHERE player_uuid = ?
            ON DUPLICATE KEY UPDATE
                rod_id = COALESCE(VALUES(rod_id), gf_player_rigs.rod_id),
                reel_id = COALESCE(VALUES(reel_id), gf_player_rigs.reel_id)
            """;
        execUpdate(conn, sql, newU, oldU);
    }

    private static void mergeTackleStock(Connection conn, String oldU, String newU) throws SQLException {
        final String sql = """
            INSERT INTO gf_player_tackle_stock (player_uuid, item_type, item_id, amount)
            SELECT ?, item_type, item_id, amount
            FROM gf_player_tackle_stock WHERE player_uuid = ?
            ON DUPLICATE KEY UPDATE
                amount = LEAST(CASE WHEN item_type = 'LINE' THEN 500 ELSE 64 END, gf_player_tackle_stock.amount + VALUES(amount))
            """;
        execUpdate(conn, sql, newU, oldU);
    }

    private static void mergeBaitBag(Connection conn, String oldU, String newU) throws SQLException {
        final String sql = """
            INSERT INTO gf_bait_bag (player_uuid, bait_id, amount)
            SELECT ?, bait_id, amount
            FROM gf_bait_bag WHERE player_uuid = ?
            ON DUPLICATE KEY UPDATE
                amount = gf_bait_bag.amount + VALUES(amount)
            """;
        execUpdate(conn, sql, newU, oldU);
    }

    private static void execUpdate(Connection conn, String sql, String... params) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setString(i + 1, params[i]);
            }
            ps.executeUpdate();
        }
    }

    private static UUID tryParseUuid(String raw) {
        if (raw == null || raw.length() != 36) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
