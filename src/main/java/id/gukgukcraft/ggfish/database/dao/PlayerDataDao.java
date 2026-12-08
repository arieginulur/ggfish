package id.gukgukcraft.ggfish.database.dao;

import id.gukgukcraft.ggfish.config.ContentRegistry;
import id.gukgukcraft.ggfish.config.model.Enums.HookType;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Bait;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.HookLure;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Line;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Reel;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Rod;
import id.gukgukcraft.ggfish.config.model.WeightTier;
import id.gukgukcraft.ggfish.database.model.CaughtFish;
import id.gukgukcraft.ggfish.database.model.OwnedReel;
import id.gukgukcraft.ggfish.database.model.OwnedRod;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.PlayerSettingsEnums.CatchMode;
import id.gukgukcraft.ggfish.database.model.PlayerSettingsEnums.ControlMode;
import id.gukgukcraft.ggfish.database.model.PlayerSettingsEnums.EventAlertMode;
import id.gukgukcraft.ggfish.database.model.ProgressionModels.BestiaryEntry;
import id.gukgukcraft.ggfish.database.model.ProgressionModels.MissionProgress;
import id.gukgukcraft.ggfish.database.model.RigLoadout;
import org.slf4j.Logger;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * DAO sinkron untuk dipanggil HANYA dari worker thread DB (atau saat {@code onDisable}).
 * Mengelola tabel {@code gf_players}, {@code gf_player_rods}, {@code gf_player_reels}, {@code gf_player_rigs}.
 */
public final class PlayerDataDao {

    private static final int LOCK_WAIT_RETRIES = 5;
    private static final long LOCK_WAIT_MS = 250L;

    private final Logger logger;

    public PlayerDataDao(Logger logger) {
        this.logger = logger;
    }

    public PlayerProfile loadOrCreate(
        Connection conn,
        UUID uuid,
        String username,
        ContentRegistry registry,
        boolean grantStarter
    ) throws SQLException {
        waitForSessionLockIfNeeded(conn, uuid);

        PlayerProfile profile = selectPlayer(conn, uuid);
        if (profile == null) {
            profile = PlayerProfile.createDefault(uuid, username);
            if (grantStarter) {
                grantStarterGear(profile, registry);
            } else {
                profile.putRig(RigLoadout.empty(1));
            }
            saveProfile(conn, profile, false);
            profile.clearDirty();
            return profile;
        }

        profile.setUsername(username);
        loadRods(conn, profile);
        loadReels(conn, profile);
        loadRigs(conn, profile);
        loadFishNet(conn, profile);
        loadBaitBag(conn, profile);
        loadTackleStock(conn, profile);
        loadBestiary(conn, profile);
        loadMissions(conn, profile);
        loadBadges(conn, profile);
        acquireSessionLock(conn, uuid, username);
        profile.clearDirty();
        return profile;
    }

    public void saveProfile(Connection conn, PlayerProfile profile, boolean releaseLock) throws SQLException {
        boolean prevAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            upsertPlayer(conn, profile, releaseLock);
            syncRods(conn, profile);
            syncReels(conn, profile);
            upsertRigs(conn, profile);
            syncBaitBag(conn, profile);
            syncTackleStock(conn, profile);
            upsertBestiary(conn, profile);
            upsertMissions(conn, profile);
            upsertBadges(conn, profile);
            conn.commit();
        } catch (SQLException e) {
            try {
                conn.rollback();
            } catch (SQLException suppressed) {
                e.addSuppressed(suppressed);
            }
            throw e;
        } finally {
            conn.setAutoCommit(prevAutoCommit);
        }
    }

    // ------------------------------------------------------------------ lock & select

    private void waitForSessionLockIfNeeded(Connection conn, UUID uuid) throws SQLException {
        final String sql = "SELECT session_lock_until, NOW() AS db_now FROM gf_players WHERE uuid = ?";
        for (int attempt = 0; attempt < LOCK_WAIT_RETRIES; attempt++) {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return;
                    Timestamp lockUntil = rs.getTimestamp("session_lock_until");
                    Timestamp dbNow = rs.getTimestamp("db_now");
                    if (lockUntil == null || dbNow == null || !lockUntil.after(dbNow)) {
                        return;
                    }
                }
            }
            try {
                Thread.sleep(LOCK_WAIT_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        logger.debug("Proceeding to load {} after waiting for previous session lock.", uuid);
    }

    private void acquireSessionLock(Connection conn, UUID uuid, String username) throws SQLException {
        final String sql = """
            UPDATE gf_players
            SET username = ?, session_lock_until = DATE_ADD(NOW(), INTERVAL 5 MINUTE)
            WHERE uuid = ?
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        }
    }

    private PlayerProfile selectPlayer(Connection conn, UUID uuid) throws SQLException {
        final String sql = """
            SELECT username, fishing_level, fishing_xp, total_caught, total_weight_caught,
                   fish_net_level, bait_bag_level, unlocked_rig_slots, active_rig_slot,
                   active_badge_id, catch_mode, protect_trophy, sell_protect_trophy,
                   control_mode, event_alert_mode
            FROM gf_players
            WHERE uuid = ?
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new PlayerProfile(
                    uuid,
                    rs.getString("username"),
                    rs.getInt("fishing_level"),
                    rs.getLong("fishing_xp"),
                    rs.getInt("total_caught"),
                    rs.getDouble("total_weight_caught"),
                    rs.getInt("fish_net_level"),
                    rs.getInt("bait_bag_level"),
                    rs.getInt("unlocked_rig_slots"),
                    rs.getInt("active_rig_slot"),
                    rs.getString("active_badge_id"),
                    parseEnum(rs.getString("catch_mode"), CatchMode.class, CatchMode.AUTO_KEEP),
                    rs.getBoolean("protect_trophy"),
                    rs.getBoolean("sell_protect_trophy"),
                    parseEnum(rs.getString("control_mode"), ControlMode.class, ControlMode.AUTO),
                    parseEnum(rs.getString("event_alert_mode"), EventAlertMode.class, EventAlertMode.ACTIVE_ONLY)
                );
            }
        }
    }

    private void loadRods(Connection conn, PlayerProfile profile) throws SQLException {
        final String sql = "SELECT rod_id, durability, total_caught FROM gf_player_rods WHERE player_uuid = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, profile.uuid().toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    profile.putRod(new OwnedRod(
                        rs.getString("rod_id"),
                        rs.getDouble("durability"),
                        rs.getInt("total_caught")
                    ));
                }
            }
        }
    }

    private void loadReels(Connection conn, PlayerProfile profile) throws SQLException {
        final String sql = "SELECT reel_id, durability FROM gf_player_reels WHERE player_uuid = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, profile.uuid().toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    profile.putReel(new OwnedReel(
                        rs.getString("reel_id"),
                        rs.getDouble("durability")
                    ));
                }
            }
        }
    }

    private void loadRigs(Connection conn, PlayerProfile profile) throws SQLException {
        final String sql = """
            SELECT rig_slot, rod_id, reel_id, line_id, line_durability,
                   hook_or_lure_id, hook_or_lure_durability, bait_id, bait_amount
            FROM gf_player_rigs
            WHERE player_uuid = ?
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, profile.uuid().toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    profile.putRig(new RigLoadout(
                        rs.getInt("rig_slot"),
                        rs.getString("rod_id"),
                        rs.getString("reel_id"),
                        rs.getString("line_id"),
                        rs.getDouble("line_durability"),
                        rs.getString("hook_or_lure_id"),
                        rs.getDouble("hook_or_lure_durability"),
                        rs.getString("bait_id"),
                        rs.getInt("bait_amount")
                    ));
                }
            }
        }
    }

    private void loadFishNet(Connection conn, PlayerProfile profile) throws SQLException {
        final String sql = """
            SELECT catch_id, fish_id, weight_kg, length_cm, weight_tier, origin_zone, base_value, caught_at
            FROM gf_fish_net
            WHERE player_uuid = ?
            ORDER BY catch_id DESC
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, profile.uuid().toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Timestamp ts = rs.getTimestamp("caught_at");
                    profile.addCaughtFish(new CaughtFish(
                        rs.getLong("catch_id"),
                        profile.uuid(),
                        rs.getString("fish_id"),
                        rs.getDouble("weight_kg"),
                        rs.getDouble("length_cm"),
                        parseEnum(rs.getString("weight_tier"), WeightTier.class, WeightTier.COMMON),
                        rs.getString("origin_zone"),
                        rs.getDouble("base_value"),
                        ts != null ? ts.toInstant() : Instant.now()
                    ));
                }
            }
        }
    }

    private void loadBaitBag(Connection conn, PlayerProfile profile) throws SQLException {
        final String sql = "SELECT bait_id, amount FROM gf_bait_bag WHERE player_uuid = ? AND amount > 0";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, profile.uuid().toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    profile.setBaitAmount(rs.getString("bait_id"), rs.getInt("amount"));
                }
            }
        }
    }

    private void loadTackleStock(Connection conn, PlayerProfile profile) throws SQLException {
        final String sql = "SELECT item_type, item_id, amount FROM gf_player_tackle_stock WHERE player_uuid = ? AND amount > 0";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, profile.uuid().toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String type = rs.getString("item_type");
                    String id = rs.getString("item_id");
                    int amt = rs.getInt("amount");
                    if ("LINE".equalsIgnoreCase(type)) {
                        profile.setLineMeters(id, amt);
                    } else if ("HOOK_LURE".equalsIgnoreCase(type)) {
                        profile.setHookLureAmount(id, amt);
                    }
                }
            }
        }
    }

    private void loadBestiary(Connection conn, PlayerProfile profile) throws SQLException {
        final String sql = """
            SELECT fish_id, caught_count, max_weight_kg, max_length_cm, highest_tier, first_caught_at
            FROM gf_bestiary WHERE player_uuid = ?
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, profile.uuid().toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Timestamp ts = rs.getTimestamp("first_caught_at");
                    profile.putBestiary(new BestiaryEntry(
                        rs.getString("fish_id"),
                        rs.getInt("caught_count"),
                        rs.getDouble("max_weight_kg"),
                        rs.getDouble("max_length_cm"),
                        parseEnum(rs.getString("highest_tier"), WeightTier.class, WeightTier.COMMON),
                        ts != null ? ts.toInstant() : Instant.now()
                    ));
                }
            }
        }
    }

    private void loadMissions(Connection conn, PlayerProfile profile) throws SQLException {
        final String sql = "SELECT mission_id, progress, completed, claimed FROM gf_player_missions WHERE player_uuid = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, profile.uuid().toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    profile.putMission(new MissionProgress(
                        rs.getString("mission_id"),
                        rs.getInt("progress"),
                        rs.getBoolean("completed"),
                        rs.getBoolean("claimed")
                    ));
                }
            }
        }
    }

    private void loadBadges(Connection conn, PlayerProfile profile) throws SQLException {
        final String sql = "SELECT badge_id FROM gf_player_badges WHERE player_uuid = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, profile.uuid().toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    profile.unlockBadge(rs.getString("badge_id"));
                }
            }
        }
    }

    // ------------------------------------------------------------------ upserts

    private void upsertPlayer(Connection conn, PlayerProfile p, boolean releaseLock) throws SQLException {
        final String lockExpr = releaseLock ? "NULL" : "DATE_ADD(NOW(), INTERVAL 5 MINUTE)";
        final String sql = """
            INSERT INTO gf_players (
                uuid, username, fishing_level, fishing_xp, total_caught, total_weight_caught,
                fish_net_level, bait_bag_level, unlocked_rig_slots, active_rig_slot,
                active_badge_id, catch_mode, protect_trophy, sell_protect_trophy,
                control_mode, event_alert_mode, session_lock_until
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, """ + lockExpr + """
            )
            ON DUPLICATE KEY UPDATE
                username = VALUES(username),
                fishing_level = VALUES(fishing_level),
                fishing_xp = VALUES(fishing_xp),
                total_caught = VALUES(total_caught),
                total_weight_caught = VALUES(total_weight_caught),
                fish_net_level = VALUES(fish_net_level),
                bait_bag_level = VALUES(bait_bag_level),
                unlocked_rig_slots = VALUES(unlocked_rig_slots),
                active_rig_slot = VALUES(active_rig_slot),
                active_badge_id = VALUES(active_badge_id),
                catch_mode = VALUES(catch_mode),
                protect_trophy = VALUES(protect_trophy),
                sell_protect_trophy = VALUES(sell_protect_trophy),
                control_mode = VALUES(control_mode),
                event_alert_mode = VALUES(event_alert_mode),
                session_lock_until = """ + lockExpr;

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, p.uuid().toString());
            ps.setString(2, p.username());
            ps.setInt(3, p.fishingLevel());
            ps.setLong(4, p.fishingXp());
            ps.setInt(5, p.totalCaught());
            ps.setDouble(6, p.totalWeightCaught());
            ps.setInt(7, p.fishNetLevel());
            ps.setInt(8, p.baitBagLevel());
            ps.setInt(9, p.unlockedRigSlots());
            ps.setInt(10, p.activeRigSlot());
            ps.setString(11, p.activeBadgeId());
            ps.setString(12, p.catchMode().name());
            ps.setBoolean(13, p.protectTrophy());
            ps.setBoolean(14, p.sellProtectTrophy());
            ps.setString(15, p.controlMode().name());
            ps.setString(16, p.eventAlertMode().name());
            ps.executeUpdate();
        }
    }

    private void syncRods(Connection conn, PlayerProfile profile) throws SQLException {
        String uuid = profile.uuid().toString();
        java.util.List<OwnedRod> rods = new java.util.ArrayList<>(profile.ownedRods().values());
        if (rods.isEmpty()) {
            try (PreparedStatement del = conn.prepareStatement("DELETE FROM gf_player_rods WHERE player_uuid = ?")) {
                del.setString(1, uuid);
                del.executeUpdate();
            }
            return;
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(rods.size(), "?"));
        try (PreparedStatement del = conn.prepareStatement(
            "DELETE FROM gf_player_rods WHERE player_uuid = ? AND rod_id NOT IN (" + placeholders + ")")) {
            del.setString(1, uuid);
            int idx = 2;
            for (OwnedRod rod : rods) del.setString(idx++, rod.rodId());
            del.executeUpdate();
        }
        final String sql = """
            INSERT INTO gf_player_rods (player_uuid, rod_id, durability, total_caught)
            VALUES (?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                durability = VALUES(durability),
                total_caught = VALUES(total_caught)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (OwnedRod rod : rods) {
                ps.setString(1, uuid);
                ps.setString(2, rod.rodId());
                ps.setDouble(3, rod.durability());
                ps.setInt(4, rod.totalCaught());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void syncReels(Connection conn, PlayerProfile profile) throws SQLException {
        String uuid = profile.uuid().toString();
        java.util.List<OwnedReel> reels = new java.util.ArrayList<>(profile.ownedReels().values());
        if (reels.isEmpty()) {
            try (PreparedStatement del = conn.prepareStatement("DELETE FROM gf_player_reels WHERE player_uuid = ?")) {
                del.setString(1, uuid);
                del.executeUpdate();
            }
            return;
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(reels.size(), "?"));
        try (PreparedStatement del = conn.prepareStatement(
            "DELETE FROM gf_player_reels WHERE player_uuid = ? AND reel_id NOT IN (" + placeholders + ")")) {
            del.setString(1, uuid);
            int idx = 2;
            for (OwnedReel reel : reels) del.setString(idx++, reel.reelId());
            del.executeUpdate();
        }
        final String sql = """
            INSERT INTO gf_player_reels (player_uuid, reel_id, durability)
            VALUES (?, ?, ?)
            ON DUPLICATE KEY UPDATE
                durability = VALUES(durability)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (OwnedReel reel : reels) {
                ps.setString(1, uuid);
                ps.setString(2, reel.reelId());
                ps.setDouble(3, reel.durability());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void upsertRigs(Connection conn, PlayerProfile profile) throws SQLException {
        if (profile.rigs().isEmpty()) return;
        final String sql = """
            INSERT INTO gf_player_rigs (
                player_uuid, rig_slot, rod_id, reel_id, line_id, line_durability,
                hook_or_lure_id, hook_or_lure_durability, bait_id, bait_amount
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                rod_id = VALUES(rod_id),
                reel_id = VALUES(reel_id),
                line_id = VALUES(line_id),
                line_durability = VALUES(line_durability),
                hook_or_lure_id = VALUES(hook_or_lure_id),
                hook_or_lure_durability = VALUES(hook_or_lure_durability),
                bait_id = VALUES(bait_id),
                bait_amount = VALUES(bait_amount)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            String uuid = profile.uuid().toString();
            for (RigLoadout rig : profile.rigs().values()) {
                ps.setString(1, uuid);
                ps.setInt(2, rig.slot());
                ps.setString(3, rig.rodId());
                ps.setString(4, rig.reelId());
                ps.setString(5, rig.lineId());
                ps.setDouble(6, rig.lineDurability());
                ps.setString(7, rig.hookOrLureId());
                ps.setDouble(8, rig.hookOrLureDurability());
                ps.setString(9, rig.baitId());
                ps.setInt(10, rig.baitAmount());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void syncBaitBag(Connection conn, PlayerProfile profile) throws SQLException {
        String uuid = profile.uuid().toString();
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM gf_bait_bag WHERE player_uuid = ?")) {
            del.setString(1, uuid);
            del.executeUpdate();
        }
        if (profile.baitBag().isEmpty()) return;

        final String sql = "INSERT INTO gf_bait_bag (player_uuid, bait_id, amount) VALUES (?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (Map.Entry<String, Integer> entry : profile.baitBag().entrySet()) {
                if (entry.getValue() <= 0) continue;
                ps.setString(1, uuid);
                ps.setString(2, entry.getKey());
                ps.setInt(3, entry.getValue());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void syncTackleStock(Connection conn, PlayerProfile profile) throws SQLException {
        String uuid = profile.uuid().toString();
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM gf_player_tackle_stock WHERE player_uuid = ?")) {
            del.setString(1, uuid);
            del.executeUpdate();
        }
        if (profile.lineStock().isEmpty() && profile.hookLureStock().isEmpty()) return;

        final String sql = "INSERT INTO gf_player_tackle_stock (player_uuid, item_type, item_id, amount) VALUES (?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (Map.Entry<String, Integer> entry : profile.lineStock().entrySet()) {
                if (entry.getValue() <= 0) continue;
                ps.setString(1, uuid);
                ps.setString(2, "LINE");
                ps.setString(3, entry.getKey());
                ps.setInt(4, entry.getValue());
                ps.addBatch();
            }
            for (Map.Entry<String, Integer> entry : profile.hookLureStock().entrySet()) {
                if (entry.getValue() <= 0) continue;
                ps.setString(1, uuid);
                ps.setString(2, "HOOK_LURE");
                ps.setString(3, entry.getKey());
                ps.setInt(4, entry.getValue());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void upsertBestiary(Connection conn, PlayerProfile profile) throws SQLException {
        if (profile.bestiary().isEmpty()) return;
        final String sql = """
            INSERT INTO gf_bestiary (player_uuid, fish_id, caught_count, max_weight_kg, max_length_cm, highest_tier)
            VALUES (?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                caught_count = VALUES(caught_count),
                max_weight_kg = VALUES(max_weight_kg),
                max_length_cm = VALUES(max_length_cm),
                highest_tier = VALUES(highest_tier)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            String uuid = profile.uuid().toString();
            for (BestiaryEntry e : profile.bestiary().values()) {
                ps.setString(1, uuid);
                ps.setString(2, e.fishId());
                ps.setInt(3, e.caughtCount());
                ps.setDouble(4, e.maxWeightKg());
                ps.setDouble(5, e.maxLengthCm());
                ps.setString(6, e.highestTier().name());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void upsertMissions(Connection conn, PlayerProfile profile) throws SQLException {
        if (profile.missions().isEmpty()) return;
        final String sql = """
            INSERT INTO gf_player_missions (player_uuid, mission_id, progress, completed, claimed)
            VALUES (?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                progress = VALUES(progress),
                completed = VALUES(completed),
                claimed = VALUES(claimed)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            String uuid = profile.uuid().toString();
            for (MissionProgress m : profile.missions().values()) {
                ps.setString(1, uuid);
                ps.setString(2, m.missionId());
                ps.setInt(3, m.progress());
                ps.setBoolean(4, m.isCompleted());
                ps.setBoolean(5, m.isClaimed());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void upsertBadges(Connection conn, PlayerProfile profile) throws SQLException {
        if (profile.unlockedBadges().isEmpty()) return;
        final String sql = "INSERT IGNORE INTO gf_player_badges (player_uuid, badge_id) VALUES (?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            String uuid = profile.uuid().toString();
            for (String badgeId : profile.unlockedBadges()) {
                ps.setString(1, uuid);
                ps.setString(2, badgeId);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    // ------------------------------------------------------------------ starter gear

    private void grantStarterGear(PlayerProfile profile, ContentRegistry registry) {
        Rod starterRod = registry.rod("bamboo_river_rod")
            .orElseGet(() -> registry.rods().values().stream().findFirst().orElse(null));
        Reel starterReel = registry.reel("starter_spin_1000")
            .orElseGet(() -> registry.reels().values().stream().findFirst().orElse(null));
        Line starterLine = registry.line("mono_4kg")
            .orElseGet(() -> registry.lines().values().stream().findFirst().orElse(null));
        HookLure starterHook = registry.hookLure("hook_size_8")
            .orElseGet(() -> registry.hooksLures().values().stream()
                .filter(h -> h.type() == HookType.STANDARD_HOOK)
                .findFirst().orElse(null));
        Bait starterBait = registry.bait("earthworm")
            .orElseGet(() -> registry.baits().values().stream().findFirst().orElse(null));

        RigLoadout slot1 = RigLoadout.empty(1);
        if (starterRod != null) {
            profile.putRod(new OwnedRod(starterRod.id(), starterRod.maxDurability(), 0));
            slot1.setRodId(starterRod.id());
        }
        if (starterReel != null) {
            profile.putReel(new OwnedReel(starterReel.id(), starterReel.maxDurability()));
            slot1.setReelId(starterReel.id());
        }
        if (starterLine != null) {
            slot1.setLine(starterLine.id(), starterLine.maxDurability());
            profile.setLineMeters(starterLine.id(), 75); // Sisa 75m dari 1 spool starter 100m (25m terpasang di Rod!)
        }
        if (starterHook != null) {
            slot1.setHookOrLure(starterHook.id(), starterHook.hasDurability() ? starterHook.maxDurability() : 100.0);
            profile.setHookLureAmount(starterHook.id(), 2); // Cadangan 2x Hook starter di Locker
        }
        if (starterHook != null && starterHook.requiresBait() && starterBait != null) {
            slot1.setBait(starterBait.id(), 16);
            profile.setBaitAmount(starterBait.id(), 32); // Cadangan starter di Bait Bag
        }
        profile.putRig(slot1);
    }

    private static <E extends Enum<E>> E parseEnum(String raw, Class<E> type, E def) {
        if (raw == null || raw.isBlank()) return def;
        try {
            return Enum.valueOf(type, raw);
        } catch (IllegalArgumentException e) {
            return def;
        }
    }
}
