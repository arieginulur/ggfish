package id.gukgukcraft.ggfish.ui;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.ContentRegistry;
import id.gukgukcraft.ggfish.config.MainSettings;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.config.model.ItemRef;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Bait;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.HookLure;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Line;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Reel;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Rod;
import id.gukgukcraft.ggfish.database.model.OwnedReel;
import id.gukgukcraft.ggfish.database.model.OwnedRod;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.RigLoadout;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import id.gukgukcraft.ggfish.mechanics.rig.RigBalanceEvaluator;
import id.gukgukcraft.ggfish.mechanics.rig.RigItemService;
import id.gukgukcraft.ggfish.mechanics.storage.BaitBagService;
import id.gukgukcraft.ggfish.mechanics.storage.TackleStockHelper;
import id.gukgukcraft.ggfish.ui.CustomGuiSupport.SuiteTab;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Rig Workbench &amp; Rod Locker bergaya Fishing Planet (54-slot 1:1 dengan {@code workbench.png}):
 * Panel kiri = Rig Preset, 5 slot komponen, &amp; Mode Tong Sampah (Trash Consumables);
 * Panel kanan (5×4) = Locker stok milik pemain (hanya yang dimiliki!) dengan indikator angka stack.
 */
public final class RigWorkbenchGui extends MenuHolder {

    public enum LockerFilter { ROD, REEL, LINE, HOOK_LURE, BAIT }

    private static final int[] LOCKER_SLOTS = {
        13, 14, 15, 16, 17,
        22, 23, 24, 25, 26,
        31, 32, 33, 34, 35,
        40, 41, 42, 43, 44
    };

    private final GGFish plugin;
    private final PlayerProfile profile;
    private final boolean customOverlay;
    private LockerFilter filter = LockerFilter.ROD;
    private int lockerPage = 0;
    private boolean trashMode = false;

    public RigWorkbenchGui(GGFish plugin, Player player, PlayerProfile profile) {
        super(6, CustomGuiSupport.resolveTitle(plugin, player, SuiteTab.WORKBENCH));
        this.plugin = plugin;
        this.profile = profile;
        this.customOverlay = CustomGuiSupport.hasOverlay(plugin, player, SuiteTab.WORKBENCH);
    }

    @Override
    protected void render(Player player) {
        ContentRegistry reg = plugin.getConfigManager().registry();
        MainSettings settings = plugin.getConfigManager().settings();
        ItemResolver r = plugin.getHookManager().items();
        Messages msg = plugin.getConfigManager().messages();

        // Row 0, Slots 4..8: Unified 5 Top Tabs
        CustomGuiSupport.renderTopTabs(this, plugin, player, profile, SuiteTab.WORKBENCH);

        // Row 0, Slots 0..3: 4 Preset Rig Tabs (1..4)
        for (int i = 0; i < 4; i++) {
            int slotNum = i + 1;
            boolean unlocked = slotNum <= profile.unlockedRigSlots();
            boolean active = slotNum == profile.activeRigSlot();
            MainSettings.RigSlotRequirement req = settings.rig().slotRequirement(slotNum);

            if (!unlocked) {
                setButton(i, GuiItemBuilder.of(UiIcons.paintedOr(r, customOverlay, Material.IRON_BARS))
                    .name("<gray><bold>Rig Preset #" + slotNum + "</bold> <dark_gray>(Terkunci)</dark_gray></gray>")
                    .line("<gray>Syarat Level: <yellow>Lv " + req.requiredLevel() + "</yellow></gray>")
                    .line("<gray>Biaya Unlock: <gold>" + String.format("%.0f", req.unlockCost()) + "</gold></gray>")
                    .blankLine()
                    .line("<dark_gray>Buka di NPC Tackle Shop (Tab Equipment).</dark_gray>")
                    .build(),
                    e -> player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f));
            } else {
                String rodLabel = reg.rod(profile.rig(slotNum).rodId()).map(Rod::displayName).orElse("<dark_gray>Kosong</dark_gray>");
                setButton(i, GuiItemBuilder.of(UiIcons.paintedOr(r, customOverlay, active ? Material.LIME_CONCRETE : Material.LIGHT_BLUE_CONCRETE))
                    .name((active ? "<green><bold>▶ Rig Preset #" + slotNum + " (Aktif)</bold></green>"
                        : "<aqua><bold>Rig Preset #" + slotNum + "</bold></aqua>"))
                    .line("<gray>Rod: </gray>" + rodLabel)
                    .line(active ? "<green>Sedang dipilih</green>" : "<yellow>Klik untuk beralih preset</yellow>")
                    .glint(!customOverlay && active)
                    .build(),
                    e -> {
                        if (!active) {
                            if (plugin.getMinigameManager() != null) {
                                plugin.getMinigameManager().cancelSession(player.getUniqueId(), true);
                            }
                            profile.setActiveRigSlot(slotNum);
                            plugin.getRigItemService().refreshEquippedRod(player, profile);
                            plugin.getPlayerDataCache().saveProfileAsync(profile);
                            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                            open(player);
                        }
                    });
            }
        }

        RigLoadout rig = profile.activeRig();
        RigBalanceEvaluator.Assessment a = RigBalanceEvaluator.evaluate(
            profile, rig, reg, settings.rig().lowDurabilityWarnPct()
        );

        // Slot 9 (col 0, row 1): Rig Balance Indicator
        ItemRef balanceIcon = !a.castReady() ? UiIcons.BALANCE_RISK : switch (a.balance()) {
            case BALANCED -> UiIcons.BALANCE_OK;
            case MISMATCHED -> UiIcons.BALANCE_WARN;
            case RISKY -> UiIcons.BALANCE_RISK;
        };
        GuiItemBuilder balCard = GuiItemBuilder.of(UiIcons.resolve(r, balanceIcon))
            .name("<white><bold>Rig Balance:</bold></white> " + (a.castReady()
                ? RigItemService.balanceLabel(a.balance())
                : "<red>Belum Lengkap</red>"))
            .line("<gray>Max Effective Load: <white>" + RigBalanceEvaluator.formatKg(a.effectiveMaxWeightKg()) + "</white></gray>")
            .line("<gray>Total Luck: <aqua>+" + String.format("%.1f", a.totalLuck()) + "</aqua> <dark_gray>|</dark_gray> <gray>Speed:</gray> <yellow>"
                + String.format("%.2fx", a.totalLureSpeed()) + "</yellow></gray>");
        for (String issue : a.issues()) balCard.line("<red>✖ " + issue + "</red>");
        for (String warn : a.warnings()) balCard.line("<gold>⚠ " + warn + "</gold>");
        setItem(9, balCard.build());

        // Left Rig Slots (exact 1:1 with workbench.png!)
        // 19 = Rod Pedestal | 11 = Hook/Lure | 20 = Bait | 29 = Reel | 38 = Line
        renderRodSlot(player, r, a);
        renderHookSlot(player, r, rig, a);
        renderBaitSlot(player, r, rig, a);
        renderReelSlot(player, r, a);
        renderLineSlot(player, r, rig, a);

        // Slot 36 (col 0, row 4): Tong Sampah (Trash Mode — khusus Line, Hook/Lure, & Bait)
        renderTrashButton(player);

        // Right Panel (5x4 = 20 slots): Live Locker for active filter!
        renderLockerPanel(player, reg, r, rig, a);

        // Row 5, Slots 45..47: Wide EQUIP ROD button
        boolean equipped = plugin.getRigItemService().hasEquippedRod(player);
        for (int s : new int[]{45, 46, 47}) {
            setButton(s, GuiItemBuilder.of(UiIcons.paintedOr(r, customOverlay, s == 46 ? Material.FISHING_ROD : Material.LIME_STAINED_GLASS_PANE))
                .name(equipped ? "<green><bold>EQUIP / REFRESH ROD</bold></green>" : "<green><bold>EQUIP ROD</bold></green>")
                .line("<gray>Pasang Alat Pancing <white>Rig #" + profile.activeRigSlot() + "</white> ke inventory.</gray>")
                .glint(!customOverlay && equipped)
                .build(),
                e -> {
                    RigItemService.EquipResult res = plugin.getRigItemService().equipRod(player, profile, profile.activeRigSlot());
                    switch (res) {
                        case EQUIPPED -> {
                            msg.send(player, "rig.equipped", Placeholder.unparsed("slot", String.valueOf(profile.activeRigSlot())));
                            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.9f, 1.1f);
                            open(player);
                        }
                        case UPDATED_IN_PLACE -> {
                            msg.send(player, "rig.updated", Placeholder.unparsed("slot", String.valueOf(profile.activeRigSlot())));
                            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.9f, 1.2f);
                            open(player);
                        }
                        case NO_ROD_IN_RIG -> msg.send(player, "rig.no-rod-selected");
                        case INVENTORY_FULL -> msg.send(player, "rig.inventory-full");
                    }
                });
        }

        // Row 5, Slot 48: Dedicated Unequip Rod slot
        setButton(48, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.UNEQUIP))
            .name("<gold><bold>Unequip Rod</bold></gold>")
            .line("<gray>Simpan kembali Alat Pancing dari inventory.</gray>")
            .build(),
            e -> {
                if (plugin.getMinigameManager() != null) {
                    plugin.getMinigameManager().cancelSession(player.getUniqueId(), true);
                }
                if (plugin.getRigItemService().unequipRod(player)) {
                    msg.send(player, "rig.unequipped");
                    player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_GENERIC, 0.8f, 0.9f);
                    open(player);
                } else {
                    msg.send(player, "rig.not-equipped");
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                }
            });

        // Row 5, Slots 50..52: Wide HUB MENU button
        CustomGuiSupport.renderHubMenuButton(this, plugin, player, profile, customOverlay, 50, 51, 52);

        if (!customOverlay) {
            fillBackground(Material.BLACK_STAINED_GLASS_PANE);
        }
    }

    private void renderTrashButton(Player player) {
        boolean consumableTab = filter == LockerFilter.LINE || filter == LockerFilter.HOOK_LURE || filter == LockerFilter.BAIT;
        if (!consumableTab) {
            trashMode = false;
            setItem(36, GuiItemBuilder.of(Material.CAULDRON)
                .name("<gray><bold>Tong Sampah</bold></gray>")
                .line("<dark_gray>Rod & Reel bersifat permanen.</dark_gray>")
                .line("<gray>Jual kembali <gold>50%</gold> di <white>NPC Tackle Shop</white>.</gray>")
                .line("<dark_gray>Pilih tab Line / Hook / Bait untuk membuang stok.</dark_gray>")
                .build());
            return;
        }
        setButton(36, GuiItemBuilder.of(trashMode ? Material.LAVA_BUCKET : Material.CAULDRON)
            .name(trashMode ? "<red><bold>🗑 MODE BUANG: AKTIF</bold></red>" : "<gray><bold>🗑 Tong Sampah (OFF)</bold></gray>")
            .line(trashMode
                ? "<red>Klik item di Locker kanan untuk MEMBUANG stok!</red>"
                : "<gray>Aktifkan untuk membuang stok Line, Hook/Lure, atau Bait.</gray>")
            .line(trashMode
                ? "<yellow>Klik: Buang 1 paket | Shift-Klik: Buang semua</yellow>"
                : "<yellow>Klik untuk mengaktifkan Mode Buang</yellow>")
            .glint(trashMode)
            .build(),
            e -> {
                trashMode = !trashMode;
                player.playSound(player.getLocation(),
                    trashMode ? Sound.BLOCK_IRON_TRAPDOOR_OPEN : Sound.UI_BUTTON_CLICK, 0.8f, trashMode ? 0.9f : 1.2f);
                open(player);
            });
    }

    private void renderRodSlot(Player player, ItemResolver r, RigBalanceEvaluator.Assessment a) {
        Rod rod = a.rod();
        boolean sel = filter == LockerFilter.ROD;
        int reqMeters = TackleStockHelper.requiredLineMeters(rod);
        GuiItemBuilder b = (rod != null && a.ownedRod() != null)
            ? GuiItemBuilder.of(r.resolve(rod.item()))
                .name("<yellow><bold>Rod:</bold></yellow> " + rod.displayName() + " <dark_gray>[Lv " + rod.requiredLevel() + "]</dark_gray>")
                .line("<gray>Level Gear: <aqua>Lv " + rod.requiredLevel() + "</aqua></gray>")
                .line("<gray>Durability: <white>" + fmtPct(a.ownedRod().durability(), rod.maxDurability()) + "</white></gray>")
                .line("<gray>Max Weight: <white>" + RigBalanceEvaluator.formatKg(rod.maxWeightKg()) + "</white></gray>")
                .line("<gray>Rec. Line : <white>" + RigBalanceEvaluator.formatKg(rod.recommendedLineMinKg())
                    + "–" + RigBalanceEvaluator.formatKg(rod.recommendedLineMaxKg()) + "</white> <dark_gray>(" + reqMeters + "m/pasang)</dark_gray></gray>")
                .blankLine()
                .line(sel ? "<green>▶ Menampilkan Rod Locker di kanan</green>" : "<yellow>Klik untuk lihat Rod Locker (" + profile.ownedRods().size() + ")</yellow>")
            : GuiItemBuilder.of(Material.STICK)
                .name("<yellow><bold>Rod:</bold></yellow> <dark_gray>Kosong</dark_gray>")
                .line("<yellow>Klik untuk memilih Rod (" + profile.ownedRods().size() + ")</yellow>");
        setButton(19, b.glint(sel).build(), e -> selectFilter(player, LockerFilter.ROD));
    }

    private void renderHookSlot(Player player, ItemResolver r, RigLoadout rig, RigBalanceEvaluator.Assessment a) {
        HookLure h = a.hookLure();
        boolean sel = filter == LockerFilter.HOOK_LURE;
        int ownedTypes = profile.hookLureStock().size();
        GuiItemBuilder b = h != null
            ? GuiItemBuilder.of(r.resolve(h.item()))
                .name("<gold><bold>" + (h.isLure() ? "Lure:" : "Hook:") + "</bold></gold> " + h.displayName() + " <dark_gray>[Lv " + h.requiredLevel() + "]</dark_gray>")
                .line("<gray>Level Gear: <aqua>Lv " + h.requiredLevel() + "</aqua></gray>")
                .line("<gray>Target: <white>" + RigBalanceEvaluator.formatKg(h.minFishWeightKg())
                    + "–" + RigBalanceEvaluator.formatKg(h.maxFishWeightKg()) + "</white></gray>")
                .line(h.hasDurability()
                    ? "<gray>Durability: <white>" + fmtPct(rig.hookOrLureDurability(), h.maxDurability()) + "</white></gray>"
                    : "<gray>Cadangan Locker: <aqua>x" + profile.hookLureAmount(h.id()) + "</aqua></gray>")
                .line(sel ? "<green>▶ Menampilkan Hook/Lure Locker di kanan</green>" : "<yellow>Klik untuk ganti Hook/Lure (" + ownedTypes + " jenis)</yellow>")
            : GuiItemBuilder.of(Material.TRIPWIRE_HOOK)
                .name("<gold><bold>Hook / Lure:</bold></gold> <dark_gray>Kosong</dark_gray>")
                .line("<yellow>Klik untuk pasang Hook/Lure (" + ownedTypes + " jenis)</yellow>");
        setButton(11, b.glint(sel).build(), e -> selectFilter(player, LockerFilter.HOOK_LURE));
    }

    private void renderBaitSlot(Player player, ItemResolver r, RigLoadout rig, RigBalanceEvaluator.Assessment a) {
        boolean sel = filter == LockerFilter.BAIT;
        if (a.hookLure() != null && a.hookLure().isLure()) {
            setItem(20, GuiItemBuilder.of(Material.LIME_DYE)
                .name("<green><bold>Bait:</bold></green> <dark_gray>Tidak perlu (Lure)</dark_gray>")
                .build());
            return;
        }
        Bait bait = a.bait();
        GuiItemBuilder b = (bait != null && rig.baitAmount() > 0)
            ? GuiItemBuilder.of(r.resolve(bait.item()))
                .amount(TackleStockHelper.visualStackAmount(rig.baitAmount()))
                .name("<green><bold>Bait:</bold></green> " + bait.displayName() + " <white>x" + rig.baitAmount() + "</white>")
                .line("<gray>Stok Bait Bag: <aqua>x" + profile.baitAmount(bait.id()) + "</aqua></gray>")
                .line(sel ? "<green>▶ Menampilkan Bait Bag di kanan</green>" : "<yellow>Klik untuk ganti Bait</yellow>")
            : GuiItemBuilder.of(Material.BROWN_DYE)
                .name("<green><bold>Bait:</bold></green> <red>Kosong</red>")
                .line("<yellow>Klik untuk pasang Bait dari Bait Bag</yellow>");
        setButton(20, b.glint(sel).build(), e -> selectFilter(player, LockerFilter.BAIT));
    }

    private void renderReelSlot(Player player, ItemResolver r, RigBalanceEvaluator.Assessment a) {
        Reel reel = a.reel();
        boolean sel = filter == LockerFilter.REEL;
        GuiItemBuilder b = (reel != null && a.ownedReel() != null)
            ? GuiItemBuilder.of(r.resolve(reel.item()))
                .name("<aqua><bold>Reel:</bold></aqua> " + reel.displayName() + " <dark_gray>[Lv " + reel.requiredLevel() + "]</dark_gray>")
                .line("<gray>Level Gear: <aqua>Lv " + reel.requiredLevel() + "</aqua></gray>")
                .line("<gray>Durability: <white>" + fmtPct(a.ownedReel().durability(), reel.maxDurability()) + "</white></gray>")
                .line("<gray>Max Drag  : <white>" + RigBalanceEvaluator.formatKg(reel.maxDragKg()) + "</white></gray>")
                .line(sel ? "<green>▶ Menampilkan Reel Locker di kanan</green>" : "<yellow>Klik untuk lihat Reel Locker (" + profile.ownedReels().size() + ")</yellow>")
            : GuiItemBuilder.of(Material.IRON_NUGGET)
                .name("<aqua><bold>Reel:</bold></aqua> <dark_gray>Kosong</dark_gray>")
                .line("<yellow>Klik untuk memilih Reel (" + profile.ownedReels().size() + ")</yellow>");
        setButton(29, b.glint(sel).build(), e -> selectFilter(player, LockerFilter.REEL));
    }

    private void renderLineSlot(Player player, ItemResolver r, RigLoadout rig, RigBalanceEvaluator.Assessment a) {
        Line line = a.line();
        boolean sel = filter == LockerFilter.LINE;
        int ownedTypes = profile.lineStock().size();
        GuiItemBuilder b = line != null
            ? GuiItemBuilder.of(r.resolve(line.item()))
                .name("<white><bold>Line:</bold></white> " + line.displayName() + " <dark_gray>[Lv " + line.requiredLevel() + "]</dark_gray>")
                .line("<gray>Level Gear: <aqua>Lv " + line.requiredLevel() + "</aqua></gray>")
                .line("<gray>Durability: <white>" + fmtPct(rig.lineDurability(), line.maxDurability()) + "</white></gray>")
                .line("<gray>Max Load  : <white>" + RigBalanceEvaluator.formatKg(line.maxLoadKg()) + "</white></gray>")
                .line("<gray>Cadangan Locker: <aqua>" + profile.lineMeters(line.id()) + "m</aqua></gray>")
                .line(sel ? "<green>▶ Menampilkan Line Locker di kanan</green>" : "<yellow>Klik untuk ganti Line (" + ownedTypes + " jenis)</yellow>")
            : GuiItemBuilder.of(Material.STRING)
                .name("<white><bold>Line:</bold></white> <dark_gray>Kosong</dark_gray>")
                .line("<yellow>Klik untuk pasang Line (" + ownedTypes + " jenis)</yellow>");
        setButton(38, b.glint(sel).build(), e -> selectFilter(player, LockerFilter.LINE));
    }

    private void renderLockerPanel(
        Player player,
        ContentRegistry reg,
        ItemResolver r,
        RigLoadout rig,
        RigBalanceEvaluator.Assessment a
    ) {
        List<LockerEntry> entries = new ArrayList<>();
        int reqLineMeters = TackleStockHelper.requiredLineMeters(a.rod());

        switch (filter) {
            case ROD -> {
                for (OwnedRod owned : profile.ownedRods().values()) {
                    Rod def = reg.rod(owned.rodId()).orElse(null);
                    if (def == null) continue;
                    boolean active = def.id().equals(rig.rodId());
                    int rodReqMeters = TackleStockHelper.requiredLineMeters(def);
                    entries.add(new LockerEntry(
                        GuiItemBuilder.of(r.resolve(def.item()))
                            .name(def.displayName() + " <dark_gray>[Lv " + def.requiredLevel() + "]</dark_gray>" + (active ? " <green>(Terpasang)</green>" : ""))
                            .line("<gray>Level Gear: <aqua>Lv " + def.requiredLevel() + "</aqua></gray>")
                            .line("<gray>Durability: <white>" + fmtPct(owned.durability(), def.maxDurability()) + "</white></gray>")
                            .line("<gray>Max Weight: <white>" + RigBalanceEvaluator.formatKg(def.maxWeightKg()) + "</white></gray>")
                            .line("<gray>Rec. Line : <white>" + RigBalanceEvaluator.formatKg(def.recommendedLineMinKg())
                                + "–" + RigBalanceEvaluator.formatKg(def.recommendedLineMaxKg()) + "</white> <dark_gray>(" + rodReqMeters + "m)</dark_gray></gray>")
                            .line("<yellow>Klik untuk pasang ke Rig #" + rig.slot() + "</yellow>")
                            .glint(active).build(),
                        e -> { rig.setRodId(def.id()); commitRigChange(player); }
                    ));
                }
            }
            case REEL -> {
                for (OwnedReel owned : profile.ownedReels().values()) {
                    Reel def = reg.reel(owned.reelId()).orElse(null);
                    if (def == null) continue;
                    boolean active = def.id().equals(rig.reelId());
                    entries.add(new LockerEntry(
                        GuiItemBuilder.of(r.resolve(def.item()))
                            .name(def.displayName() + " <dark_gray>[Lv " + def.requiredLevel() + "]</dark_gray>" + (active ? " <green>(Terpasang)</green>" : ""))
                            .line("<gray>Level Gear: <aqua>Lv " + def.requiredLevel() + "</aqua></gray>")
                            .line("<gray>Durability: <white>" + fmtPct(owned.durability(), def.maxDurability()) + "</white></gray>")
                            .line("<gray>Max Drag  : <white>" + RigBalanceEvaluator.formatKg(def.maxDragKg()) + "</white></gray>")
                            .line("<gray>Reel Speed: <white>" + String.format("%.2fx", def.reelSpeed()) + "</white></gray>")
                            .line("<yellow>Klik untuk pasang (bebas lintas level Rod)</yellow>")
                            .glint(active).build(),
                        e -> { rig.setReelId(def.id()); commitRigChange(player); }
                    ));
                }
            }
            case LINE -> {
                for (var entry : profile.lineStock().entrySet()) {
                    int meters = entry.getValue();
                    if (meters <= 0) continue;
                    Line def = reg.line(entry.getKey()).orElse(null);
                    if (def == null) continue;
                    boolean active = def.id().equals(rig.lineId());
                    int mountsLeft = meters / reqLineMeters;
                    boolean enough = meters >= reqLineMeters;

                    GuiItemBuilder card = GuiItemBuilder.of(r.resolve(def.item()))
                        .amount(TackleStockHelper.visualStackAmount(Math.max(1, mountsLeft)))
                        .name(def.displayName() + " <aqua>(" + meters + "m)</aqua> <dark_gray>[Lv " + def.requiredLevel() + "]</dark_gray>" + (active ? " <green>(Terpasang)</green>" : ""))
                        .line("<gray>Level Gear : <aqua>Lv " + def.requiredLevel() + "</aqua></gray>")
                        .line("<gray>Max Load   : <white>" + RigBalanceEvaluator.formatKg(def.maxLoadKg()) + "</white></gray>")
                        .line("<gray>Stok Locker: <aqua>" + meters + "m</aqua> <dark_gray>/ " + TackleStockHelper.MAX_LINE_METERS + "m</dark_gray></gray>")
                        .line("<gray>Kebutuhan Rod: <white>" + reqLineMeters + "m</white> "
                            + (enough ? "<green>(" + mountsLeft + "x pasang)</green>" : "<red>(Kurang!)</red>") + "</gray>");

                    if (trashMode) {
                        int chunk = Math.min(TackleStockHelper.SPOOL_METERS, meters);
                        card.blankLine()
                            .line("<red><bold>🗑 MODE BUANG AKTIF</bold></red>")
                            .line("<yellow>Klik: Buang " + chunk + "m | Shift-Klik: Buang semua (" + meters + "m)</yellow>");
                    } else if (enough) {
                        card.blankLine()
                            .line("<yellow>Klik untuk pasang (-" + reqLineMeters + "m dari stok)</yellow>");
                    } else {
                        card.blankLine()
                            .line("<red>Sisa " + meters + "m tidak cukup untuk Rod ini (butuh " + reqLineMeters + "m).</red>")
                            .line("<gray>Beli spool baru atau buang sisa via Tong Sampah.</gray>");
                    }

                    entries.add(new LockerEntry(card.glint(active && !trashMode).build(), e -> {
                        if (trashMode) {
                            int drop = e.isShiftClick() ? meters : Math.min(TackleStockHelper.SPOOL_METERS, meters);
                            TackleStockHelper.consumeLineMeters(profile, def.id(), drop);
                            plugin.getPlayerDataCache().saveProfileAsync(profile);
                            sendMsg(player, "<gray>Membuang <white>" + drop + "m</white> </gray>" + def.displayName() + "<gray>.</gray>");
                            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.7f, 1.1f);
                            open(player);
                            return;
                        }
                        if (!enough) {
                            sendMsg(player, "<red>Sisa Line hanya <white>" + meters + "m</white>, butuh <white>"
                                + reqLineMeters + "m</white> untuk Rod ini!</red>");
                            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
                            return;
                        }
                        // Kembalikan meteran line lama jika belum terpakai (durability >= 95%) agar tidak rugi misclick
                        if (rig.lineId() != null) {
                            Line prev = reg.line(rig.lineId()).orElse(null);
                            if (prev != null && RigBalanceEvaluator.pct(rig.lineDurability(), prev.maxDurability()) >= 95.0) {
                                TackleStockHelper.addLineMeters(profile, prev.id(), reqLineMeters);
                            }
                        }
                        if (!TackleStockHelper.consumeLineMeters(profile, def.id(), reqLineMeters)) {
                            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
                            return;
                        }
                        rig.setLine(def.id(), def.maxDurability());
                        commitRigChange(player);
                    }));
                }
            }
            case HOOK_LURE -> {
                for (var entry : profile.hookLureStock().entrySet()) {
                    int stock = entry.getValue();
                    if (stock <= 0) continue;
                    HookLure def = reg.hookLure(entry.getKey()).orElse(null);
                    if (def == null) continue;
                    boolean active = def.id().equals(rig.hookOrLureId());

                    GuiItemBuilder card = GuiItemBuilder.of(r.resolve(def.item()))
                        .amount(TackleStockHelper.visualStackAmount(stock))
                        .name(def.displayName() + " <white>x" + stock + "</white> <dark_gray>[Lv " + def.requiredLevel() + "]</dark_gray>" + (active ? " <green>(Terpasang)</green>" : ""))
                        .line("<gray>Level Gear: <aqua>Lv " + def.requiredLevel() + "</aqua></gray>")
                        .line("<gray>Tipe  : <white>" + (def.isLure() ? "Lure (Tanpa Bait)" : "Standard Hook") + "</white></gray>")
                        .line("<gray>Target: <white>" + RigBalanceEvaluator.formatKg(def.minFishWeightKg())
                            + "–" + RigBalanceEvaluator.formatKg(def.maxFishWeightKg()) + "</white></gray>")
                        .line("<gray>Stok  : <aqua>x" + stock + "</aqua> <dark_gray>/ " + TackleStockHelper.MAX_HOOK_LURE_STOCK + "</dark_gray></gray>");

                    if (trashMode) {
                        card.blankLine()
                            .line("<red><bold>🗑 MODE BUANG AKTIF</bold></red>")
                            .line("<yellow>Klik: Buang 1 | Shift-Klik: Buang semua (x" + stock + ")</yellow>");
                    } else {
                        card.blankLine()
                            .line("<yellow>Klik untuk pasang (-1 dari stok)</yellow>");
                    }

                    entries.add(new LockerEntry(card.glint(active && !trashMode).build(), e -> {
                        if (trashMode) {
                            int drop = e.isShiftClick() ? stock : 1;
                            TackleStockHelper.consumeHookLure(profile, def.id(), drop);
                            plugin.getPlayerDataCache().saveProfileAsync(profile);
                            sendMsg(player, "<gray>Membuang <white>" + drop + "x</white> </gray>" + def.displayName() + "<gray>.</gray>");
                            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.7f, 1.1f);
                            open(player);
                            return;
                        }
                        if (!TackleStockHelper.consumeHookLure(profile, def.id(), 1)) {
                            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
                            return;
                        }
                        // Kembalikan Hook lama (selalu) atau Lure lama (jika durability >= 95%) ke Locker
                        if (rig.hookOrLureId() != null) {
                            HookLure prev = reg.hookLure(rig.hookOrLureId()).orElse(null);
                            if (prev != null && (!prev.hasDurability()
                                || RigBalanceEvaluator.pct(rig.hookOrLureDurability(), prev.maxDurability()) >= 95.0)) {
                                TackleStockHelper.addHookLure(profile, prev.id(), 1);
                            }
                        }
                        rig.setHookOrLure(def.id(), def.hasDurability() ? def.maxDurability() : 100.0);
                        commitRigChange(player);
                    }));
                }
            }
            case BAIT -> {
                for (var entry : profile.baitBag().entrySet()) {
                    int bagStock = entry.getValue();
                    if (bagStock <= 0) continue;
                    Bait def = reg.bait(entry.getKey()).orElse(null);
                    if (def == null) continue;
                    boolean active = def.id().equals(rig.baitId());

                    GuiItemBuilder card = GuiItemBuilder.of(r.resolve(def.item()))
                        .amount(TackleStockHelper.visualStackAmount(bagStock))
                        .name(def.displayName() + " <white>x" + bagStock + "</white>" + (active ? " <green>(Terpasang)</green>" : ""))
                        .line("<gray>Lure Speed  : <white>" + String.format("%.2fx", def.lureSpeedBonus()) + "</white></gray>")
                        .line("<gray>Stok Bait Bag: <aqua>x" + bagStock + "</aqua></gray>");

                    if (trashMode) {
                        int chunk = Math.min(16, bagStock);
                        card.blankLine()
                            .line("<red><bold>🗑 MODE BUANG AKTIF</bold></red>")
                            .line("<yellow>Klik: Buang x" + chunk + " | Shift-Klik: Buang semua (x" + bagStock + ")</yellow>");
                    } else {
                        card.blankLine()
                            .line("<yellow>Klik untuk muat dari Bait Bag (maks x16)</yellow>");
                    }

                    entries.add(new LockerEntry(card.glint(active && !trashMode).build(), e -> {
                        if (trashMode) {
                            int drop = e.isShiftClick() ? bagStock : Math.min(16, bagStock);
                            profile.setBaitAmount(def.id(), bagStock - drop);
                            profile.markDirty();
                            plugin.getPlayerDataCache().saveProfileAsync(profile);
                            sendMsg(player, "<gray>Membuang <white>" + drop + "x</white> </gray>" + def.displayName() + "<gray> dari Bait Bag.</gray>");
                            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.7f, 1.1f);
                            open(player);
                            return;
                        }
                        int loaded = plugin.getBaitBagService().equipBaitFromBag(
                            profile, rig, def.id(), BaitBagService.DEFAULT_RIG_STACK
                        );
                        if (loaded > 0) {
                            commitRigChange(player);
                        } else {
                            sendMsg(player, "<yellow>Umpan ini sudah terisi penuh di Rig #" + rig.slot() + ".</yellow>");
                            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                        }
                    }));
                }
            }
        }

        if (entries.isEmpty()) {
            String label = switch (filter) {
                case ROD -> "Rod";
                case REEL -> "Reel";
                case LINE -> "Line";
                case HOOK_LURE -> "Hook / Lure";
                case BAIT -> "Bait";
            };
            setItem(LOCKER_SLOTS[0], GuiItemBuilder.of(Material.BARRIER)
                .name("<gray><bold>Stok " + label + " Kosong</bold></gray>")
                .line("<dark_gray>Kamu belum memiliki stok " + label + " di Locker.</dark_gray>")
                .line("<yellow>Beli terlebih dahulu di NPC Tackle & Repair!</yellow>")
                .build());
        } else {
            int totalPages = Math.max(1, (int) Math.ceil((double) entries.size() / LOCKER_SLOTS.length));
            if (lockerPage >= totalPages) lockerPage = totalPages - 1;
            int start = lockerPage * LOCKER_SLOTS.length;
            int end = Math.min(entries.size(), start + LOCKER_SLOTS.length);
            for (int i = start; i < end; i++) {
                LockerEntry re = entries.get(i);
                setButton(LOCKER_SLOTS[i - start], re.item(), re.action());
            }

            if (lockerPage > 0) {
                setButton(49, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.ARROW_PREV))
                    .name("<aqua>◀ Halaman Sebelumnya</aqua>").build(),
                    e -> { lockerPage--; open(player); });
            }
            if (lockerPage + 1 < totalPages) {
                setButton(53, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.ARROW_NEXT))
                    .name("<aqua>Halaman Berikutnya ▶</aqua>").build(),
                    e -> { lockerPage++; open(player); });
            }
        }
    }

    private record LockerEntry(org.bukkit.inventory.ItemStack item, Consumer<InventoryClickEvent> action) {}

    private void selectFilter(Player player, LockerFilter next) {
        this.filter = next;
        this.lockerPage = 0;
        if (next == LockerFilter.ROD || next == LockerFilter.REEL) {
            this.trashMode = false;
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
        open(player);
    }

    private void commitRigChange(Player player) {
        profile.markDirty();
        plugin.getRigItemService().refreshEquippedRod(player, profile);
        plugin.getPlayerDataCache().saveProfileAsync(profile);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.9f, 1.25f);
        open(player);
    }

    private void sendMsg(Player player, String body) {
        Messages msg = plugin.getConfigManager().messages();
        player.sendMessage(msg.parse(msg.raw("prefix", "") + body));
    }

    private static String fmtPct(double cur, double max) {
        return String.format("%.0f%%", RigBalanceEvaluator.pct(cur, max));
    }
}
