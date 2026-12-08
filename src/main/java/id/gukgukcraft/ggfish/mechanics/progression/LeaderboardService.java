package id.gukgukcraft.ggfish.mechanics.progression;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.database.DatabaseManager;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Mesin Peringkat (Leaderboard) Fishing 100% asynchronous &amp; in-memory cached.
 * <p>
 * Di-refresh otomatis setiap 60 detik di worker thread DB (0 query di Main Thread),
 * siap digunakan oleh chat {@code /fish top} maupun Hologram via PlaceholderAPI ({@code %ggfish_top_*%}).
 */
public final class LeaderboardService {

    public enum Category {
        LEVEL("level", "Top Fishing Level"),
        CAUGHT("caught", "Top Total Tangkapan"),
        WEIGHT("weight", "Top Total Berat"),
        BESTIARY("bestiary", "Top Kolektor Bestiary"),
        HEAVIEST("heaviest", "Top Ikan Terberat");

        private final String key;
        private final String title;

        Category(String key, String title) {
            this.key = key;
            this.title = title;
        }

        public String key() { return key; }
        public String title() { return title; }

        public static Optional<Category> parse(String raw) {
            if (raw == null || raw.isBlank()) return Optional.empty();
            String s = raw.trim().toLowerCase(Locale.ROOT);
            for (Category c : values()) {
                if (c.key.equals(s)) return Optional.of(c);
            }
            return Optional.empty();
        }
    }

    public record Entry(
        int rank,
        UUID uuid,
        String username,
        double numericValue,
        String formattedValue
    ) {}

    private record Snapshot(
        Map<Category, List<Entry>> entries,
        Map<Category, Map<UUID, Integer>> ranks
    ) {
        static Snapshot empty() {
            Map<Category, List<Entry>> e = new EnumMap<>(Category.class);
            Map<Category, Map<UUID, Integer>> r = new EnumMap<>(Category.class);
            for (Category c : Category.values()) {
                e.put(c, List.of());
                r.put(c, Map.of());
            }
            return new Snapshot(e, r);
        }
    }

    private static final int FETCH_LIMIT = 50;
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final GGFish plugin;
    private final DatabaseManager db;
    private final AtomicReference<Snapshot> snapshotRef = new AtomicReference<>(Snapshot.empty());

    public LeaderboardService(GGFish plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public CompletableFuture<Void> refreshAsync() {
        return db.runAsync(conn -> {
            Map<Category, List<Entry>> nextEntries = new EnumMap<>(Category.class);
            Map<Category, Map<UUID, Integer>> nextRanks = new EnumMap<>(Category.class);

            putCategory(nextEntries, nextRanks, Category.LEVEL, queryTopLevel(conn));
            putCategory(nextEntries, nextRanks, Category.CAUGHT, queryTopCaught(conn));
            putCategory(nextEntries, nextRanks, Category.WEIGHT, queryTopWeight(conn));
            putCategory(nextEntries, nextRanks, Category.BESTIARY, queryTopBestiary(conn));
            putCategory(nextEntries, nextRanks, Category.HEAVIEST, queryTopHeaviest(conn));

            snapshotRef.set(new Snapshot(nextEntries, nextRanks));
        }).exceptionally(ex -> {
            plugin.getSLF4JLogger().warn("Failed refreshing fishing leaderboards: {}", ex.getMessage());
            return null;
        });
    }

    public List<Entry> top(Category category, int limit) {
        List<Entry> list = snapshotRef.get().entries().getOrDefault(category, List.of());
        if (limit >= list.size()) return list;
        return list.subList(0, Math.max(0, limit));
    }

    public Optional<Entry> atRank(Category category, int oneBasedRank) {
        if (oneBasedRank < 1) return Optional.empty();
        List<Entry> list = snapshotRef.get().entries().getOrDefault(category, List.of());
        if (oneBasedRank > list.size()) return Optional.empty();
        return Optional.of(list.get(oneBasedRank - 1));
    }

    public int rankOf(Category category, UUID playerUuid) {
        if (playerUuid == null) return -1;
        return snapshotRef.get().ranks().getOrDefault(category, Map.of()).getOrDefault(playerUuid, -1);
    }

    // ------------------------------------------------------------------ SQL queries (DB worker thread only)

    private static void putCategory(
        Map<Category, List<Entry>> entriesMap,
        Map<Category, Map<UUID, Integer>> ranksMap,
        Category cat,
        List<Entry> rows
    ) {
        entriesMap.put(cat, Collections.unmodifiableList(rows));
        Map<UUID, Integer> idx = new HashMap<>(rows.size() * 2);
        for (Entry e : rows) {
            idx.put(e.uuid(), e.rank());
        }
        ranksMap.put(cat, Collections.unmodifiableMap(idx));
    }

    private List<Entry> queryTopLevel(Connection conn) throws SQLException {
        final String sql = """
            SELECT uuid, username, fishing_level, fishing_xp
            FROM gf_players
            ORDER BY fishing_level DESC, fishing_xp DESC
            LIMIT ?
            """;
        List<Entry> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, FETCH_LIMIT);
            try (ResultSet rs = ps.executeQuery()) {
                int rank = 1;
                while (rs.next()) {
                    int lvl = rs.getInt("fishing_level");
                    out.add(new Entry(rank++, UUID.fromString(rs.getString("uuid")),
                        rs.getString("username"), lvl, "Lv " + lvl));
                }
            }
        }
        return out;
    }

    private List<Entry> queryTopCaught(Connection conn) throws SQLException {
        final String sql = """
            SELECT uuid, username, total_caught
            FROM gf_players
            WHERE total_caught > 0
            ORDER BY total_caught DESC
            LIMIT ?
            """;
        List<Entry> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, FETCH_LIMIT);
            try (ResultSet rs = ps.executeQuery()) {
                int rank = 1;
                while (rs.next()) {
                    int count = rs.getInt("total_caught");
                    out.add(new Entry(rank++, UUID.fromString(rs.getString("uuid")),
                        rs.getString("username"), count, String.format(Locale.US, "%,d ekor", count)));
                }
            }
        }
        return out;
    }

    private List<Entry> queryTopWeight(Connection conn) throws SQLException {
        final String sql = """
            SELECT uuid, username, total_weight_caught
            FROM gf_players
            WHERE total_weight_caught > 0
            ORDER BY total_weight_caught DESC
            LIMIT ?
            """;
        List<Entry> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, FETCH_LIMIT);
            try (ResultSet rs = ps.executeQuery()) {
                int rank = 1;
                while (rs.next()) {
                    double kg = rs.getDouble("total_weight_caught");
                    out.add(new Entry(rank++, UUID.fromString(rs.getString("uuid")),
                        rs.getString("username"), kg, String.format(Locale.US, "%.1f kg", kg)));
                }
            }
        }
        return out;
    }

    private List<Entry> queryTopBestiary(Connection conn) throws SQLException {
        final String sql = """
            SELECT p.uuid, p.username, COUNT(b.fish_id) AS unlocked_count
            FROM gf_players p
            INNER JOIN gf_bestiary b ON b.player_uuid = p.uuid
            GROUP BY p.uuid, p.username
            ORDER BY unlocked_count DESC, p.fishing_level DESC
            LIMIT ?
            """;
        List<Entry> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, FETCH_LIMIT);
            try (ResultSet rs = ps.executeQuery()) {
                int rank = 1;
                while (rs.next()) {
                    int unlocked = rs.getInt("unlocked_count");
                    out.add(new Entry(rank++, UUID.fromString(rs.getString("uuid")),
                        rs.getString("username"), unlocked, unlocked + " spesies"));
                }
            }
        }
        return out;
    }

    private List<Entry> queryTopHeaviest(Connection conn) throws SQLException {
        final String sql = """
            SELECT p.uuid, p.username, b.fish_id, b.max_weight_kg
            FROM gf_bestiary b
            INNER JOIN gf_players p ON p.uuid = b.player_uuid
            INNER JOIN (
                SELECT player_uuid, MAX(max_weight_kg) AS top_kg
                FROM gf_bestiary
                GROUP BY player_uuid
            ) best ON best.player_uuid = b.player_uuid AND b.max_weight_kg = best.top_kg
            GROUP BY p.uuid, p.username, b.fish_id, b.max_weight_kg
            ORDER BY b.max_weight_kg DESC
            LIMIT ?
            """;
        List<Entry> out = new ArrayList<>();
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, FETCH_LIMIT * 2);
            try (ResultSet rs = ps.executeQuery()) {
                int rank = 1;
                while (rs.next() && out.size() < FETCH_LIMIT) {
                    UUID uuid = UUID.fromString(rs.getString("uuid"));
                    if (!seen.add(uuid)) continue;
                    double kg = rs.getDouble("max_weight_kg");
                    String fishId = rs.getString("fish_id");
                    String fishName = plugin.getConfigManager().registry().fishById(fishId)
                        .map(FishDefinition::displayName)
                        .map(d -> PLAIN.serialize(MM.deserialize(d)))
                        .orElse(fishId);
                    out.add(new Entry(rank++, uuid,
                        rs.getString("username"), kg, String.format(Locale.US, "%.2f kg (%s)", kg, fishName)));
                }
            }
        }
        return out;
    }
}
