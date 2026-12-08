package id.gukgukcraft.ggfish.api;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;
import id.gukgukcraft.ggfish.database.model.CaughtFish;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.ProgressionModels.GlobalRecord;
import id.gukgukcraft.ggfish.engine.event.EventManager;
import id.gukgukcraft.ggfish.engine.forecast.ForecastService;
import id.gukgukcraft.ggfish.mechanics.storage.PhysicalFishService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Facade publik GGFish Developer API untuk plugin eksternal (Job Fisherman, Quest NPC, BetonQuest, dsb.).
 */
public final class GGFishAPI {

    private static volatile GGFish instance;

    private GGFishAPI() {}

    public static void bind(GGFish plugin) {
        instance = plugin;
    }

    public static void unbind() {
        instance = null;
    }

    public static boolean isAvailable() {
        return instance != null && instance.isEnabled();
    }

    /** True jika pemain sedang memiliki sesi memancing aktif (Casting/Waiting/Nibble/Strike/Fighting). */
    public static boolean isFishing(UUID playerUuid) {
        GGFish plugin = instance;
        return plugin != null && playerUuid != null && plugin.getMinigameManager() != null
            && plugin.getMinigameManager().hasActiveSession(playerUuid);
    }

    /** True jika pemain sedang berada di tengah duel minigame aktif (berguna untuk pause ActionBar HUD plugin lain). */
    public static boolean isInMinigameFight(UUID playerUuid) {
        GGFish plugin = instance;
        return plugin != null && playerUuid != null && plugin.getMinigameManager() != null
            && plugin.getMinigameManager().isInFight(playerUuid);
    }

    public static Optional<PlayerProfile> getPlayerProfile(UUID playerUuid) {
        GGFish plugin = instance;
        if (plugin == null || playerUuid == null) return Optional.empty();
        return plugin.getPlayerDataCache().get(playerUuid);
    }

    public static Optional<ZoneDefinition> getActiveZone(Location location) {
        GGFish plugin = instance;
        if (plugin == null || location == null) return Optional.empty();
        return plugin.getZoneEngine().resolveZone(location);
    }

    public static ForecastService.SlotForecast[] getForecast(String zoneId, int dayOffset) {
        GGFish plugin = instance;
        if (plugin == null) return new ForecastService.SlotForecast[0];
        ZoneDefinition zone = zoneId == null ? null : plugin.getConfigManager().registry().zone(zoneId).orElse(null);
        return plugin.getForecastService().dayForecast(zone, dayOffset);
    }

    public static Optional<GlobalRecord> getGlobalRecord(String fishId) {
        GGFish plugin = instance;
        if (plugin == null || fishId == null) return Optional.empty();
        return plugin.getProgressionService().getGlobalRecord(fishId);
    }

    public static List<EventManager.ActiveEvent> getActiveEvents() {
        GGFish plugin = instance;
        if (plugin == null || plugin.getEventManager() == null) return List.of();
        return plugin.getEventManager().activeEvents();
    }

    /**
     * Membaca metadata Ikan Fisik ({@code PHYSICAL_FISH}) dari suatu {@link ItemStack}.
     */
    public static Optional<PhysicalFishService.PhysicalFishData> readPhysicalFish(ItemStack item) {
        GGFish plugin = instance;
        if (plugin == null || plugin.getPhysicalFishService() == null) return Optional.empty();
        return plugin.getPhysicalFishService().read(item);
    }

    /**
     * Menghitung jumlah ikan yang cocok dengan {@link FishFilter} baik di Fish Net maupun Ikan Fisik di Inventory.
     */
    public static int countMatchingFish(UUID playerUuid, FishFilter filter) {
        int total = countMatchingFishInNet(playerUuid, filter);
        GGFish plugin = instance;
        if (plugin == null || playerUuid == null || filter == null) return total;
        Player online = Bukkit.getPlayer(playerUuid);
        if (online != null && plugin.getPhysicalFishService() != null) {
            for (var sp : plugin.getPhysicalFishService().scanInventory(online.getInventory())) {
                if (filter.matches(sp.data().toTransientCaughtFish(playerUuid))) {
                    total++;
                }
            }
        }
        return total;
    }

    /**
     * Menghitung jumlah ikan di Virtual Fish Net pemain yang cocok dengan {@link FishFilter}.
     */
    public static int countMatchingFishInNet(UUID playerUuid, FishFilter filter) {
        Optional<PlayerProfile> opt = getPlayerProfile(playerUuid);
        if (opt.isEmpty() || filter == null) return 0;
        int count = 0;
        for (CaughtFish fish : opt.get().fishNet()) {
            if (filter.matches(fish)) count++;
        }
        return count;
    }

    /**
     * Virtual Quest Delivery (anti-dupe): mengambil &amp; menghapus sampai {@code amount} ekor ikan
     * yang cocok dengan {@link FishFilter} secara atomic (termasuk auto-clear Hold Fish jika sedang dipegang).
     */
    public static CompletableFuture<List<FishCatchRecord>> consumeFishFromNet(
        UUID playerUuid,
        FishFilter filter,
        int amount
    ) {
        GGFish plugin = instance;
        if (plugin == null || playerUuid == null || filter == null || amount <= 0) {
            return CompletableFuture.completedFuture(List.of());
        }
        Optional<PlayerProfile> opt = plugin.getPlayerDataCache().get(playerUuid);
        if (opt.isEmpty()) {
            return CompletableFuture.completedFuture(List.of());
        }

        PlayerProfile profile = opt.get();
        List<Long> targetIds = new ArrayList<>(amount);
        for (CaughtFish fish : profile.fishNet()) {
            if (filter.matches(fish)) {
                targetIds.add(fish.catchId());
                if (targetIds.size() >= amount) break;
            }
        }
        if (targetIds.size() < amount) {
            return CompletableFuture.completedFuture(List.of());
        }

        Player online = Bukkit.getPlayer(playerUuid);
        return plugin.getFishNetService().consumeFishAtomic(online, profile, targetIds)
            .thenApply(consumed -> consumed.stream().map(FishCatchRecord::fromCaughtFish).toList());
    }

    /**
     * Unified Quest/Job Delivery (anti-dupe, mendukung mode {@code PHYSICAL} maupun {@code VIRTUAL}):
     * mengambil &amp; menghapus tepat {@code amount} ekor ikan yang cocok dengan {@link FishFilter}
     * dari Fish Net terlebih dahulu, lalu melengkapinya dari Ikan Fisik di Inventory jika perlu.
     * Wajib dipanggil dari Main Thread bila melibatkan Inventory pemain.
     */
    public static CompletableFuture<List<FishCatchRecord>> consumeMatchingFish(
        UUID playerUuid,
        FishFilter filter,
        int amount
    ) {
        GGFish plugin = instance;
        if (plugin == null || playerUuid == null || filter == null || amount <= 0) {
            return CompletableFuture.completedFuture(List.of());
        }
        Optional<PlayerProfile> opt = plugin.getPlayerDataCache().get(playerUuid);
        if (opt.isEmpty()) {
            return CompletableFuture.completedFuture(List.of());
        }
        PlayerProfile profile = opt.get();
        List<Long> netIds = new ArrayList<>();
        for (CaughtFish fish : profile.fishNet()) {
            if (filter.matches(fish)) {
                netIds.add(fish.catchId());
                if (netIds.size() >= amount) break;
            }
        }

        int needFromInv = amount - netIds.size();
        Player online = Bukkit.getPlayer(playerUuid);
        List<PhysicalFishService.SlottedPhysicalFish> invMatches = new ArrayList<>();
        if (needFromInv > 0 && online != null && plugin.getPhysicalFishService() != null) {
            for (var sp : plugin.getPhysicalFishService().scanInventory(online.getInventory())) {
                if (filter.matches(sp.data().toTransientCaughtFish(playerUuid))) {
                    invMatches.add(sp);
                    if (invMatches.size() >= needFromInv) break;
                }
            }
        }
        if ((netIds.size() + invMatches.size()) < amount) {
            return CompletableFuture.completedFuture(List.of());
        }

        if (netIds.isEmpty()) {
            List<FishCatchRecord> invConsumed = new ArrayList<>(invMatches.size());
            List<ItemStack> removedBackups = new ArrayList<>(invMatches.size());
            if (online != null) {
                for (var sp : invMatches) {
                    ItemStack backup = sp.stack().clone();
                    if (plugin.getPhysicalFishService().removeExact(online.getInventory(), sp.inventorySlot(), sp.data().uniqueUid())) {
                        removedBackups.add(backup);
                        invConsumed.add(FishCatchRecord.fromCaughtFish(sp.data().toTransientCaughtFish(playerUuid)));
                    }
                }
                if (invConsumed.size() < amount) {
                    for (ItemStack backup : removedBackups) {
                        if (!plugin.getPhysicalFishService().giveToEmptySlot(online, backup)) {
                            online.getWorld().dropItemNaturally(online.getLocation(), backup);
                        }
                    }
                    return CompletableFuture.completedFuture(List.of());
                }
            }
            return CompletableFuture.completedFuture(invConsumed);
        }

        // Konsumsi Fish Net dulu secara atomic; hanya cabut Ikan Fisik jika seluruh target Fish Net berhasil dikunci
        return plugin.getFishNetService().consumeFishAtomic(online, profile, netIds)
            .thenCompose(consumed -> {
                if (consumed.size() < netIds.size()) {
                    for (CaughtFish c : consumed) {
                        plugin.getFishNetService().restoreFishAsync(playerUuid, c);
                    }
                    return CompletableFuture.completedFuture(List.<FishCatchRecord>of());
                }
                if (invMatches.isEmpty()) {
                    return CompletableFuture.completedFuture(consumed.stream().map(FishCatchRecord::fromCaughtFish).toList());
                }
                CompletableFuture<List<FishCatchRecord>> resultFut = new CompletableFuture<>();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    Player p = Bukkit.getPlayer(playerUuid);
                    List<FishCatchRecord> invConsumed = new ArrayList<>(invMatches.size());
                    List<ItemStack> removedBackups = new ArrayList<>(invMatches.size());
                    if (p != null && p.isOnline()) {
                        for (var sp : invMatches) {
                            ItemStack backup = sp.stack().clone();
                            if (plugin.getPhysicalFishService().removeExact(p.getInventory(), sp.inventorySlot(), sp.data().uniqueUid())) {
                                removedBackups.add(backup);
                                invConsumed.add(FishCatchRecord.fromCaughtFish(sp.data().toTransientCaughtFish(playerUuid)));
                            }
                        }
                    }
                    if ((consumed.size() + invConsumed.size()) < amount) {
                        for (CaughtFish c : consumed) {
                            plugin.getFishNetService().restoreFishAsync(playerUuid, c);
                        }
                        if (p != null && p.isOnline()) {
                            for (ItemStack backup : removedBackups) {
                                if (!plugin.getPhysicalFishService().giveToEmptySlot(p, backup)) {
                                    p.getWorld().dropItemNaturally(p.getLocation(), backup);
                                }
                            }
                        }
                        resultFut.complete(List.of());
                        return;
                    }
                    List<FishCatchRecord> combined = new ArrayList<>(consumed.size() + invConsumed.size());
                    for (CaughtFish c : consumed) combined.add(FishCatchRecord.fromCaughtFish(c));
                    combined.addAll(invConsumed);
                    resultFut.complete(combined);
                });
                return resultFut;
            });
    }
}
