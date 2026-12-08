package id.gukgukcraft.ggfish.database.dao;

import id.gukgukcraft.ggfish.config.model.WeightTier;
import id.gukgukcraft.ggfish.database.model.CaughtFish;
import id.gukgukcraft.ggfish.engine.loot.RolledFish;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

/** DAO sinkron (dipanggil dari DB async thread) untuk tabel transient {@code gf_fish_net}. */
public final class FishNetDao {

    public CaughtFish insert(Connection conn, UUID playerUuid, RolledFish rolled) throws SQLException {
        return insert(
            conn,
            playerUuid,
            rolled.definition().id(),
            rolled.weightKg(),
            rolled.lengthCm(),
            rolled.weightTier(),
            rolled.originZoneId(),
            rolled.baseValue()
        );
    }

    public CaughtFish insert(
        Connection conn,
        UUID playerUuid,
        String fishId,
        double weightKg,
        double lengthCm,
        WeightTier weightTier,
        String originZone,
        double baseValue
    ) throws SQLException {
        final String sql = """
            INSERT INTO gf_fish_net (
                player_uuid, fish_id, weight_kg, length_cm, weight_tier, origin_zone, base_value
            ) VALUES (?, ?, ?, ?, ?, ?, ?)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, playerUuid.toString());
            ps.setString(2, fishId);
            ps.setDouble(3, weightKg);
            ps.setDouble(4, lengthCm);
            ps.setString(5, weightTier.name());
            ps.setString(6, originZone);
            ps.setDouble(7, baseValue);
            ps.executeUpdate();

            long generatedId;
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("INSERT into gf_fish_net did not return generated catch_id");
                }
                generatedId = keys.getLong(1);
            }

            return new CaughtFish(
                generatedId,
                playerUuid,
                fishId,
                weightKg,
                lengthCm,
                weightTier,
                originZone,
                baseValue,
                Instant.now()
            );
        }
    }

    public int delete(Connection conn, UUID playerUuid, Collection<Long> catchIds) throws SQLException {
        if (catchIds == null || catchIds.isEmpty()) return 0;

        StringBuilder placeholders = new StringBuilder();
        for (int i = 0; i < catchIds.size(); i++) {
            if (i > 0) placeholders.append(',');
            placeholders.append('?');
        }
        String sql = "DELETE FROM gf_fish_net WHERE player_uuid = ? AND catch_id IN (" + placeholders + ")";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, playerUuid.toString());
            int idx = 2;
            for (Long id : catchIds) {
                ps.setLong(idx++, id);
            }
            return ps.executeUpdate();
        }
    }
}
