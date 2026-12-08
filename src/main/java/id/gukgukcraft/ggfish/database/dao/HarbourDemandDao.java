package id.gukgukcraft.ggfish.database.dao;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** DAO sinkron (dipanggil dari DB async thread) untuk tabel {@code gf_harbour_demand_quota}. */
public final class HarbourDemandDao {

    public Map<String, Integer> loadForDate(Connection conn, LocalDate date) throws SQLException {
        Map<String, Integer> out = new HashMap<>();
        final String sql = "SELECT player_uuid, harbour_id, sold_count FROM gf_harbour_demand_quota WHERE demand_date = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(date));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String key = quotaKey(rs.getString("player_uuid"), rs.getString("harbour_id"), date);
                    out.put(key, rs.getInt("sold_count"));
                }
            }
        }
        return out;
    }

    public void upsertQuota(Connection conn, UUID playerUuid, String harbourId, LocalDate date, int soldCount) throws SQLException {
        final String sql = """
            INSERT INTO gf_harbour_demand_quota (player_uuid, harbour_id, demand_date, sold_count)
            VALUES (?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE sold_count = VALUES(sold_count)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, playerUuid.toString());
            ps.setString(2, harbourId);
            ps.setDate(3, Date.valueOf(date));
            ps.setInt(4, soldCount);
            ps.executeUpdate();
        }
    }

    public int deleteBeforeDate(Connection conn, LocalDate date) throws SQLException {
        final String sql = "DELETE FROM gf_harbour_demand_quota WHERE demand_date < ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(date));
            return ps.executeUpdate();
        }
    }

    public static String quotaKey(String uuid, String harbourId, LocalDate date) {
        return uuid + "|" + harbourId + "|" + date;
    }
}
