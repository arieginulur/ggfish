package id.gukgukcraft.ggfish.engine.forecast;

import id.gukgukcraft.ggfish.database.DatabaseManager;
import org.slf4j.Logger;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Jam memancing internal server yang persisten di tabel {@code gf_server_clock}.
 * 1 Hari Mancing = 24.000 ticks (20 menit real-time), 100% kebal terhadap Night Skip dan {@code /time set}.
 */
public final class ServerFishingClock {

    public static final int TICKS_PER_DAY = 24000;
    public static final int SLOTS_PER_DAY = 12; // 12 slot 2-jam (00:00 .. 22:00)
    public static final int TICKS_PER_SLOT = TICKS_PER_DAY / SLOTS_PER_DAY; // 2000 ticks

    private final DatabaseManager db;
    private final Logger logger;

    private volatile long fishingDay = 1L;
    private volatile int dayTick = 0;
    private volatile long weatherSeed = 20261203L;

    public ServerFishingClock(DatabaseManager db, Logger logger) {
        this.db = db;
        this.logger = logger;
    }

    public void loadSync() {
        final String sql = "SELECT fishing_day, day_tick, weather_seed FROM gf_server_clock WHERE id = 1";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                this.fishingDay = Math.max(1L, rs.getLong("fishing_day"));
                this.dayTick = Math.floorMod(rs.getInt("day_tick"), TICKS_PER_DAY);
                this.weatherSeed = rs.getLong("weather_seed");
            }
        } catch (SQLException e) {
            logger.warn("Failed to load gf_server_clock; using defaults: {}", e.getMessage());
        }
    }

    /** Dipanggil setiap 20 ticks (1 detik real-time) oleh scheduler utama. */
    public void advanceTicks(int deltaTicks) {
        int next = this.dayTick + deltaTicks;
        if (next >= TICKS_PER_DAY) {
            this.fishingDay += next / TICKS_PER_DAY;
            this.dayTick = next % TICKS_PER_DAY;
        } else {
            this.dayTick = next;
        }
    }

    public void saveAsync() {
        final long d = this.fishingDay;
        final int t = this.dayTick;
        final long s = this.weatherSeed;
        db.runAsync(conn -> persist(conn, d, t, s))
            .exceptionally(ex -> {
                logger.error("Failed async-saving gf_server_clock", ex);
                return null;
            });
    }

    public void saveSync() {
        try (Connection conn = db.getConnection()) {
            persist(conn, this.fishingDay, this.dayTick, this.weatherSeed);
        } catch (SQLException e) {
            logger.error("Failed sync-saving gf_server_clock on shutdown", e);
        }
    }

    private void persist(Connection conn, long day, int tick, long seed) throws SQLException {
        final String sql = """
            INSERT INTO gf_server_clock (id, fishing_day, day_tick, weather_seed)
            VALUES (1, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                fishing_day = VALUES(fishing_day),
                day_tick = VALUES(day_tick),
                weather_seed = VALUES(weather_seed)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, day);
            ps.setInt(2, tick);
            ps.setLong(3, seed);
            ps.executeUpdate();
        }
    }

    public long fishingDay() { return fishingDay; }
    public int dayTick() { return dayTick; }
    public long weatherSeed() { return weatherSeed; }

    /** Index slot 2-jam saat ini: 0 (00:00) hingga 11 (22:00). */
    public int currentSlot() {
        return Math.min(SLOTS_PER_DAY - 1, dayTick / TICKS_PER_SLOT);
    }

    /** Menit dalam hari mancing (0–1439) untuk dicocokkan dengan peak-hours ikan. */
    public int currentMinuteOfDay() {
        return (int) (((long) dayTick * 1440L) / TICKS_PER_DAY);
    }

    public String formattedClockTime() {
        int totalMinutes = currentMinuteOfDay();
        return String.format("%02d:%02d", totalMinutes / 60, totalMinutes % 60);
    }
}
