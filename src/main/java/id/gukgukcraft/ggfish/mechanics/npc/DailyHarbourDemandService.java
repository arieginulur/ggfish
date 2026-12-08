package id.gukgukcraft.ggfish.mechanics.npc;

import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.config.ContentRegistry;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.config.model.HarbourDefinition;
import id.gukgukcraft.ggfish.database.DatabaseManager;
import id.gukgukcraft.ggfish.database.dao.HarbourDemandDao;
import org.slf4j.Logger;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mengelola Daily Harbour Demand deterministik (reset setiap 00:00 WIB / Asia/Jakarta)
 * serta kuota bonus penjualan harian per pemain per pelabuhan ({@code gf_harbour_demand_quota}).
 */
public final class DailyHarbourDemandService {

    private final ConfigManager configManager;
    private final DatabaseManager db;
    private final Logger logger;
    private final HarbourDemandDao dao = new HarbourDemandDao();

    private final ConcurrentHashMap<String, Integer> quotaCache = new ConcurrentHashMap<>();
    private volatile LocalDate activeDate;

    public DailyHarbourDemandService(ConfigManager configManager, DatabaseManager db, Logger logger) {
        this.configManager = configManager;
        this.db = db;
        this.logger = logger;
        this.activeDate = today();
    }

    public void initializeAsync() {
        LocalDate date = today();
        this.activeDate = date;
        db.runAsync(conn -> {
            dao.deleteBeforeDate(conn, date);
            Map<String, Integer> loaded = dao.loadForDate(conn, date);
            quotaCache.clear();
            quotaCache.putAll(loaded);
        }).exceptionally(ex -> {
            logger.error("Failed initializing Daily Harbour Demand quota cache", ex);
            return null;
        });
    }

    /** Memeriksa pergantian hari 00:00 WIB; jika berganti hari, bersihkan cache &amp; DB lama secara async. */
    public void checkDayRollover() {
        LocalDate now = today();
        if (!now.equals(this.activeDate)) {
            this.activeDate = now;
            quotaCache.clear();
            db.runAsync(conn -> dao.deleteBeforeDate(conn, now))
                .exceptionally(ex -> {
                    logger.error("Failed cleaning old harbour demand rows on day rollover", ex);
                    return null;
                });
        }
    }

    public LocalDate today() {
        ZoneId tz = configManager.settings().harbourDemand().timezone();
        return LocalDate.now(tz);
    }

    /** Daftar fish ID deterministik yang mendapat bonus +15% hari ini di pelabuhan tertentu. */
    public Set<String> getDemandSpecies(String harbourId) {
        if (harbourId == null || harbourId.isBlank()) return Set.of();
        String normId = harbourId.toUpperCase(Locale.ROOT);
        ContentRegistry reg = configManager.registry();
        HarbourDefinition harbour = reg.harbour(normId).orElse(null);

        List<String> pool = new ArrayList<>();
        if (harbour != null && !harbour.demandPoolZones().isEmpty()) {
            for (FishDefinition fish : reg.fish().values()) {
                if (fish.eventOnly()) continue;
                for (String z : fish.conditions().zones()) {
                    if (harbour.demandPoolZones().contains(z)) {
                        pool.add(fish.id());
                        break;
                    }
                }
            }
        }
        if (pool.isEmpty()) {
            for (FishDefinition fish : reg.fish().values()) {
                if (!fish.eventOnly()) pool.add(fish.id());
            }
        }
        if (pool.isEmpty()) return Set.of();

        Collections.sort(pool);
        long seed = Objects.hash(today().toString(), normId) * 31L + 73856093L;
        Collections.shuffle(pool, new Random(seed));

        int count = harbour != null ? harbour.demandSpeciesCount() : 2;
        Set<String> chosen = new LinkedHashSet<>();
        for (int i = 0; i < Math.min(count, pool.size()); i++) {
            chosen.add(pool.get(i));
        }
        return Collections.unmodifiableSet(chosen);
    }

    public int getSoldToday(UUID playerUuid, String harbourId) {
        if (harbourId == null || harbourId.isBlank()) return 0;
        checkDayRollover();
        String key = HarbourDemandDao.quotaKey(playerUuid.toString(), harbourId.toUpperCase(Locale.ROOT), activeDate);
        return quotaCache.getOrDefault(key, 0);
    }

    public int getRemainingQuota(UUID playerUuid, String harbourId) {
        int max = configManager.settings().harbourDemand().dailyQuotaPerHarbour();
        return Math.max(0, max - getSoldToday(playerUuid, harbourId));
    }

    public void recordDemandSales(UUID playerUuid, String harbourId, int count) {
        if (harbourId == null || harbourId.isBlank() || count <= 0) return;
        checkDayRollover();
        String normId = harbourId.toUpperCase(Locale.ROOT);
        LocalDate date = activeDate;
        String key = HarbourDemandDao.quotaKey(playerUuid.toString(), normId, date);
        int updated = quotaCache.merge(key, count, Integer::sum);

        db.runAsync(conn -> {
            try {
                dao.upsertQuota(conn, playerUuid, normId, date, updated);
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        }).exceptionally(ex -> {
            logger.error("Failed persisting harbour demand quota for {} at {}", playerUuid, normId, ex);
            return null;
        });
    }

    public double bonusMultiplier() {
        return configManager.settings().harbourDemand().bonusMultiplier();
    }

    public int dailyQuotaLimit() {
        return configManager.settings().harbourDemand().dailyQuotaPerHarbour();
    }
}
