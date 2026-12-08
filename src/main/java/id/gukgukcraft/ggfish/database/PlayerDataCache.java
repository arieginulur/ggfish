package id.gukgukcraft.ggfish.database;

import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.database.dao.PlayerDataDao;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import org.slf4j.Logger;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cache in-memory profil pemain + atomic in-memory lock per {@code catch_id}.
 * Seluruh operasi DB saat runtime berjalan async via {@link DatabaseManager}
 * dengan pengurutan relog cepat ({@code pendingSaves → loadAsync}) &amp; dirty-versioning anti-lost-update.
 */
public final class PlayerDataCache {

    private final DatabaseManager db;
    private final ConfigManager configManager;
    private final PlayerDataDao dao;
    private final Logger logger;

    private final ConcurrentHashMap<UUID, PlayerProfile> profiles = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, CompletableFuture<PlayerProfile>> pendingLoads = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, CompletableFuture<Void>> pendingSaves = new ConcurrentHashMap<>();
    private final Set<UUID> activeSessions = ConcurrentHashMap.newKeySet();
    private final Set<Long> lockedCatchIds = ConcurrentHashMap.newKeySet();

    public PlayerDataCache(DatabaseManager db, ConfigManager configManager, Logger logger) {
        this.db = db;
        this.configManager = configManager;
        this.dao = new PlayerDataDao(logger);
        this.logger = logger;
    }

    public CompletableFuture<PlayerProfile> loadAsync(UUID uuid, String username) {
        activeSessions.add(uuid);

        PlayerProfile existing = profiles.get(uuid);
        if (existing != null) {
            existing.setUsername(username);
            return CompletableFuture.completedFuture(existing);
        }

        return pendingLoads.computeIfAbsent(uuid, id -> {
            CompletableFuture<Void> prevSave = pendingSaves.getOrDefault(id, CompletableFuture.completedFuture(null));
            CompletableFuture<PlayerProfile> loadFuture = prevSave
                .exceptionally(ex -> null)
                .thenCompose(ignored -> db.supplyAsync(conn -> {
                    try {
                        boolean grantStarter = configManager.settings().starterGearEnabled();
                        return dao.loadOrCreate(conn, id, username, configManager.registry(), grantStarter);
                    } catch (SQLException e) {
                        throw new IllegalStateException("Failed to load profile for " + id, e);
                    }
                }));

            loadFuture.whenComplete((loaded, err) -> {
                pendingLoads.remove(id);
                if (err != null) {
                    logger.error("Error loading player profile for {} ({})", username, id, err);
                    return;
                }
                if (activeSessions.contains(id)) {
                    profiles.put(id, loaded);
                } else {
                    // Pemain sudah logout sebelum load selesai -> langsung lepas lock tanpa bocor cache
                    db.runAsync(conn -> dao.saveProfile(conn, loaded, true))
                        .exceptionally(ex -> {
                            logger.error("Failed releasing lock for early-quit player {}", id, ex);
                            return null;
                        });
                }
            });
            return loadFuture;
        });
    }

    public Optional<PlayerProfile> get(UUID uuid) {
        return Optional.ofNullable(profiles.get(uuid));
    }

    public int cachedCount() {
        return profiles.size();
    }

    /** Mengeluarkan cache in-memory tanpa menyimpan (khusus sebelum admin reset/migrate). */
    public void evictWithoutSave(UUID uuid) {
        if (uuid != null) {
            profiles.remove(uuid);
        }
    }

    /** Menunggu save terakhir selesai (jika ada) dan mengeluarkan profil dari cache sebelum operasi SQL admin. */
    public CompletableFuture<Void> awaitPendingAndEvict(UUID uuid) {
        if (uuid == null) return CompletableFuture.completedFuture(null);
        profiles.remove(uuid);
        CompletableFuture<Void> pendingSave = pendingSaves.get(uuid);
        return pendingSave != null ? pendingSave.exceptionally(ex -> null) : CompletableFuture.completedFuture(null);
    }

    public CompletableFuture<Void> saveAndUnloadAsync(UUID uuid) {
        activeSessions.remove(uuid);
        PlayerProfile profile = profiles.remove(uuid);
        if (profile == null) {
            CompletableFuture<PlayerProfile> pending = pendingLoads.get(uuid);
            return pending == null ? CompletableFuture.completedFuture(null) : pending.thenApply(p -> null);
        }
        long snapVersion = profile.version();
        CompletableFuture<Void> saveFut = db.runAsync(conn -> {
            dao.saveProfile(conn, profile, true);
            profile.markSaved(snapVersion);
        }).exceptionally(ex -> {
            logger.error("Failed to save profile on quit for {}", uuid, ex);
            return null;
        });
        pendingSaves.put(uuid, saveFut);
        saveFut.whenComplete((v, err) -> pendingSaves.remove(uuid, saveFut));
        return saveFut;
    }

    /** Simpan satu profil secara async (dipakai saat perubahan penting seperti unlock gear / pengaturan). */
    public CompletableFuture<Void> saveProfileAsync(PlayerProfile profile) {
        UUID uuid = profile.uuid();
        long snapVersion = profile.version();
        CompletableFuture<Void> saveFut = db.runAsync(conn -> {
            dao.saveProfile(conn, profile, false);
            profile.markSaved(snapVersion);
        }).exceptionally(ex -> {
            logger.error("Failed to async-save profile for {}", uuid, ex);
            return null;
        });
        pendingSaves.put(uuid, saveFut);
        saveFut.whenComplete((v, err) -> pendingSaves.remove(uuid, saveFut));
        return saveFut;
    }

    /** Dipanggil scheduler auto-save berkala (5 menit) secara async. */
    public CompletableFuture<Integer> saveAllDirtyAsync() {
        List<PlayerProfile> dirtyList = new ArrayList<>();
        for (PlayerProfile profile : profiles.values()) {
            if (profile.isDirty()) {
                dirtyList.add(profile);
            }
        }
        if (dirtyList.isEmpty()) {
            return CompletableFuture.completedFuture(0);
        }
        return db.supplyAsync(conn -> {
            int saved = 0;
            for (PlayerProfile profile : dirtyList) {
                try {
                    long snapVersion = profile.version();
                    dao.saveProfile(conn, profile, false);
                    profile.markSaved(snapVersion);
                    saved++;
                } catch (SQLException e) {
                    logger.error("Auto-save failed for player {}", profile.uuid(), e);
                }
            }
            return saved;
        });
    }

    /** Dipanggil sinkron HANYA saat {@code onDisable()} sebelum HikariCP ditutup. */
    public void saveAllSync() {
        if (profiles.isEmpty()) return;
        int saved = 0;
        try (Connection conn = db.getConnection()) {
            for (PlayerProfile profile : profiles.values()) {
                try {
                    long snapVersion = profile.version();
                    dao.saveProfile(conn, profile, true);
                    profile.markSaved(snapVersion);
                    saved++;
                } catch (SQLException e) {
                    logger.error("Shutdown save failed for player {}", profile.uuid(), e);
                }
            }
        } catch (SQLException e) {
            logger.error("Unable to acquire DB connection for shutdown flush", e);
        }
        profiles.clear();
        activeSessions.clear();
        logger.info("Flushed {} online player profile(s) to MySQL on shutdown.", saved);
    }

    // ------------------------------------------------------------------ Atomic Catch ID Lock

    public boolean tryLockCatch(long catchId) {
        return lockedCatchIds.add(catchId);
    }

    public void unlockCatch(long catchId) {
        lockedCatchIds.remove(catchId);
    }
}
