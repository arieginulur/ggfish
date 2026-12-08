package id.gukgukcraft.ggfish.mechanics.progression;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.config.model.BadgeDefinition;
import id.gukgukcraft.ggfish.config.model.MissionDefinition;
import id.gukgukcraft.ggfish.config.model.WeightTier;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;
import id.gukgukcraft.ggfish.database.DatabaseManager;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.ProgressionModels.BestiaryEntry;
import id.gukgukcraft.ggfish.database.model.ProgressionModels.GlobalRecord;
import id.gukgukcraft.ggfish.database.model.ProgressionModels.MissionProgress;
import id.gukgukcraft.ggfish.engine.loot.RolledFish;
import id.gukgukcraft.ggfish.hook.economy.EconomyProvider;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mengelola Bestiary, Global Server Records ({@code gf_global_records}), Zone Missions, &amp; Badges.
 */
public final class ProgressionService {

    private static final long FIRST_DISCOVERY_BONUS_XP = 50L;

    private final GGFish plugin;
    private final DatabaseManager db;
    private final ConcurrentHashMap<String, GlobalRecord> globalRecords = new ConcurrentHashMap<>();

    public ProgressionService(GGFish plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public void loadGlobalRecordsAsync() {
        db.runAsync(conn -> {
            final String sql = """
                SELECT fish_id, holder_uuid, holder_name, weight_kg, length_cm, weight_tier, origin_zone, achieved_at
                FROM gf_global_records
                """;
            try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
                Map<String, GlobalRecord> loaded = new java.util.HashMap<>();
                while (rs.next()) {
                    String fishId = rs.getString("fish_id");
                    Timestamp ts = rs.getTimestamp("achieved_at");
                    WeightTier tier;
                    try {
                        tier = WeightTier.valueOf(rs.getString("weight_tier"));
                    } catch (IllegalArgumentException e) {
                        tier = WeightTier.COMMON;
                    }
                    loaded.put(fishId, new GlobalRecord(
                        fishId,
                        UUID.fromString(rs.getString("holder_uuid")),
                        rs.getString("holder_name"),
                        rs.getDouble("weight_kg"),
                        rs.getDouble("length_cm"),
                        tier,
                        rs.getString("origin_zone"),
                        ts != null ? ts.toInstant() : Instant.now()
                    ));
                }
                globalRecords.keySet().retainAll(loaded.keySet());
                globalRecords.putAll(loaded);
            }
        }).exceptionally(ex -> {
            plugin.getSLF4JLogger().error("Failed loading gf_global_records", ex);
            return null;
        });
    }

    public Optional<GlobalRecord> getGlobalRecord(String fishId) {
        return Optional.ofNullable(fishId == null ? null : globalRecords.get(fishId));
    }

    public Map<String, GlobalRecord> allGlobalRecords() {
        return Collections.unmodifiableMap(globalRecords);
    }

    /** Dipanggil pada setiap tangkapan (baik Keep maupun Auto-Release). */
    public void recordCatchProgression(Player player, PlayerProfile profile, RolledFish fish) {
        Messages msg = plugin.getConfigManager().messages();
        String fishId = fish.definition().id();

        // 1. Bestiary & First-Catch Bonus XP
        Optional<BestiaryEntry> existingOpt = profile.bestiaryEntry(fishId);
        if (existingOpt.isEmpty()) {
            profile.putBestiary(new BestiaryEntry(
                fishId, 1, fish.weightKg(), fish.lengthCm(), fish.weightTier(), Instant.now()
            ));
            profile.markDirty();
            plugin.getLevelService().awardXp(player, profile, FIRST_DISCOVERY_BONUS_XP);
            player.sendMessage(msg.parse(
                msg.raw("prefix", "") + "<aqua><bold>★ SPESIES BARU!</bold></aqua> " + fish.definition().displayName()
                    + " <gray>tercatat di Bestiary! (<yellow>+" + FIRST_DISCOVERY_BONUS_XP + " Bonus XP</yellow>)</gray>"
            ));
        } else {
            boolean newPb = existingOpt.get().recordCatch(fish.weightKg(), fish.lengthCm(), fish.weightTier());
            profile.markDirty();
            if (newPb) {
                player.sendMessage(msg.parse(
                    msg.raw("prefix", "") + "<gold>★ Personal Best Baru!</gold> " + fish.definition().displayName()
                        + " <white>" + fish.formattedWeight() + "</white>"
                ));
            }
        }

        // 2. Global Server Record Check
        GlobalRecord currentRec = globalRecords.get(fishId);
        if (currentRec == null || fish.weightKg() > currentRec.weightKg()) {
            GlobalRecord newRec = new GlobalRecord(
                fishId,
                player.getUniqueId(),
                player.getName(),
                fish.weightKg(),
                fish.lengthCm(),
                fish.weightTier(),
                fish.originZoneId(),
                Instant.now()
            );
            globalRecords.put(fishId, newRec);
            saveGlobalRecordAsync(newRec);

            if (currentRec != null) {
                Bukkit.broadcast(msg.parse(
                    msg.raw("prefix", "") + "<gold><bold>★ REKOR SERVER BARU!</bold></gold> <white>"
                        + player.getName() + "</white> menangkap " + fish.definition().displayName()
                        + " <yellow><bold>" + fish.formattedWeight() + "</bold></yellow>!"
                ));
                if (plugin.getDiscordWebhookService() != null) {
                    String zPlain = resolveZonePlain(fish.originZoneId());
                    plugin.getDiscordWebhookService().sendGlobalRecord(player.getName(), fish, zPlain);
                }
            }
        }

        // 3. Global Broadcast & Discord Webhook untuk UNIQUE Catch
        if (fish.weightTier() == WeightTier.UNIQUE) {
            Bukkit.broadcast(msg.parse(
                msg.raw("prefix", "") + "<light_purple><bold>★ UNIQUE CATCH!</bold></light_purple> <white>"
                    + player.getName() + "</white> menaklukkan " + fish.definition().displayName()
                    + " <gold>" + fish.formattedWeight() + "</gold> <gray>(" + fish.formattedLength() + ")</gray>!"
            ));
            if (plugin.getDiscordWebhookService() != null) {
                plugin.getDiscordWebhookService().sendUniqueCatch(player.getName(), fish, resolveZonePlain(fish.originZoneId()));
            }
        }

        // 4. Advance Matching Zone Missions
        for (MissionDefinition mission : plugin.getConfigManager().registry().missions().values()) {
            MissionDefinition.Objective obj = mission.objective();
            if (obj.fishId() != null && !obj.fishId().equals(fishId)) continue;
            if (obj.minTier() != null && fish.weightTier().ordinal() < obj.minTier().ordinal()) continue;
            if (obj.requiredZoneId() != null && !obj.requiredZoneId().equals(fish.originZoneId())) continue;

            MissionProgress prog = profile.missionProgress(mission.id());
            if (prog.isCompleted()) continue;

            boolean justCompleted = prog.increment(obj.amount());
            profile.markDirty();
            if (justCompleted) {
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
                player.sendMessage(msg.parse(
                    msg.raw("prefix", "") + "<green><bold>✔ MISI SELESAI!</bold></green> " + mission.displayName()
                        + " <gray>— Klaim hadiah di <white>/fish missions</white>!</gray>"
                ));
            }
        }
    }

    public boolean claimMissionReward(Player player, PlayerProfile profile, MissionDefinition mission) {
        MissionProgress prog = profile.missionProgress(mission.id());
        if (!prog.isCompleted() || prog.isClaimed()) return false;

        prog.markClaimed();
        profile.markDirty();

        MissionDefinition.Rewards rew = mission.rewards();
        if (rew.fishingXp() > 0) {
            plugin.getLevelService().awardXp(player, profile, rew.fishingXp());
        }
        EconomyProvider econ = plugin.getHookManager().economy();
        if (rew.money() > 0 && econ.isAvailable()) {
            econ.deposit(player, rew.money());
        }
        if (rew.unlockBadgeId() != null) {
            boolean newlyUnlocked = profile.unlockBadge(rew.unlockBadgeId());
            if (newlyUnlocked) {
                String badgeText = plugin.getConfigManager().registry().badge(rew.unlockBadgeId())
                    .map(BadgeDefinition::displayText)
                    .orElse(rew.unlockBadgeId());
                Messages msg = plugin.getConfigManager().messages();
                player.sendMessage(msg.parse(
                    msg.raw("prefix", "") + "<gold><bold>★ BADGE TERBUKA:</bold></gold> " + badgeText
                        + " <gray>(pasang di /fish profile)</gray>"
                ));
            }
        }

        plugin.getPlayerDataCache().saveProfileAsync(profile);
        return true;
    }

    private String resolveZonePlain(String zoneId) {
        if (zoneId == null || zoneId.isBlank()) return "Open Water";
        String rich = plugin.getConfigManager().registry().zone(zoneId).map(ZoneDefinition::displayName).orElse(zoneId);
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
            .serialize(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(rich));
    }

    private void saveGlobalRecordAsync(GlobalRecord rec) {
        db.runAsync(conn -> upsertGlobalRecord(conn, rec))
            .exceptionally(ex -> {
                plugin.getSLF4JLogger().error("Failed persisting global record for {}", rec.fishId(), ex);
                return null;
            });
    }

    private void upsertGlobalRecord(Connection conn, GlobalRecord rec) throws SQLException {
        final String sql = """
            INSERT INTO gf_global_records (
                fish_id, holder_uuid, holder_name, weight_kg, length_cm, weight_tier, origin_zone
            ) VALUES (?, ?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                holder_uuid = IF(VALUES(weight_kg) > weight_kg, VALUES(holder_uuid), holder_uuid),
                holder_name = IF(VALUES(weight_kg) > weight_kg, VALUES(holder_name), holder_name),
                length_cm = IF(VALUES(weight_kg) > weight_kg, VALUES(length_cm), length_cm),
                weight_tier = IF(VALUES(weight_kg) > weight_kg, VALUES(weight_tier), weight_tier),
                origin_zone = IF(VALUES(weight_kg) > weight_kg, VALUES(origin_zone), origin_zone),
                achieved_at = IF(VALUES(weight_kg) > weight_kg, CURRENT_TIMESTAMP, achieved_at),
                weight_kg = GREATEST(weight_kg, VALUES(weight_kg))
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, rec.fishId());
            ps.setString(2, rec.holderUuid().toString());
            ps.setString(3, rec.holderName());
            ps.setDouble(4, rec.weightKg());
            ps.setDouble(5, rec.lengthCm());
            ps.setString(6, rec.weightTier().name());
            ps.setString(7, rec.originZone());
            ps.executeUpdate();
        }
    }
}
