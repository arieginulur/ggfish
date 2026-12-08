package id.gukgukcraft.ggfish.ui.npc;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.api.FishCatchRecord;
import id.gukgukcraft.ggfish.api.event.GGFishSellEvent;
import id.gukgukcraft.ggfish.config.ContentRegistry;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.config.model.HarbourDefinition;
import id.gukgukcraft.ggfish.config.model.WeightTier;
import id.gukgukcraft.ggfish.database.model.CaughtFish;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.hook.economy.EconomyProvider;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import id.gukgukcraft.ggfish.mechanics.npc.DailyHarbourDemandService;
import id.gukgukcraft.ggfish.mechanics.storage.PhysicalFishService.PhysicalFishData;
import id.gukgukcraft.ggfish.mechanics.storage.PhysicalFishService.SlottedPhysicalFish;
import id.gukgukcraft.ggfish.ui.CustomGuiSupport;
import id.gukgukcraft.ggfish.ui.CustomGuiSupport.SuiteTab;
import id.gukgukcraft.ggfish.ui.GuiItemBuilder;
import id.gukgukcraft.ggfish.ui.MenuHolder;
import id.gukgukcraft.ggfish.ui.UiIcons;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * NPC Fish Merchant GUI (54 slot, ramah 1-tap Java &amp; Bedrock):
 * <ul>
 *     <li>Menjual ikan dari <b>Fish Net</b> sekaligus <b>Ikan Fisik di Inventory</b> pemain!</li>
 *     <li>Daily Harbour Demand (+15% harga jual, reset 00:00 WIB, kuota harian per pelabuhan)</li>
 *     <li>Sell One (1-tap) &amp; Sell All dengan proteksi Trophy/Unique + konfirmasi klik</li>
 *     <li>Anti-dupe atomic {@code catch_id} lock (Fish Net) &amp; verifikasi {@code uniqueUid} (Ikan Fisik)</li>
 * </ul>
 */
public final class FishMerchantGui extends MenuHolder {

    private static final int ITEMS_PER_PAGE = 28;

    private record SellableFish(
        boolean fromInventory,
        long catchId,
        int invSlot,
        String physicalUid,
        String fishId,
        double weightKg,
        double lengthCm,
        WeightTier weightTier,
        String originZone,
        double baseValue,
        CaughtFish backingNetFish,
        PhysicalFishData backingPhysical
    ) {
        String formattedWeight() {
            return String.format(java.util.Locale.US, "%.2f kg", weightKg);
        }

        FishCatchRecord toRecord(Player player) {
            if (backingNetFish != null) {
                return FishCatchRecord.fromCaughtFish(backingNetFish);
            }
            return FishCatchRecord.fromCaughtFish(backingPhysical.toTransientCaughtFish(player.getUniqueId()));
        }
    }

    private final GGFish plugin;
    private final PlayerProfile profile;
    private final String harbourId;
    private final boolean customOverlay;
    private int page;
    private boolean confirmSellAll;
    private boolean busy;

    public FishMerchantGui(GGFish plugin, Player player, PlayerProfile profile, String harbourId) {
        super(6, CustomGuiSupport.resolveTitle(plugin, player, SuiteTab.NPC_MERCHANT));
        this.plugin = plugin;
        this.profile = profile;
        this.harbourId = harbourId == null || harbourId.isBlank() ? "P1" : harbourId.toUpperCase(java.util.Locale.ROOT);
        this.customOverlay = CustomGuiSupport.hasOverlay(plugin, player, SuiteTab.NPC_MERCHANT);
    }

    @Override
    protected void render(Player player) {
        ContentRegistry reg = plugin.getConfigManager().registry();
        ItemResolver resolver = plugin.getHookManager().items();
        EconomyProvider econ = plugin.getHookManager().economy();
        DailyHarbourDemandService demand = plugin.getHarbourDemandService();

        Set<String> demandSpecies = demand.getDemandSpecies(harbourId);
        int remainingQuota = demand.getRemainingQuota(player.getUniqueId(), harbourId);
        int maxQuota = demand.dailyQuotaLimit();
        double bonusMult = demand.bonusMultiplier();
        int bonusPct = (int) Math.round((bonusMult - 1.0) * 100.0);

        String harbourLabel = reg.harbour(harbourId)
            .map(HarbourDefinition::displayName)
            .orElse("<aqua>Harbour " + harbourId + "</aqua>");

        // Top Banner: Daily Harbour Demand Info (Slot 4)
        GuiItemBuilder demandCard = GuiItemBuilder.of(UiIcons.resolve(resolver, UiIcons.DEMAND))
            .name(harbourLabel + " <gold>— Daily Demand</gold>")
            .line("<gray>Bonus Permintaan: <gold><bold>+" + bonusPct + "%</bold></gold></gray>")
            .line("<gray>Sisa Kuota Hari Ini: <aqua>" + remainingQuota + " / " + maxQuota + "</aqua> <dark_gray>(Reset 00:00 WIB)</dark_gray></gray>")
            .blankLine()
            .line("<yellow>Spesies Dicari Hari Ini:</yellow>");
        for (String fishId : demandSpecies) {
            String fName = reg.fishById(fishId).map(FishDefinition::displayName).orElse(fishId);
            demandCard.line(" <gold>★</gold> " + fName);
        }
        setItem(4, demandCard.build());

        List<SellableFish> all = collectAllSellables(player);
        int totalPages = Math.max(1, (int) Math.ceil((double) all.size() / ITEMS_PER_PAGE));
        if (page >= totalPages) page = totalPages - 1;

        int start = page * ITEMS_PER_PAGE;
        int end = Math.min(all.size(), start + ITEMS_PER_PAGE);
        int gridIdx = 0;
        for (int i = start; i < end; i++) {
            SellableFish fish = all.get(i);
            int invSlot = gridSlotFor(gridIdx++);
            FishDefinition def = reg.fishById(fish.fishId()).orElse(null);
            String fName = def != null ? def.displayName() : "<white>" + fish.fishId() + "</white>";

            boolean isDemand = demandSpecies.contains(fish.fishId()) && remainingQuota > 0;
            double sellPrice = round2(fish.baseValue() * (isDemand ? bonusMult : 1.0));

            GuiItemBuilder icon = def != null
                ? GuiItemBuilder.of(resolver.resolve(def.item()))
                : GuiItemBuilder.of(Material.COD);
            icon.name(fName + " <gray>[" + fish.weightTier().name() + "]</gray>" + (isDemand ? " <gold>★ +" + bonusPct + "%</gold>" : ""))
                .line("<gray>Sumber    : " + (fish.fromInventory() ? "<aqua>Inventory (Fisik)</aqua>" : "<gray>Fish Net</gray>") + "</gray>")
                .line("<gray>Berat     : <white>" + fish.formattedWeight() + "</white></gray>")
                .line("<gray>Harga Jual: <green><bold>" + econ.format(sellPrice) + "</bold></green></gray>")
                .blankLine()
                .line("<yellow>▶ Klik untuk jual ikan ini</yellow>")
                .glint(isDemand);

            setButton(invSlot, icon.build(), e -> sellSingle(player, fish, demandSpecies));
        }

        // Bottom Bar: Pagination, Sell Protection Toggle, Sell All, Close
        if (page > 0) {
            setButton(46, GuiItemBuilder.of(UiIcons.resolve(resolver, UiIcons.ARROW_PREV))
                .name("<aqua>◀ Halaman Sebelumnya</aqua>")
                .build(),
                e -> {
                    page--;
                    confirmSellAll = false;
                    open(player);
                });
        }

        boolean protectTrophy = profile.sellProtectTrophy();
        setButton(48, GuiItemBuilder.of(UiIcons.resolve(resolver, protectTrophy ? UiIcons.TOGGLE_ON : UiIcons.TOGGLE_OFF))
            .name("<gold><bold>Proteksi Sell All:</bold></gold> " + (protectTrophy ? "<green>ON</green>" : "<red>OFF</red>"))
            .line("<gray>Saat <white>ON</white>, tombol Sell All hanya menjual</gray>")
            .line("<gray>ikan <white>YOUNG</white> & <white>COMMON</white> (Trophy/Unique aman).</gray>")
            .blankLine()
            .line("<yellow>Klik untuk toggle</yellow>")
            .build(),
            e -> {
                profile.setSellProtectTrophy(!protectTrophy);
                plugin.getPlayerDataCache().saveProfileAsync(profile);
                confirmSellAll = false;
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                open(player);
            });

        SellAllPreview preview = previewSellAll(all, demandSpecies, remainingQuota, bonusMult, protectTrophy);
        setButton(50, GuiItemBuilder.of(confirmSellAll ? Material.LIME_CONCRETE : Material.EMERALD)
            .name(confirmSellAll
                ? "<green><bold>✔ KONFIRMASI SELL ALL (" + preview.items.size() + " ekor)</bold></green>"
                : "<green><bold>Sell All (" + preview.items.size() + " ekor)</bold></green>")
            .line("<gray>Sumber        : <white>" + preview.netCount + "</white> Fish Net · <aqua>" + preview.invCount + "</aqua> Inv Fisik</gray>")
            .line("<gray>Estimasi Total: <gold><bold>" + econ.format(preview.totalPayout) + "</bold></gold></gray>")
            .line(preview.demandCount > 0
                ? "<gold>Termasuk " + preview.demandCount + " ikan bonus Daily Demand!</gold>"
                : "<dark_gray>Tidak ada bonus Demand dalam batch ini</dark_gray>")
            .blankLine()
            .line(preview.items.isEmpty()
                ? "<red>Tidak ada ikan yang bisa dijual</red>"
                : (confirmSellAll ? "<green>Klik sekali lagi untuk MENJUAL SEKARANG!</green>" : "<yellow>Klik untuk konfirmasi Sell All</yellow>"))
            .glint(confirmSellAll)
            .build(),
            e -> {
                if (busy) return;
                if (preview.items.isEmpty()) {
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                    return;
                }
                if (!confirmSellAll) {
                    confirmSellAll = true;
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.3f);
                    open(player);
                    return;
                }
                confirmSellAll = false;
                executeSellAll(player, preview.items, demandSpecies);
            });

        if (page + 1 < totalPages) {
            setButton(52, GuiItemBuilder.of(UiIcons.resolve(resolver, UiIcons.ARROW_NEXT))
                .name("<aqua>Halaman Berikutnya ▶</aqua>")
                .build(),
                e -> {
                    page++;
                    confirmSellAll = false;
                    open(player);
                });
        }

        setButton(53, GuiItemBuilder.of(UiIcons.resolve(resolver, UiIcons.CLOSE))
            .name("<red><bold>Tutup</bold></red>")
            .build(),
            e -> player.closeInventory());

        if (!customOverlay) {
            fillBackground(Material.BLACK_STAINED_GLASS_PANE);
        }
    }

    private List<SellableFish> collectAllSellables(Player player) {
        List<SellableFish> list = new ArrayList<>();
        for (CaughtFish f : profile.fishNet()) {
            list.add(new SellableFish(
                false, f.catchId(), -1, null,
                f.fishId(), f.weightKg(), f.lengthCm(), f.weightTier(), f.originZone(), f.baseValue(),
                f, null
            ));
        }
        for (SlottedPhysicalFish sp : plugin.getPhysicalFishService().scanInventory(player.getInventory())) {
            PhysicalFishData d = sp.data();
            list.add(new SellableFish(
                true, -1L, sp.inventorySlot(), d.uniqueUid(),
                d.fishId(), d.weightKg(), d.lengthCm(), d.weightTier(), d.originZone(), d.baseValue(),
                null, d
            ));
        }
        return list;
    }

    private void sellSingle(Player player, SellableFish fish, Set<String> demandSpecies) {
        if (busy) return;
        EconomyProvider econ = plugin.getHookManager().economy();
        if (!econ.isAvailable()) {
            sendMsg(player, "<yellow>Plugin ekonomi (Vault + EssentialsX/CMI) belum aktif di server.</yellow>");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
            return;
        }
        if (fish.fromInventory()) {
            if (!plugin.getPhysicalFishService().removeExact(player.getInventory(), fish.invSlot(), fish.physicalUid())) {
                open(player);
                return;
            }
            finalizeSingleSale(player, econ, fish.toRecord(player), fish.fishId(), fish.baseValue(), demandSpecies);
            return;
        }
        busy = true;
        plugin.getFishNetService().consumeFishAtomic(player, profile, List.of(fish.catchId()))
            .whenComplete((consumed, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                busy = false;
                if (err != null || consumed == null || consumed.isEmpty()) return;
                CaughtFish c = consumed.get(0);
                finalizeSingleSale(player, econ, FishCatchRecord.fromCaughtFish(c), c.fishId(), c.baseValue(), demandSpecies);
            }));
    }

    private void finalizeSingleSale(
        Player player,
        EconomyProvider econ,
        FishCatchRecord record,
        String fishId,
        double baseValue,
        Set<String> demandSpecies
    ) {
        // Evaluasi kuota Daily Demand secara LIVE saat transaksi dieksekusi (anti-bypass kuota via double-click!)
        DailyHarbourDemandService demand = plugin.getHarbourDemandService();
        boolean isDemand = demandSpecies.contains(fishId) && demand.getRemainingQuota(player.getUniqueId(), harbourId) > 0;
        double sellPrice = round2(baseValue * (isDemand ? demand.bonusMultiplier() : 1.0));
        if (isDemand) {
            demand.recordDemandSales(player.getUniqueId(), harbourId, 1);
        }
        GGFishSellEvent sellEvent = new GGFishSellEvent(player, harbourId, List.of(record), sellPrice);
        Bukkit.getPluginManager().callEvent(sellEvent);
        double finalPayout = sellEvent.getFinalPayout();
        econ.deposit(player, finalPayout);
        if (player.isOnline()) {
            sendMsg(player, "<green>Terjual! Kamu menerima <gold>" + econ.format(finalPayout) + "</gold>.</green>");
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
            open(player);
        }
    }

    private void executeSellAll(Player player, List<SellableFish> targets, Set<String> demandSpecies) {
        if (busy) return;
        EconomyProvider econ = plugin.getHookManager().economy();
        if (!econ.isAvailable()) {
            sendMsg(player, "<yellow>Plugin ekonomi (Vault + EssentialsX/CMI) belum aktif di server.</yellow>");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
            return;
        }

        List<Long> netIds = new ArrayList<>();
        List<SellableFish> consumedPhysical = new ArrayList<>();
        for (SellableFish sf : targets) {
            if (sf.fromInventory()) {
                if (plugin.getPhysicalFishService().removeExact(player.getInventory(), sf.invSlot(), sf.physicalUid())) {
                    consumedPhysical.add(sf);
                }
            } else {
                netIds.add(sf.catchId());
            }
        }

        if (netIds.isEmpty()) {
            if (!consumedPhysical.isEmpty()) {
                finalizeBatchSale(player, econ, List.of(), consumedPhysical, demandSpecies);
            }
            return;
        }

        busy = true;
        plugin.getFishNetService().consumeFishAtomic(player, profile, netIds)
            .whenComplete((consumedNet, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                busy = false;
                List<CaughtFish> safeNet = (err != null || consumedNet == null) ? List.of() : consumedNet;
                if (safeNet.isEmpty() && consumedPhysical.isEmpty()) return;
                finalizeBatchSale(player, econ, safeNet, consumedPhysical, demandSpecies);
            }));
    }

    private void finalizeBatchSale(
        Player player,
        EconomyProvider econ,
        List<CaughtFish> consumedNet,
        List<SellableFish> consumedPhysical,
        Set<String> demandSpecies
    ) {
        DailyHarbourDemandService demand = plugin.getHarbourDemandService();
        int remaining = demand.getRemainingQuota(player.getUniqueId(), harbourId);
        double mult = demand.bonusMultiplier();
        double payout = 0.0;
        int demandSold = 0;
        List<FishCatchRecord> soldRecords = new ArrayList<>(consumedNet.size() + consumedPhysical.size());

        for (CaughtFish f : consumedNet) {
            if (demandSpecies.contains(f.fishId()) && remaining > 0) {
                payout += f.baseValue() * mult;
                remaining--;
                demandSold++;
            } else {
                payout += f.baseValue();
            }
            soldRecords.add(FishCatchRecord.fromCaughtFish(f));
        }
        for (SellableFish sf : consumedPhysical) {
            if (demandSpecies.contains(sf.fishId()) && remaining > 0) {
                payout += sf.baseValue() * mult;
                remaining--;
                demandSold++;
            } else {
                payout += sf.baseValue();
            }
            soldRecords.add(sf.toRecord(player));
        }

        payout = round2(payout);
        if (demandSold > 0) {
            demand.recordDemandSales(player.getUniqueId(), harbourId, demandSold);
        }
        GGFishSellEvent sellEvent = new GGFishSellEvent(player, harbourId, soldRecords, payout);
        Bukkit.getPluginManager().callEvent(sellEvent);
        double finalPayout = sellEvent.getFinalPayout();
        econ.deposit(player, finalPayout);

        if (player.isOnline()) {
            sendMsg(player, "<green>Terjual <white>" + soldRecords.size() + " ekor</white> seharga <gold><bold>"
                + econ.format(finalPayout) + "</bold></gold>!</green>");
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
            open(player);
        }
    }

    private record SellAllPreview(List<SellableFish> items, double totalPayout, int demandCount, int netCount, int invCount) {}

    private SellAllPreview previewSellAll(
        List<SellableFish> all,
        Set<String> demandSpecies,
        int remainingQuota,
        double bonusMult,
        boolean protectTrophy
    ) {
        List<SellableFish> items = new ArrayList<>();
        double total = 0.0;
        int quotaLeft = remainingQuota;
        int demandCount = 0;
        int netCount = 0;
        int invCount = 0;

        for (SellableFish f : all) {
            if (protectTrophy && f.weightTier().isTrophyEligible()) continue;
            items.add(f);
            if (f.fromInventory()) invCount++;
            else netCount++;
            if (demandSpecies.contains(f.fishId()) && quotaLeft > 0) {
                total += f.baseValue() * bonusMult;
                quotaLeft--;
                demandCount++;
            } else {
                total += f.baseValue();
            }
        }
        return new SellAllPreview(items, round2(total), demandCount, netCount, invCount);
    }

    private void sendMsg(Player player, String body) {
        Messages msg = plugin.getConfigManager().messages();
        player.sendMessage(msg.parse(msg.raw("prefix", "") + body));
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static int gridSlotFor(int idx) {
        int row = idx / 7;
        int col = idx % 7;
        return (row + 1) * 9 + (col + 1);
    }
}
