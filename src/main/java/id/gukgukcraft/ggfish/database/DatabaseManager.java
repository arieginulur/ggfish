package id.gukgukcraft.ggfish.database;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

public final class DatabaseManager {

    public record Config(
        String host,
        int port,
        String database,
        String username,
        String password,
        boolean useSsl,
        int maximumPoolSize,
        int minimumIdle,
        long connectionTimeoutMs,
        long maxLifetimeMs,
        long keepaliveTimeMs
    ) {}

    private static final List<String> SCHEMA_DDL = List.of(
        """
        CREATE TABLE IF NOT EXISTS gf_players (
            uuid CHAR(36) PRIMARY KEY,
            username VARCHAR(32) NOT NULL,
            fishing_level INT NOT NULL DEFAULT 1,
            fishing_xp BIGINT NOT NULL DEFAULT 0,
            total_caught INT NOT NULL DEFAULT 0,
            total_weight_caught DOUBLE NOT NULL DEFAULT 0.0,
            fish_net_level INT NOT NULL DEFAULT 1,
            bait_bag_level INT NOT NULL DEFAULT 1,
            unlocked_rig_slots TINYINT NOT NULL DEFAULT 1,
            active_rig_slot TINYINT NOT NULL DEFAULT 1,
            active_badge_id VARCHAR(64) NULL,
            catch_mode ENUM('AUTO_KEEP', 'AUTO_RELEASE') NOT NULL DEFAULT 'AUTO_KEEP',
            protect_trophy BOOLEAN NOT NULL DEFAULT TRUE,
            sell_protect_trophy BOOLEAN NOT NULL DEFAULT TRUE,
            control_mode ENUM('AUTO', 'SNEAK', 'LEFT_CLICK') NOT NULL DEFAULT 'AUTO',
            event_alert_mode ENUM('ACTIVE_ONLY', 'ALL', 'OFF') NOT NULL DEFAULT 'ACTIVE_ONLY',
            session_lock_until TIMESTAMP NULL,
            first_join TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
            last_seen TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
            INDEX idx_username (username),
            INDEX idx_level (fishing_level DESC)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
        """,
        """
        CREATE TABLE IF NOT EXISTS gf_player_rods (
            player_uuid CHAR(36) NOT NULL,
            rod_id VARCHAR(64) NOT NULL,
            durability DOUBLE NOT NULL DEFAULT 100.0,
            total_caught INT NOT NULL DEFAULT 0,
            unlocked_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
            PRIMARY KEY (player_uuid, rod_id),
            CONSTRAINT fk_rods_player FOREIGN KEY (player_uuid) REFERENCES gf_players(uuid) ON DELETE CASCADE
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
        """,
        """
        CREATE TABLE IF NOT EXISTS gf_player_reels (
            player_uuid CHAR(36) NOT NULL,
            reel_id VARCHAR(64) NOT NULL,
            durability DOUBLE NOT NULL DEFAULT 100.0,
            unlocked_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
            PRIMARY KEY (player_uuid, reel_id),
            CONSTRAINT fk_reels_player FOREIGN KEY (player_uuid) REFERENCES gf_players(uuid) ON DELETE CASCADE
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
        """,
        """
        CREATE TABLE IF NOT EXISTS gf_player_rigs (
            player_uuid CHAR(36) NOT NULL,
            rig_slot TINYINT NOT NULL DEFAULT 1,
            rod_id VARCHAR(64) NULL,
            reel_id VARCHAR(64) NULL,
            line_id VARCHAR(64) NULL,
            line_durability DOUBLE NOT NULL DEFAULT 100.0,
            hook_or_lure_id VARCHAR(64) NULL,
            hook_or_lure_durability DOUBLE NOT NULL DEFAULT 100.0,
            bait_id VARCHAR(64) NULL,
            bait_amount INT NOT NULL DEFAULT 0,
            PRIMARY KEY (player_uuid, rig_slot),
            CONSTRAINT fk_rigs_player FOREIGN KEY (player_uuid) REFERENCES gf_players(uuid) ON DELETE CASCADE
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
        """,
        """
        CREATE TABLE IF NOT EXISTS gf_fish_net (
            catch_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
            player_uuid CHAR(36) NOT NULL,
            fish_id VARCHAR(64) NOT NULL,
            weight_kg DOUBLE NOT NULL,
            length_cm DOUBLE NOT NULL,
            weight_tier ENUM('YOUNG', 'COMMON', 'TROPHY', 'UNIQUE') NOT NULL,
            origin_zone VARCHAR(64) NOT NULL,
            base_value DOUBLE NOT NULL,
            caught_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
            INDEX idx_fishnet_player (player_uuid),
            INDEX idx_fishnet_player_tier (player_uuid, weight_tier),
            CONSTRAINT fk_fishnet_player FOREIGN KEY (player_uuid) REFERENCES gf_players(uuid) ON DELETE CASCADE
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
        """,
        """
        CREATE TABLE IF NOT EXISTS gf_bait_bag (
            player_uuid CHAR(36) NOT NULL,
            bait_id VARCHAR(64) NOT NULL,
            amount INT NOT NULL DEFAULT 0,
            PRIMARY KEY (player_uuid, bait_id),
            CONSTRAINT fk_baitbag_player FOREIGN KEY (player_uuid) REFERENCES gf_players(uuid) ON DELETE CASCADE
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
        """,
        """
        CREATE TABLE IF NOT EXISTS gf_player_tackle_stock (
            player_uuid CHAR(36) NOT NULL,
            item_type ENUM('LINE', 'HOOK_LURE') NOT NULL,
            item_id VARCHAR(64) NOT NULL,
            amount INT NOT NULL DEFAULT 0,
            PRIMARY KEY (player_uuid, item_type, item_id),
            CONSTRAINT fk_tackle_stock_player FOREIGN KEY (player_uuid) REFERENCES gf_players(uuid) ON DELETE CASCADE
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
        """,
        """
        CREATE TABLE IF NOT EXISTS gf_bestiary (
            player_uuid CHAR(36) NOT NULL,
            fish_id VARCHAR(64) NOT NULL,
            caught_count INT NOT NULL DEFAULT 1,
            max_weight_kg DOUBLE NOT NULL,
            max_length_cm DOUBLE NOT NULL,
            highest_tier ENUM('YOUNG', 'COMMON', 'TROPHY', 'UNIQUE') NOT NULL,
            first_caught_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
            PRIMARY KEY (player_uuid, fish_id),
            CONSTRAINT fk_bestiary_player FOREIGN KEY (player_uuid) REFERENCES gf_players(uuid) ON DELETE CASCADE
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
        """,
        """
        CREATE TABLE IF NOT EXISTS gf_global_records (
            fish_id VARCHAR(64) PRIMARY KEY,
            holder_uuid CHAR(36) NOT NULL,
            holder_name VARCHAR(32) NOT NULL,
            weight_kg DOUBLE NOT NULL,
            length_cm DOUBLE NOT NULL,
            weight_tier ENUM('YOUNG', 'COMMON', 'TROPHY', 'UNIQUE') NOT NULL,
            origin_zone VARCHAR(64) NOT NULL,
            achieved_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
        """,
        """
        CREATE TABLE IF NOT EXISTS gf_player_missions (
            player_uuid CHAR(36) NOT NULL,
            mission_id VARCHAR(64) NOT NULL,
            progress INT NOT NULL DEFAULT 0,
            completed BOOLEAN NOT NULL DEFAULT FALSE,
            claimed BOOLEAN NOT NULL DEFAULT FALSE,
            updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
            PRIMARY KEY (player_uuid, mission_id),
            CONSTRAINT fk_missions_player FOREIGN KEY (player_uuid) REFERENCES gf_players(uuid) ON DELETE CASCADE
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
        """,
        """
        CREATE TABLE IF NOT EXISTS gf_player_badges (
            player_uuid CHAR(36) NOT NULL,
            badge_id VARCHAR(64) NOT NULL,
            unlocked_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
            PRIMARY KEY (player_uuid, badge_id),
            CONSTRAINT fk_badges_player FOREIGN KEY (player_uuid) REFERENCES gf_players(uuid) ON DELETE CASCADE
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
        """,
        """
        CREATE TABLE IF NOT EXISTS gf_server_clock (
            id TINYINT PRIMARY KEY DEFAULT 1,
            fishing_day BIGINT NOT NULL DEFAULT 1,
            day_tick INT NOT NULL DEFAULT 0,
            weather_seed BIGINT NOT NULL DEFAULT 20261203,
            updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
        """,
        """
        CREATE TABLE IF NOT EXISTS gf_harbour_demand_quota (
            player_uuid CHAR(36) NOT NULL,
            harbour_id VARCHAR(32) NOT NULL,
            demand_date DATE NOT NULL,
            sold_count INT NOT NULL DEFAULT 0,
            updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
            PRIMARY KEY (player_uuid, harbour_id, demand_date),
            INDEX idx_demand_date (demand_date),
            CONSTRAINT fk_demand_quota_player FOREIGN KEY (player_uuid) REFERENCES gf_players(uuid) ON DELETE CASCADE
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
        """,
        """
        INSERT IGNORE INTO gf_server_clock (id, fishing_day, day_tick, weather_seed)
        VALUES (1, 1, 0, 20261203);
        """
    );

    private final Logger logger;
    private final ExecutorService dbExecutor;
    private HikariDataSource dataSource;

    public DatabaseManager(Logger logger) {
        this.logger = logger;
        this.dbExecutor = Executors.newFixedThreadPool(
            Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors())),
            runnable -> {
                Thread thread = new Thread(runnable, "GGFish-DB-Worker");
                thread.setDaemon(true);
                return thread;
            }
        );
    }

    public void initialize(Config config) throws SQLException {
        HikariConfig hikari = new HikariConfig();
        String jdbcUrl = String.format(
            "jdbc:mysql://%s:%d/%s?useSSL=%s&allowPublicKeyRetrieval=true&characterEncoding=utf8&useUnicode=true&serverTimezone=Asia/Jakarta",
            config.host(), config.port(), config.database(), config.useSsl()
        );

        hikari.setPoolName("GGFish-HikariPool");
        hikari.setDriverClassName("com.mysql.cj.jdbc.Driver");
        hikari.setJdbcUrl(jdbcUrl);
        hikari.setUsername(config.username());
        hikari.setPassword(config.password());
        hikari.setMaximumPoolSize(config.maximumPoolSize());
        hikari.setMinimumIdle(config.minimumIdle());
        hikari.setConnectionTimeout(config.connectionTimeoutMs());
        hikari.setMaxLifetime(config.maxLifetimeMs());
        hikari.setKeepaliveTime(config.keepaliveTimeMs());

        // MySQL prepared statement optimizations
        hikari.addDataSourceProperty("cachePrepStmts", "true");
        hikari.addDataSourceProperty("prepStmtCacheSize", "250");
        hikari.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        hikari.addDataSourceProperty("useServerPrepStmts", "true");

        this.dataSource = new HikariDataSource(hikari);
        runMigrations();
        logger.info("Connected to MySQL ({}:{}/{}) and verified {} schema statements.",
            config.host(), config.port(), config.database(), SCHEMA_DDL.size());
    }

    private void runMigrations() throws SQLException {
        try (Connection connection = getConnection(); Statement statement = connection.createStatement()) {
            for (String ddl : SCHEMA_DDL) {
                statement.execute(ddl);
            }
            ensureIndexExists(connection, "gf_players", "idx_total_caught",
                "CREATE INDEX idx_total_caught ON gf_players (total_caught DESC)");
            ensureIndexExists(connection, "gf_players", "idx_total_weight",
                "CREATE INDEX idx_total_weight ON gf_players (total_weight_caught DESC)");
            ensureIndexExists(connection, "gf_bestiary", "idx_bestiary_weight",
                "CREATE INDEX idx_bestiary_weight ON gf_bestiary (player_uuid, max_weight_kg DESC)");
        }
    }

    private void ensureIndexExists(Connection conn, String table, String indexName, String createSql) throws SQLException {
        final String checkSql = """
            SELECT 1 FROM information_schema.statistics
            WHERE table_schema = DATABASE() AND table_name = ? AND index_name = ?
            LIMIT 1
            """;
        try (PreparedStatement ps = conn.prepareStatement(checkSql)) {
            ps.setString(1, table);
            ps.setString(2, indexName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return;
            }
        }
        try (Statement st = conn.createStatement()) {
            st.execute(createSql);
        }
    }

    public Connection getConnection() throws SQLException {
        if (dataSource == null || dataSource.isClosed()) {
            throw new SQLException("GGFish DataSource is not initialized or already closed.");
        }
        return dataSource.getConnection();
    }

    public <T> CompletableFuture<T> supplyAsync(Function<Connection, T> task) {
        return CompletableFuture.supplyAsync(() -> {
            try (Connection connection = getConnection()) {
                return task.apply(connection);
            } catch (SQLException e) {
                throw new IllegalStateException("Database async query failed", e);
            }
        }, dbExecutor);
    }

    public CompletableFuture<Void> runAsync(ThrowingConnectionConsumer task) {
        return CompletableFuture.runAsync(() -> {
            try (Connection connection = getConnection()) {
                task.accept(connection);
            } catch (SQLException e) {
                throw new IllegalStateException("Database async update failed", e);
            }
        }, dbExecutor);
    }

    public void shutdown() {
        dbExecutor.shutdown();
        try {
            if (!dbExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                dbExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            dbExecutor.shutdownNow();
        }

        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
            logger.info("HikariCP connection pool closed cleanly.");
        }
    }

    @FunctionalInterface
    public interface ThrowingConnectionConsumer {
        void accept(Connection connection) throws SQLException;
    }
}
