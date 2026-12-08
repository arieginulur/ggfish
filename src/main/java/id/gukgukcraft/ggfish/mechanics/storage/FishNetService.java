package id.gukgukcraft.ggfish.mechanics.storage;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.api.FishCatchRecord;
import id.gukgukcraft.ggfish.api.event.GGFishCatchEvent;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;
import id.gukgukcraft.ggfish.database.DatabaseManager;
import id.gukgukcraft.ggfish.database.PlayerDataCache;
import id.gukgukcraft.ggfish.database.dao.FishNetDao;
import id.gukgukcraft.ggfish.database.model.CaughtFish;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.PlayerSettingsEnums.CatchMode;
import id.gukgukcraft.ggfish.engine.loot.RolledFish;
import id.gukgukcraft.ggfish.mechanics.progression.XpScaler;
import id.gukgukcraft.ggfish.mechanics.rig.RigBalanceEvaluator;
import id.gukgukcraft.ggfish.mechanics.storage.PhysicalFishService.PhysicalFishData;
import id.gukgukcraft.ggfish.mechanics.storage.PhysicalFishService.SlottedPhysicalFish;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Mengelola penyimpanan tangkapan ikan (mendukung mode {@code PHYSICAL} overflow ke Inventory
 * maupun mode {@code VIRTUAL} 100% Fish Net via {@code config.yml -> fish-storage.mode}).
 */
public final class FishNetService {

    public record DepositSummary(int deposited, int skipped) {}

    private final GGFish plugin;
    private final DatabaseManager db;
    private final PlayerDataCache cache;
    private final HoldFishService holdFishService;
    private final PhysicalFishService physicalFishService;
    private final FishNetDao dao = new FishNetDao();

    public FishNetService(
        GGFish plugin,
        DatabaseManager db,
        PlayerDataCache cache,
        HoldFishService holdFishService,
        PhysicalFishService physicalFishService
    ) {
        this.plugin = plugin;
        this.db = db;
        this.cache = cache;
        this.holdFishService = holdFishService;
        this.physicalFishService = physicalFishService;
    }

    /** Dipanggil oleh MinigameManager saat pemain menuntaskan duel ikan (0.0m). */
    public void handleCatch(
        Player player,
        PlayerProfile profile,
        RolledFish fish,
        RigBalanceEvaluator.Assessment rig,
        ZoneDefinition zone,
        Location bobberLoc
    ) {
        FishNetTier tier = FishNetTier.ofLevel(profile.fishNetLevel());
        double currentWeight = profile.fishNetTotalWeightKg();
        boolean physicalMode = plugin.getConfigManager().settings().fishStorage().isPhysical();

        boolean wantsAutoRelease = profile.catchMode() == CatchMode.AUTO_RELEASE
            && !(profile.protectTrophy() && fish.weightTier().isTrophyEligible());
        boolean exceedsSingleCap = fish.weightKg() > tier.maxSingleFishKg();
        boolean netFull = (currentWeight + fish.weightKg()) > tier.maxTotalWeightKg();
        boolean fitsNet = !exceedsSingleCap && !netFull;

        boolean overflowToPhysicalInv = false;
        boolean bothFull = false;
        boolean release;

        if (wantsAutoRelease) {
            release = true;
        } else if (fitsNet) {
            release = false;
        } else if (physicalMode) {
            // Fish Net penuh / melebihi Max Single Fish -> overflow sebagai Ikan Fisik ke Inventory Minecraft!
            if (player.getInventory().firstEmpty() != -1) {
                overflowToPhysicalInv = true;
                release = false;
            } else {
                // Fish Net & Inventory dua-duanya penuh -> otomatis Auto-Release (+35% XP, tidak masuk inv)
                bothFull = true;
                release = true;
            }
        } else {
            release = true;
        }

        XpScaler.Result xp = XpScaler.calculate(
            fish,
            rig.rod(),
            zone,
            profile.fishingLevel(),
            release,
            plugin.getConfigManager().settings().progression()
        );
        plugin.getLevelService().awardXp(player, profile, xp.finalXp());
        var auraCfg = plugin.getConfigManager().settings().auraSkills();
        if (auraCfg.enabled() && auraCfg.xpMultiplier() > 0.0 && plugin.getHookManager().skills().isAvailable()) {
            double auraXp = Math.round(xp.finalXp() * auraCfg.xpMultiplier() * 100.0) / 100.0;
            plugin.getHookManager().skills().awardFishingXp(player, auraXp, auraCfg.applyAuraMultipliers());
        }
        plugin.getProgressionService().recordCatchProgression(player, profile, fish);
        if (plugin.getEventManager() != null) {
            plugin.getEventManager().recordHuntCatch(player, fish);
        }
        Bukkit.getPluginManager().callEvent(new GGFishCatchEvent(
            player,
            FishCatchRecord.fromRolledFish(fish),
            rig,
            xp.finalXp(),
            release
        ));

        Messages msg = plugin.getConfigManager().messages();
        String tierBadge = tierBadge(fish.weightTier());

        if (release) {
            String reason;
            if (wantsAutoRelease) {
                reason = "<aqua>Auto-Release</aqua>";
            } else if (bothFull) {
                reason = "<gold>Fish Net & Inventory penuh → Auto-Release!</gold>";
            } else if (exceedsSingleCap) {
                reason = "<gold>Melebihi Max Single Fish (" + String.format("%.0fkg", tier.maxSingleFishKg()) + ") → Auto-Release!</gold>";
            } else {
                reason = "<gold>Fish Net penuh (" + String.format("%.1f/%.0fkg", currentWeight, tier.maxTotalWeightKg()) + ") → Auto-Release!</gold>";
            }

            player.sendMessage(msg.parse(
                msg.raw("prefix", "")
                    + "<green>Tertangkap!</green> " + fish.definition().displayName() + " " + tierBadge
                    + " <white>" + fish.formattedWeight() + "</white> <gray>(" + fish.formattedLength() + ")</gray>"
                    + " <dark_gray>|</dark_gray> " + reason
                    + " <dark_gray>|</dark_gray> <yellow>+" + xp.finalXp() + " XP</yellow> <green>(+35% Release)</green>"
            ));
            return;
        }

        if (overflowToPhysicalInv) {
            ItemStack physicalItem = physicalFishService.buildItem(fish.definition(), fish, player.getName());
            physicalFishService.giveToEmptySlot(player, physicalItem);
            String overflowReason = exceedsSingleCap
                ? "<aqua>Melebihi Max Net → Masuk Inventory (Fisik)!</aqua>"
                : "<aqua>Fish Net penuh → Masuk Inventory (Fisik)!</aqua>";
            player.sendMessage(msg.parse(
                msg.raw("prefix", "")
                    + "<green>Tertangkap!</green> " + fish.definition().displayName() + " " + tierBadge
                    + " <white>" + fish.formattedWeight() + "</white> <gray>(" + fish.formattedLength() + ")</gray>"
                    + " <dark_gray>|</dark_gray> " + overflowReason
                    + " <dark_gray>|</dark_gray> <yellow>+" + xp.finalXp() + " XP</yellow> " + xp.rating().displayTag()
            ));
            return;
        }

        // KEEP -> Async INSERT ke gf_fish_net & masukkan ke cache Fish Net pemain
        double projectedWeight = currentWeight + fish.weightKg();
        player.sendMessage(msg.parse(
            msg.raw("prefix", "")
                + "<green>Tertangkap!</green> " + fish.definition().displayName() + " " + tierBadge
                + " <white>" + fish.formattedWeight() + "</white> <gray>(" + fish.formattedLength() + ")</gray>"
                + " <dark_gray>|</dark_gray> <aqua>Fish Net: " + String.format("%.1f/%.0fkg", projectedWeight, tier.maxTotalWeightKg()) + "</aqua>"
                + " <dark_gray>|</dark_gray> <yellow>+" + xp.finalXp() + " XP</yellow> " + xp.rating().displayTag()
        ));

        UUID uuid = player.getUniqueId();
        db.supplyAsync(conn -> {
            try {
                return dao.insert(conn, uuid, fish);
            } catch (SQLException e) {
                throw new IllegalStateException("Failed inserting catch into gf_fish_net", e);
            }
        }).whenComplete((saved, err) -> {
            if (err != null) {
                plugin.getSLF4JLogger().error("Failed to save caught fish to gf_fish_net for {}", uuid, err);
                return;
            }
            cache.get(uuid).ifPresent(p -> p.addCaughtFish(saved));
        });
    }

    /** Menarik 1 ikan dari Fish Net menjadi item Ikan Fisik di Inventory pemain (anti-dupe atomic). */
    public CompletableFuture<Boolean> withdrawToPhysical(Player player, PlayerProfile profile, CaughtFish fish) {
        if (player == null || !player.isOnline() || fish == null) {
            return CompletableFuture.completedFuture(false);
        }
        if (player.getInventory().firstEmpty() == -1) {
            return CompletableFuture.completedFuture(false);
        }
        FishDefinition def = plugin.getConfigManager().registry().fishById(fish.fishId()).orElse(null);
        if (def == null) {
            return CompletableFuture.completedFuture(false);
        }
        return consumeFishAtomic(player, profile, List.of(fish.catchId())).thenApply(consumed -> {
            if (consumed.isEmpty()) return false;
            CaughtFish removed = consumed.get(0);
            UUID uuid = profile.uuid();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) {
                    // Pemain disconnect di jendela 5-20ms commit MySQL -> kembalikan ikan ke Fish Net agar tidak pernah hilang!
                    restoreFishAsync(uuid, removed);
                    return;
                }
                ItemStack physical = physicalFishService.buildItem(def, removed, player.getName());
                if (!physicalFishService.giveToEmptySlot(player, physical)) {
                    player.getWorld().dropItemNaturally(player.getLocation(), physical);
                }
            });
            return true;
        });
    }

    /** Mengembalikan 1 ekor ikan ke {@code gf_fish_net} &amp; cache jika transaksi batal/disconnect setelah consume. */
    public CompletableFuture<Void> restoreFishAsync(UUID playerUuid, CaughtFish fish) {
        if (playerUuid == null || fish == null) {
            return CompletableFuture.completedFuture(null);
        }
        return db.supplyAsync(conn -> {
            try {
                return dao.insert(
                    conn,
                    playerUuid,
                    fish.fishId(),
                    fish.weightKg(),
                    fish.lengthCm(),
                    fish.weightTier(),
                    fish.originZone(),
                    fish.baseValue()
                );
            } catch (SQLException e) {
                throw new IllegalStateException("Failed restoring fish into gf_fish_net", e);
            }
        }).handle((saved, err) -> {
            if (err != null) {
                plugin.getSLF4JLogger().error("Failed restoring fish {} for {}", fish.fishId(), playerUuid, err);
                return null;
            }
            cache.get(playerUuid).ifPresent(p -> p.addCaughtFish(saved));
            return null;
        });
    }

    /** Menyimpan seluruh Ikan Fisik dari Inventory yang muat ke dalam Fish Net (anti-dupe atomic + rollback). */
    public DepositSummary depositPhysicalFromInventory(Player player, PlayerProfile profile) {
        return depositPhysicalFromInventoryAsync(player, profile).join();
    }

    /**
     * Versi async yang selesai TEPAT setelah seluruh {@code INSERT} MySQL masuk ke cache {@code profile.fishNet()},
     * sehingga GUI bisa langsung refresh tanpa jeda tebak-tebakan!
     */
    public CompletableFuture<DepositSummary> depositPhysicalFromInventoryAsync(Player player, PlayerProfile profile) {
        if (player == null || profile == null) {
            return CompletableFuture.completedFuture(new DepositSummary(0, 0));
        }
        FishNetTier tier = FishNetTier.ofLevel(profile.fishNetLevel());
        double projectedWeight = profile.fishNetTotalWeightKg();

        List<SlottedPhysicalFish> found = physicalFishService.scanInventory(player.getInventory());
        int deposited = 0;
        int skipped = 0;
        UUID uuid = player.getUniqueId();
        List<CompletableFuture<Void>> pending = new ArrayList<>();

        for (SlottedPhysicalFish slotted : found) {
            PhysicalFishData data = slotted.data();
            if (data.weightKg() > tier.maxSingleFishKg()
                || (projectedWeight + data.weightKg()) > tier.maxTotalWeightKg()) {
                skipped++;
                continue;
            }
            ItemStack backupClone = slotted.stack().clone();
            if (!physicalFishService.removeExact(player.getInventory(), slotted.inventorySlot(), data.uniqueUid())) {
                continue;
            }
            projectedWeight += data.weightKg();
            deposited++;

            CompletableFuture<Void> insertFut = db.supplyAsync(conn -> {
                try {
                    return dao.insert(conn, uuid, data.fishId(), data.weightKg(), data.lengthCm(),
                        data.weightTier(), data.originZone(), data.baseValue());
                } catch (SQLException e) {
                    throw new IllegalStateException("Failed depositing physical fish into gf_fish_net", e);
                }
            }).handle((saved, err) -> {
                if (err != null) {
                    plugin.getSLF4JLogger().error("Failed to deposit physical fish for {}", uuid, err);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline()) {
                            if (!physicalFishService.giveToEmptySlot(player, backupClone)) {
                                player.getWorld().dropItemNaturally(player.getLocation(), backupClone);
                            }
                        }
                    });
                    return null;
                }
                cache.get(uuid).ifPresent(p -> p.addCaughtFish(saved));
                return null;
            });
            pending.add(insertFut);
        }

        DepositSummary summary = new DepositSummary(deposited, skipped);
        if (pending.isEmpty()) {
            return CompletableFuture.completedFuture(summary);
        }
        return CompletableFuture.allOf(pending.toArray(CompletableFuture[]::new))
            .thenApply(v -> summary);
    }

    /** Manual Release dari GUI Fish Net (tanpa bonus XP, menggunakan atomic catch_id lock). */
    public CompletableFuture<Boolean> manualRelease(Player player, PlayerProfile profile, long catchId) {
        return consumeFishAtomic(player, profile, List.of(catchId)).thenApply(list -> !list.isEmpty());
    }

    /**
     * Menghapus daftar {@code catch_id} secara atomic anti-dupe (dipakai Manual Release,
     * Withdraw Physical, Fish Merchant, Trophy Trade, &amp; Virtual Quest Delivery).
     */
    public CompletableFuture<List<CaughtFish>> consumeFishAtomic(
        Player player,
        PlayerProfile profile,
        Collection<Long> requestedIds
    ) {
        List<CaughtFish> lockedFish = new ArrayList<>();
        List<Long> lockedIds = new ArrayList<>();

        for (Long id : requestedIds) {
            if (id == null || !cache.tryLockCatch(id)) continue;
            var found = profile.findCaughtFish(id);
            if (found.isEmpty()) {
                cache.unlockCatch(id);
                continue;
            }
            profile.removeCaughtFish(id);
            lockedFish.add(found.get());
            lockedIds.add(id);
        }

        if (lockedIds.isEmpty()) {
            return CompletableFuture.completedFuture(List.of());
        }

        // Bersihkan Hold Fish di Main Thread jika catch_id yang sama sedang dipegang
        if (player != null && player.isOnline()) {
            Runnable clearTask = () -> {
                for (Long id : lockedIds) {
                    holdFishService.clearIfMatches(player, id);
                }
            };
            if (Bukkit.isPrimaryThread()) {
                clearTask.run();
            } else {
                Bukkit.getScheduler().runTask(plugin, clearTask);
            }
        }

        UUID uuid = profile.uuid();
        return db.runAsync(conn -> dao.delete(conn, uuid, lockedIds))
            .handle((ignored, err) -> {
                for (Long id : lockedIds) {
                    cache.unlockCatch(id);
                }
                if (err != null) {
                    for (CaughtFish f : lockedFish) {
                        profile.addCaughtFish(f);
                    }
                    plugin.getSLF4JLogger().error("Failed deleting fish {} for {}", lockedIds, uuid, err);
                    return List.<CaughtFish>of();
                }
                return lockedFish;
            });
    }

    private static String tierBadge(id.gukgukcraft.ggfish.config.model.WeightTier tier) {
        return switch (tier) {
            case YOUNG -> "<gray>[YOUNG]</gray>";
            case COMMON -> "<white>[COMMON]</white>";
            case TROPHY -> "<gold><bold>[TROPHY]</bold></gold>";
            case UNIQUE -> "<light_purple><bold>[UNIQUE]</bold></light_purple>";
        };
    }
}
