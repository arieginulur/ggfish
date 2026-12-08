package id.gukgukcraft.ggfish.ui.npc;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.api.event.GGFishRepairEvent;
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
import id.gukgukcraft.ggfish.hook.economy.EconomyProvider;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import id.gukgukcraft.ggfish.mechanics.rig.RigBalanceEvaluator;
import id.gukgukcraft.ggfish.mechanics.storage.BaitBagTier;
import id.gukgukcraft.ggfish.mechanics.storage.FishNetTier;
import id.gukgukcraft.ggfish.mechanics.storage.TackleStockHelper;
import id.gukgukcraft.ggfish.ui.CustomGuiSupport;
import id.gukgukcraft.ggfish.ui.CustomGuiSupport.SuiteTab;
import id.gukgukcraft.ggfish.ui.GuiItemBuilder;
import id.gukgukcraft.ggfish.ui.MenuHolder;
import id.gukgukcraft.ggfish.ui.UiIcons;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/**
 * NPC Tackle &amp; Repair GUI bergaya <b>Fishing Planet</b> (54 slot, ramah 1-tap Java &amp; Bedrock):
 * <ul>
 *     <li><b>Row 0 (0..8):</b> 8 Tab Kategori terpisah ({@code RODS, REELS, LINES, HOOKS, LURES, BAITS, EQUIPMENT, SERVICES}) + {@code SORTIR}</li>
 *     <li><b>Rows 1..4 (9..44):</b> Katalog penuh 9×4 (36 item/halaman + Pagination siap Batch 2!)</li>
 *     <li><b>Row 5 (45..53):</b> Prev, Saldo &amp; Level, Filter (Semua / Terbuka Saja), Tutup, Next</li>
 * </ul>
 */
public final class TackleShopGui extends MenuHolder {

    public enum Tab {
        RODS("Rods", new ItemRef("itemsadder:ggfish:rod_bamboo", Material.FISHING_ROD), "Alat Pancing permanen & Soulbound (Sell-Back 50%)"),
        REELS("Reels", new ItemRef("itemsadder:ggfish:reel_3000", Material.COMPASS), "Reel permanen lintas-level (Sell-Back 50%)"),
        LINES("Lines", new ItemRef("itemsadder:ggfish:line_fluoro15", Material.STRING), "Senar Spool 100m (maks 500m/jenis)"),
        HOOKS("Hooks", new ItemRef("itemsadder:ggfish:hook_1_0", Material.TRIPWIRE_HOOK), "Standard Hook wajib Bait (maks 64/jenis)"),
        LURES("Lures", new ItemRef("itemsadder:ggfish:lure_spinner", Material.PRISMARINE_SHARD), "Lure predator tanpa Bait (maks 64/jenis)"),
        BAITS("Baits", new ItemRef("itemsadder:ggfish:bait_worm", Material.COD), "Umpan masuk Bait Bag sesuai Tier"),
        EQUIPMENT("Equipment", UiIcons.BAITBAG, "Upgrade Fish Net, Bait Bag, & Slot Preset Rig"),
        SERVICES("Services", UiIcons.SETTINGS, "Repair durability Rod & Reel ke 100%");

        private final String label;
        private final ItemRef icon;
        private final String subtitle;

        Tab(String label, ItemRef icon, String subtitle) {
            this.label = label;
            this.icon = icon;
            this.subtitle = subtitle;
        }

        public String label() { return label; }
        public ItemRef icon() { return icon; }
        public String subtitle() { return subtitle; }
    }

    public enum SortMode {
        LEVEL_ASC("Level: Terendah"),
        LEVEL_DESC("Level: Tertinggi"),
        PRICE_ASC("Harga: Termurah"),
        PRICE_DESC("Harga: Termahal");

        private final String label;

        SortMode(String label) {
            this.label = label;
        }

        public String label() { return label; }

        public SortMode next() {
            SortMode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }
    }

    private record ShopEntry(ItemStack item, Consumer<InventoryClickEvent> onClick) {}

    private static final int ITEMS_PER_PAGE = 36; // Slots 9..44 (9x4 penuh!)

    private final GGFish plugin;
    private final PlayerProfile profile;
    private final boolean customOverlay;
    private Tab tab;
    private SortMode sortMode = SortMode.LEVEL_ASC;
    private boolean unlockedOnly = false;
    private int page = 0;
    private String pendingSellKey;

    public TackleShopGui(GGFish plugin, Player player, PlayerProfile profile) {
        this(plugin, player, profile, Tab.RODS);
    }

    private TackleShopGui(GGFish plugin, Player player, PlayerProfile profile, Tab tab) {
        super(6, CustomGuiSupport.resolveTitle(plugin, player, SuiteTab.NPC_TACKLE));
        this.plugin = plugin;
        this.profile = profile;
        this.customOverlay = CustomGuiSupport.hasOverlay(plugin, player, SuiteTab.NPC_TACKLE);
        this.tab = tab;
    }

    @Override
    protected void render(Player player) {
        EconomyProvider econ = plugin.getHookManager().economy();
        ItemResolver r = plugin.getHookManager().items();

        // Row 0, Slots 0..7: 8 Category Tabs (Fishing Planet Header Bar!)
        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            Tab t = tabs[i];
            boolean active = (t == tab);
            String title = (active ? "<green><bold>▶ " : "<gray>") + t.label() + (active ? "</bold></green>" : "</gray>");
            setButton(i, GuiItemBuilder.of(r.resolve(t.icon()))
                .name(title)
                .line("<gray>" + t.subtitle() + "</gray>")
                .glint(active)
                .build(),
                e -> switchTab(player, t));
        }

        // Row 0, Slot 8: Sort Dropdown (persis Fishing Planet "Level: lowest first")
        setButton(8, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.SORT))
            .name("<yellow><bold>Sortir:</bold></yellow> <white>" + sortMode.label() + "</white>")
            .line("<gray>Urutkan katalog berdasarkan level atau harga.</gray>")
            .blankLine()
            .line("<yellow>▶ Klik untuk ganti urutan</yellow>")
            .build(),
            e -> {
                sortMode = sortMode.next();
                page = 0;
                pendingSellKey = null;
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                open(player);
            });

        // Rows 1..4 (Slots 9..44): Catalog Grid atau Equipment / Services Panel
        int totalPages = 1;
        if (tab == Tab.EQUIPMENT) {
            renderEquipmentTab(player, econ);
        } else if (tab == Tab.SERVICES) {
            renderServicesTab(player, econ);
        } else {
            List<ShopEntry> entries = buildCatalogEntries(player, econ);
            totalPages = Math.max(1, (int) Math.ceil((double) entries.size() / ITEMS_PER_PAGE));
            if (page >= totalPages) page = totalPages - 1;

            if (entries.isEmpty()) {
                setItem(22, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.LOCK))
                    .name("<gray>Tidak Ada Barang Ditampilkan</gray>")
                    .line(unlockedOnly
                        ? "<dark_gray>Belum ada item terbuka untuk levelmu pada kategori ini.</dark_gray>"
                        : "<dark_gray>Kategori ini belum memiliki item di config.</dark_gray>")
                    .line(unlockedOnly ? "<yellow>Matikan filter 'Terbuka Saja' di bawah untuk melihat semua.</yellow>" : "")
                    .build());
            } else {
                int start = page * ITEMS_PER_PAGE;
                int end = Math.min(entries.size(), start + ITEMS_PER_PAGE);
                for (int i = start; i < end; i++) {
                    ShopEntry entry = entries.get(i);
                    setButton(9 + (i - start), entry.item(), entry.onClick());
                }
            }
        }

        // Row 5 Footer: Prev (45), Balance (47), Unlocked Filter (49), Close (51), Next (53)
        if (page > 0) {
            setButton(45, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.ARROW_PREV))
                .name("<aqua>◀ Halaman Sebelumnya</aqua>")
                .line("<gray>Halaman " + page + " / " + totalPages + "</gray>")
                .build(),
                e -> {
                    page--;
                    pendingSellKey = null;
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.15f);
                    open(player);
                });
        }

        setItem(47, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.CLAIM))
            .name("<gold><bold>Saldo Kamu</bold></gold>")
            .line(econ.isAvailable()
                ? "<white>" + econ.format(econ.balance(player)) + "</white>"
                : "<yellow>Vault belum aktif di server</yellow>")
            .line("<gray>Fishing Level: <green>Lv " + profile.fishingLevel() + "</green></gray>")
            .line("<dark_gray>Kategori: " + tab.label() + " (Hal " + (page + 1) + "/" + totalPages + ")</dark_gray>")
            .build());

        setButton(49, GuiItemBuilder.of(UiIcons.resolve(r, unlockedOnly ? UiIcons.TOGGLE_ON : UiIcons.TOGGLE_OFF))
            .name("<aqua><bold>Filter:</bold></aqua> " + (unlockedOnly ? "<green>Terbuka Saja</green>" : "<white>Tampilkan Semua</white>"))
            .line("<gray>Sembunyikan item yang masih terkunci level.</gray>")
            .blankLine()
            .line("<yellow>▶ Klik untuk toggle</yellow>")
            .build(),
            e -> {
                unlockedOnly = !unlockedOnly;
                page = 0;
                pendingSellKey = null;
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                open(player);
            });

        setButton(51, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.CLOSE))
            .name("<red><bold>Tutup</bold></red>")
            .build(),
            e -> player.closeInventory());

        if (page + 1 < totalPages) {
            setButton(53, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.ARROW_NEXT))
                .name("<aqua>Halaman Berikutnya ▶</aqua>")
                .line("<gray>Halaman " + (page + 2) + " / " + totalPages + "</gray>")
                .build(),
                e -> {
                    page++;
                    pendingSellKey = null;
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.15f);
                    open(player);
                });
        }

        if (!customOverlay) {
            fillBackground(Material.BLACK_STAINED_GLASS_PANE);
        }
    }

    // ------------------------------------------------------------------ Catalog Builders

    private List<ShopEntry> buildCatalogEntries(Player player, EconomyProvider econ) {
        ContentRegistry reg = plugin.getConfigManager().registry();
        return switch (tab) {
            case RODS -> buildRodEntries(player, reg, econ);
            case REELS -> buildReelEntries(player, reg, econ);
            case LINES -> buildLineEntries(player, reg, econ);
            case HOOKS -> buildHookLureEntries(player, reg, econ, false);
            case LURES -> buildHookLureEntries(player, reg, econ, true);
            case BAITS -> buildBaitEntries(player, reg, econ);
            case EQUIPMENT, SERVICES -> List.of();
        };
    }

    private List<ShopEntry> buildRodEntries(Player player, ContentRegistry reg, EconomyProvider econ) {
        ItemResolver resolver = plugin.getHookManager().items();
        List<Rod> rods = new ArrayList<>(reg.rods().values());
        if (unlockedOnly) {
            rods.removeIf(rod -> !profile.ownsRod(rod.id()) && profile.fishingLevel() < rod.requiredLevel());
        }
        rods.sort(comparatorFor(Rod::requiredLevel, Rod::price));

        List<ShopEntry> out = new ArrayList<>(rods.size());
        for (Rod rod : rods) {
            OwnedRod ownedRod = profile.rod(rod.id()).orElse(null);
            boolean owned = ownedRod != null;
            boolean lvlOk = profile.fishingLevel() >= rod.requiredLevel();
            boolean locked = !owned && !lvlOk;
            String sellKey = "rod:" + rod.id();
            boolean confirming = sellKey.equals(pendingSellKey);
            double durRatio = owned ? (ownedRod.durability() / Math.max(1.0, rod.maxDurability())) : 1.0;
            double refund = TackleStockHelper.sellBackPrice(rod.price(), durRatio);
            int reqMeters = TackleStockHelper.requiredLineMeters(rod);

            GuiItemBuilder b = GuiItemBuilder.of(locked ? UiIcons.resolve(resolver, UiIcons.LOCK) : resolver.resolve(rod.item()))
                .name(locked
                    ? "<dark_gray>🔒 </dark_gray>" + rod.displayName() + " <red>(Lv " + rod.requiredLevel() + ")</red>"
                    : rod.displayName() + (owned ? " <green>(Dimiliki)</green>" : ""))
                .line("<gray>Level Gear    : " + (lvlOk ? "<green>" : "<red>") + "Lv " + rod.requiredLevel() + (lvlOk ? "</green>" : "</red>") + "</gray>")
                .line("<gray>Max Weight    : <white>" + RigBalanceEvaluator.formatKg(rod.maxWeightKg()) + "</white></gray>")
                .line("<gray>Rec. Line     : <white>" + RigBalanceEvaluator.formatKg(rod.recommendedLineMinKg())
                    + "–" + RigBalanceEvaluator.formatKg(rod.recommendedLineMaxKg()) + "</white> <dark_gray>(" + reqMeters + "m/pasang)</dark_gray></gray>")
                .line("<gray>Affinity      : <aqua>" + rod.zoneAffinity() + "</aqua> <dark_gray>|</dark_gray> <gray>Luck:</gray> <aqua>+" + String.format("%.0f", rod.baseLuck()) + "</aqua></gray>")
                .line("<gray>Harga Beli    : <gold>" + econ.format(rod.price()) + "</gold></gray>")
                .blankLine();

            if (owned) {
                b.line("<gray>Jual Kembali (50%): <gold>" + econ.format(refund) + "</gold></gray>");
                b.line(confirming
                    ? "<red><bold>⚠ KLIK SEKALI LAGI UNTUK JUAL ROD INI!</bold></red>"
                    : "<yellow>Klik untuk jual kembali (+50%)</yellow>");
            } else if (locked) {
                int need = rod.requiredLevel() - profile.fishingLevel();
                b.line("<red>✖ Terkunci — Butuh Fishing Lv " + rod.requiredLevel() + " (kurang " + need + " Lv)</red>");
            } else {
                b.line("<yellow>▶ Klik untuk beli permanen (1×)</yellow>");
            }

            out.add(new ShopEntry(b.glint(owned).build(), e -> {
                if (!owned) {
                    pendingSellKey = null;
                    if (!lvlOk) {
                        sendMsg(player, "<red>Terkunci! Butuh <yellow>Fishing Lv " + rod.requiredLevel() + "</yellow> untuk membeli Rod ini.</red>");
                        failSound(player);
                        return;
                    }
                    if (!charge(player, econ, rod.price())) return;
                    profile.putRod(new OwnedRod(rod.id(), rod.maxDurability(), 0));
                    profile.markDirty();
                    plugin.getPlayerDataCache().saveProfileAsync(profile);
                    sendMsg(player, "<green>Berhasil membeli Rod </green>" + rod.displayName() + "<green>!</green>");
                    okSound(player);
                    open(player);
                    return;
                }
                if (!confirming) {
                    pendingSellKey = sellKey;
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.9f, 0.9f);
                    open(player);
                    return;
                }
                pendingSellKey = null;
                if (refund > 0.0 && !econ.isAvailable()) {
                    sendMsg(player, "<yellow>Plugin ekonomi (Vault) belum aktif di server.</yellow>");
                    failSound(player);
                    return;
                }
                if (plugin.getMinigameManager() != null) {
                    plugin.getMinigameManager().cancelSession(player.getUniqueId(), true);
                }
                if (!profile.removeRod(rod.id())) {
                    failSound(player);
                    return;
                }
                if (refund > 0.0) econ.deposit(player, refund);
                if (profile.activeRig().rodId() == null) {
                    plugin.getRigItemService().unequipRod(player);
                } else {
                    plugin.getRigItemService().refreshEquippedRod(player, profile);
                }
                plugin.getPlayerDataCache().saveProfileAsync(profile);
                sendMsg(player, "<gold>Berhasil menjual kembali Rod </gold>" + rod.displayName()
                    + " <gold>seharga <white>" + econ.format(refund) + "</white>.</gold>");
                okSound(player);
                open(player);
            }));
        }
        return out;
    }

    private List<ShopEntry> buildReelEntries(Player player, ContentRegistry reg, EconomyProvider econ) {
        ItemResolver resolver = plugin.getHookManager().items();
        List<Reel> reels = new ArrayList<>(reg.reels().values());
        if (unlockedOnly) {
            reels.removeIf(reel -> !profile.ownsReel(reel.id()) && profile.fishingLevel() < reel.requiredLevel());
        }
        reels.sort(comparatorFor(Reel::requiredLevel, Reel::price));

        List<ShopEntry> out = new ArrayList<>(reels.size());
        for (Reel reel : reels) {
            OwnedReel ownedReel = profile.reel(reel.id()).orElse(null);
            boolean owned = ownedReel != null;
            boolean lvlOk = profile.fishingLevel() >= reel.requiredLevel();
            boolean locked = !owned && !lvlOk;
            String sellKey = "reel:" + reel.id();
            boolean confirming = sellKey.equals(pendingSellKey);
            double durRatio = owned ? (ownedReel.durability() / Math.max(1.0, reel.maxDurability())) : 1.0;
            double refund = TackleStockHelper.sellBackPrice(reel.price(), durRatio);

            GuiItemBuilder b = GuiItemBuilder.of(locked ? UiIcons.resolve(resolver, UiIcons.LOCK) : resolver.resolve(reel.item()))
                .name(locked
                    ? "<dark_gray>🔒 </dark_gray>" + reel.displayName() + " <red>(Lv " + reel.requiredLevel() + ")</red>"
                    : reel.displayName() + (owned ? " <green>(Dimiliki)</green>" : ""))
                .line("<gray>Level Gear  : " + (lvlOk ? "<green>" : "<red>") + "Lv " + reel.requiredLevel() + (lvlOk ? "</green>" : "</red>") + "</gray>")
                .line("<gray>Max Drag    : <white>" + RigBalanceEvaluator.formatKg(reel.maxDragKg()) + "</white></gray>")
                .line("<gray>Reel Speed  : <white>" + String.format("%.2fx", reel.reelSpeed()) + "</white> <dark_gray>|</dark_gray> <gray>Resilience:</gray> <white>" + String.format("%.2fx", reel.resilience()) + "</white></gray>")
                .line("<gray>Harga Beli  : <gold>" + econ.format(reel.price()) + "</gold></gray>")
                .blankLine();

            if (owned) {
                b.line("<gray>Jual Kembali (50%): <gold>" + econ.format(refund) + "</gold></gray>");
                b.line(confirming
                    ? "<red><bold>⚠ KLIK SEKALI LAGI UNTUK JUAL REEL INI!</bold></red>"
                    : "<yellow>Klik untuk jual kembali (+50%)</yellow>");
            } else if (locked) {
                int need = reel.requiredLevel() - profile.fishingLevel();
                b.line("<red>✖ Terkunci — Butuh Fishing Lv " + reel.requiredLevel() + " (kurang " + need + " Lv)</red>");
            } else {
                b.line("<yellow>▶ Klik untuk beli permanen (1×)</yellow>");
            }

            out.add(new ShopEntry(b.glint(owned).build(), e -> {
                if (!owned) {
                    pendingSellKey = null;
                    if (!lvlOk) {
                        sendMsg(player, "<red>Terkunci! Butuh <yellow>Fishing Lv " + reel.requiredLevel() + "</yellow> untuk membeli Reel ini.</red>");
                        failSound(player);
                        return;
                    }
                    if (!charge(player, econ, reel.price())) return;
                    profile.putReel(new OwnedReel(reel.id(), reel.maxDurability()));
                    profile.markDirty();
                    plugin.getPlayerDataCache().saveProfileAsync(profile);
                    sendMsg(player, "<green>Berhasil membeli Reel </green>" + reel.displayName() + "<green>!</green>");
                    okSound(player);
                    open(player);
                    return;
                }
                if (!confirming) {
                    pendingSellKey = sellKey;
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.9f, 0.9f);
                    open(player);
                    return;
                }
                pendingSellKey = null;
                if (refund > 0.0 && !econ.isAvailable()) {
                    sendMsg(player, "<yellow>Plugin ekonomi (Vault) belum aktif di server.</yellow>");
                    failSound(player);
                    return;
                }
                if (plugin.getMinigameManager() != null) {
                    plugin.getMinigameManager().cancelSession(player.getUniqueId(), true);
                }
                if (!profile.removeReel(reel.id())) {
                    failSound(player);
                    return;
                }
                if (refund > 0.0) econ.deposit(player, refund);
                plugin.getRigItemService().refreshEquippedRod(player, profile);
                plugin.getPlayerDataCache().saveProfileAsync(profile);
                sendMsg(player, "<gold>Berhasil menjual kembali Reel </gold>" + reel.displayName()
                    + " <gold>seharga <white>" + econ.format(refund) + "</white>.</gold>");
                okSound(player);
                open(player);
            }));
        }
        return out;
    }

    private List<ShopEntry> buildLineEntries(Player player, ContentRegistry reg, EconomyProvider econ) {
        ItemResolver resolver = plugin.getHookManager().items();
        List<Line> lines = new ArrayList<>(reg.lines().values());
        if (unlockedOnly) {
            lines.removeIf(l -> profile.fishingLevel() < l.requiredLevel());
        }
        lines.sort(comparatorFor(Line::requiredLevel, Line::price));

        List<ShopEntry> out = new ArrayList<>(lines.size());
        for (Line line : lines) {
            int ownedMeters = profile.lineMeters(line.id());
            boolean lvlOk = profile.fishingLevel() >= line.requiredLevel();
            boolean full = ownedMeters >= TackleStockHelper.MAX_LINE_METERS;
            int spoolsOwned = ownedMeters / TackleStockHelper.SPOOL_METERS;

            GuiItemBuilder card = GuiItemBuilder.of(lvlOk ? resolver.resolve(line.item()) : UiIcons.resolve(resolver, UiIcons.LOCK))
                .amount(lvlOk ? TackleStockHelper.visualStackAmount(Math.max(1, spoolsOwned)) : 1)
                .name(lvlOk
                    ? line.displayName() + " <aqua>(100m Spool)</aqua>"
                    : "<dark_gray>🔒 </dark_gray>" + line.displayName() + " <red>(Lv " + line.requiredLevel() + ")</red>")
                .line("<gray>Level Gear : " + (lvlOk ? "<green>" : "<red>") + "Lv " + line.requiredLevel() + (lvlOk ? "</green>" : "</red>") + "</gray>")
                .line("<gray>Max Load   : <white>" + RigBalanceEvaluator.formatKg(line.maxLoadKg()) + "</white> <dark_gray>|</dark_gray> <gray>Tol:</gray> <white>" + String.format("%.2fx", line.tensionTolerance()) + "</white></gray>")
                .line("<gray>Stok Locker: " + (full ? "<red>" : "<aqua>") + ownedMeters + "m / "
                    + TackleStockHelper.MAX_LINE_METERS + "m" + (full ? "</red>" : "</aqua>") + "</gray>")
                .line("<gray>Harga Spool: <gold>" + econ.format(line.price()) + "</gold> <dark_gray>(100m)</dark_gray></gray>")
                .blankLine()
                .line(!lvlOk
                    ? "<red>✖ Terkunci — Butuh Fishing Lv " + line.requiredLevel() + " (kurang " + (line.requiredLevel() - profile.fishingLevel()) + " Lv)</red>"
                    : (full
                        ? "<red>Stok Line sudah maksimal (500m)!</red>"
                        : "<yellow>Klik: Beli 1 Spool (+100m) | Shift-Klik: Isi Penuh</yellow>"));

            out.add(new ShopEntry(card.build(), e -> {
                if (!lvlOk) {
                    sendMsg(player, "<red>Terkunci! Butuh <yellow>Fishing Lv " + line.requiredLevel() + "</yellow> untuk membeli Line ini.</red>");
                    failSound(player);
                    return;
                }
                int space = TackleStockHelper.MAX_LINE_METERS - profile.lineMeters(line.id());
                if (space <= 0) {
                    sendMsg(player, "<red>Stok Line ini sudah penuh (<white>" + TackleStockHelper.MAX_LINE_METERS + "m</white>)!</red>");
                    failSound(player);
                    return;
                }
                int maxSpoolsThatFit = Math.max(1, space / TackleStockHelper.SPOOL_METERS);
                int spoolsToBuy = e.isShiftClick() ? maxSpoolsThatFit : 1;
                int metersToAdd = Math.min(space, spoolsToBuy * TackleStockHelper.SPOOL_METERS);
                double cost = Math.round(line.price() * ((double) metersToAdd / TackleStockHelper.SPOOL_METERS) * 100.0) / 100.0;

                if (!charge(player, econ, cost)) return;
                int added = TackleStockHelper.addLineMeters(profile, line.id(), metersToAdd);
                plugin.getPlayerDataCache().saveProfileAsync(profile);
                sendMsg(player, "<green>Membeli <white>+" + added + "m</white> </green>" + line.displayName()
                    + " <green>ke Line Locker (<aqua>" + profile.lineMeters(line.id()) + "m</aqua>).</green>");
                okSound(player);
                open(player);
            }));
        }
        return out;
    }

    private List<ShopEntry> buildHookLureEntries(Player player, ContentRegistry reg, EconomyProvider econ, boolean luresOnly) {
        ItemResolver resolver = plugin.getHookManager().items();
        List<HookLure> items = new ArrayList<>();
        for (HookLure hl : reg.hooksLures().values()) {
            if (hl.isLure() != luresOnly) continue;
            if (unlockedOnly && profile.fishingLevel() < hl.requiredLevel()) continue;
            items.add(hl);
        }
        items.sort(comparatorFor(HookLure::requiredLevel, HookLure::price));

        List<ShopEntry> out = new ArrayList<>(items.size());
        for (HookLure hook : items) {
            int ownedQty = profile.hookLureAmount(hook.id());
            boolean lvlOk = profile.fishingLevel() >= hook.requiredLevel();
            boolean full = ownedQty >= TackleStockHelper.MAX_HOOK_LURE_STOCK;

            GuiItemBuilder card = GuiItemBuilder.of(lvlOk ? resolver.resolve(hook.item()) : UiIcons.resolve(resolver, UiIcons.LOCK))
                .amount(lvlOk ? TackleStockHelper.visualStackAmount(Math.max(1, ownedQty)) : 1)
                .name(lvlOk
                    ? hook.displayName() + (ownedQty > 0 ? " <white>(x" + ownedQty + ")</white>" : "")
                    : "<dark_gray>🔒 </dark_gray>" + hook.displayName() + " <red>(Lv " + hook.requiredLevel() + ")</red>")
                .line("<gray>Level Gear: " + (lvlOk ? "<green>" : "<red>") + "Lv " + hook.requiredLevel() + (lvlOk ? "</green>" : "</red>") + "</gray>")
                .line("<gray>Tipe      : <white>" + (hook.isLure() ? "Lure (Tanpa Bait)" : "Standard Hook (Wajib Bait)") + "</white></gray>")
                .line("<gray>Target    : <white>" + RigBalanceEvaluator.formatKg(hook.minFishWeightKg())
                    + "–" + RigBalanceEvaluator.formatKg(hook.maxFishWeightKg()) + "</white></gray>")
                .line("<gray>Luck / Spd: <aqua>+" + String.format("%.0f", hook.luck()) + "</aqua> <dark_gray>|</dark_gray> <yellow>" + String.format("%.2fx", hook.lureSpeed()) + "</yellow></gray>")
                .line("<gray>Stok      : " + (full ? "<red>" : "<aqua>") + ownedQty + " / "
                    + TackleStockHelper.MAX_HOOK_LURE_STOCK + (full ? "</red>" : "</aqua>") + "</gray>")
                .line("<gray>Harga x1  : <gold>" + econ.format(hook.price()) + "</gold></gray>")
                .blankLine()
                .line(!lvlOk
                    ? "<red>✖ Terkunci — Butuh Fishing Lv " + hook.requiredLevel() + " (kurang " + (hook.requiredLevel() - profile.fishingLevel()) + " Lv)</red>"
                    : (full
                        ? "<red>Stok sudah maksimal (64 / 1 stack)!</red>"
                        : "<yellow>Klik Kiri: Beli x1 | Klik Kanan/Shift: Beli x5</yellow>"));

            out.add(new ShopEntry(card.build(), e -> {
                if (!lvlOk) {
                    sendMsg(player, "<red>Terkunci! Butuh <yellow>Fishing Lv " + hook.requiredLevel() + "</yellow> untuk membeli "
                        + (luresOnly ? "Lure" : "Hook") + " ini.</red>");
                    failSound(player);
                    return;
                }
                int space = TackleStockHelper.MAX_HOOK_LURE_STOCK - profile.hookLureAmount(hook.id());
                if (space <= 0) {
                    sendMsg(player, "<red>Stok sudah penuh (<white>" + TackleStockHelper.MAX_HOOK_LURE_STOCK + "/64</white>)!</red>");
                    failSound(player);
                    return;
                }
                int want = (e.isShiftClick() || e.isRightClick()) ? 5 : 1;
                int qty = Math.min(space, want);
                double cost = Math.round(hook.price() * qty * 100.0) / 100.0;

                if (!charge(player, econ, cost)) return;
                int added = TackleStockHelper.addHookLure(profile, hook.id(), qty);
                plugin.getPlayerDataCache().saveProfileAsync(profile);
                sendMsg(player, "<green>Membeli <white>" + added + "x</white> </green>" + hook.displayName()
                    + " <green>ke Locker (<aqua>x" + profile.hookLureAmount(hook.id()) + "</aqua>).</green>");
                okSound(player);
                open(player);
            }));
        }
        return out;
    }

    private List<ShopEntry> buildBaitEntries(Player player, ContentRegistry reg, EconomyProvider econ) {
        ItemResolver resolver = plugin.getHookManager().items();
        BaitBagTier bagTier = BaitBagTier.ofLevel(profile.baitBagLevel());
        List<Bait> baits = new ArrayList<>(reg.baits().values());
        if (unlockedOnly) {
            baits.removeIf(b -> profile.fishingLevel() < b.requiredLevel());
        }
        baits.sort(comparatorFor(Bait::requiredLevel, Bait::price));

        int packSize = 16;
        List<ShopEntry> out = new ArrayList<>(baits.size());
        for (Bait bait : baits) {
            int ownedQty = profile.baitAmount(bait.id());
            boolean lvlOk = profile.fishingLevel() >= bait.requiredLevel();
            boolean fullType = ownedQty == 0 && profile.baitBag().size() >= bagTier.maxBaitTypes();
            boolean fullCap = ownedQty >= bagTier.maxPerBait();
            double packPrice = bait.price() * packSize;

            GuiItemBuilder card = GuiItemBuilder.of(lvlOk ? resolver.resolve(bait.item()) : UiIcons.resolve(resolver, UiIcons.LOCK))
                .amount(lvlOk ? TackleStockHelper.visualStackAmount(ownedQty > 0 ? ownedQty : packSize) : 1)
                .name(lvlOk
                    ? bait.displayName() + " <white>x" + packSize + "</white>"
                    : "<dark_gray>🔒 </dark_gray>" + bait.displayName() + " <red>(Lv " + bait.requiredLevel() + ")</red>")
                .line("<gray>Lure Speed: <white>" + String.format("%.2fx", bait.lureSpeedBonus()) + "</white></gray>")
                .line("<gray>Stok Bag  : " + (fullCap ? "<red>" : "<aqua>") + ownedQty + " / " + bagTier.maxPerBait()
                    + (fullCap ? "</red>" : "</aqua>") + " <dark_gray>(Lv " + bagTier.level() + ")</dark_gray></gray>")
                .line("<gray>Harga x16 : <gold>" + econ.format(packPrice) + "</gold></gray>")
                .blankLine();

            if (!lvlOk) {
                int need = bait.requiredLevel() - profile.fishingLevel();
                card.line("<red>✖ Terbuka pada Fishing Lv " + bait.requiredLevel() + " (kurang " + need + " Lv)</red>");
            } else if (fullType) {
                card.line("<red>Slot jenis Bait Bag penuh (" + profile.baitBag().size() + "/" + bagTier.maxBaitTypes() + ")!</red>")
                    .line("<gray>Upgrade di tab Equipment atau buang di Tong Sampah.</gray>");
            } else if (fullCap) {
                card.line("<red>Kapasitas umpan ini sudah penuh (" + bagTier.maxPerBait() + ")!</red>")
                    .line("<gray>Upgrade Bait Bag di tab Equipment.</gray>");
            } else {
                card.line("<yellow>Klik Kiri: Beli x16 | Klik Kanan/Shift: Beli x64</yellow>");
            }

            out.add(new ShopEntry(card.build(), e -> {
                if (!lvlOk) {
                    sendMsg(player, "<red>Umpan ini baru terbuka di <yellow>Fishing Lv " + bait.requiredLevel() + "</yellow>!</red>");
                    failSound(player);
                    return;
                }
                if (!econ.isAvailable()) {
                    sendMsg(player, "<yellow>Plugin ekonomi (Vault) belum aktif di server.</yellow>");
                    failSound(player);
                    return;
                }
                int want = (e.isShiftClick() || e.isRightClick()) ? 64 : packSize;
                int current = profile.baitAmount(bait.id());
                if (current == 0 && profile.baitBag().size() >= bagTier.maxBaitTypes()) {
                    sendMsg(player, "<red>Slot jenis Bait Bag penuh (<white>" + bagTier.maxBaitTypes()
                        + " jenis</white>)! Upgrade Bait Bag atau buang umpan lama via Tong Sampah.</red>");
                    failSound(player);
                    return;
                }
                int space = Math.max(0, bagTier.maxPerBait() - current);
                int buyQty = Math.min(space, want);
                if (buyQty <= 0) {
                    sendMsg(player, "<red>Stok umpan ini sudah penuh (<white>" + bagTier.maxPerBait() + "</white>)!</red>");
                    failSound(player);
                    return;
                }
                double actualCost = Math.round(bait.price() * buyQty * 100.0) / 100.0;
                if (!charge(player, econ, actualCost)) return;

                int added = plugin.getBaitBagService().addBait(profile, bait.id(), buyQty);
                plugin.getPlayerDataCache().saveProfileAsync(profile);
                sendMsg(player, "<green>Membeli <white>" + added + "x</white> </green>" + bait.displayName()
                    + " <green>ke Bait Bag (<aqua>x" + profile.baitAmount(bait.id()) + "/" + bagTier.maxPerBait()
                    + "</aqua>, <gold>" + econ.format(actualCost) + "</gold>).</green>");
                okSound(player);
                open(player);
            }));
        }
        return out;
    }

    // ------------------------------------------------------------------ Equipment & Services Tabs

    private void renderEquipmentTab(Player player, EconomyProvider econ) {
        MainSettings settings = plugin.getConfigManager().settings();

        // Slot 20: Upgrade Fish Net
        int curNetLv = profile.fishNetLevel();
        boolean netMax = curNetLv >= FishNetTier.values().length;
        FishNetTier nextNet = netMax ? FishNetTier.ofLevel(curNetLv) : FishNetTier.ofLevel(curNetLv + 1);
        setButton(20, GuiItemBuilder.of(Material.COD_BUCKET)
            .name("<aqua><bold>Upgrade Fish Net</bold></aqua> <gray>(Tier Lv " + curNetLv + ")</gray>")
            .line(netMax
                ? "<green>Sudah mencapai level maksimal!</green>"
                : "<gray>Berikutnya: <white>Lv " + nextNet.level() + " (" + String.format("%.0fkg", nextNet.maxTotalWeightKg())
                    + " total / " + String.format("%.0fkg", nextNet.maxSingleFishKg()) + " max ikan)</white></gray>")
            .line(netMax ? "" : "<gray>Syarat: <yellow>Lv " + nextNet.requiredFishingLevel()
                + "</yellow> + <gold>" + econ.format(nextNet.upgradeCost()) + "</gold></gray>")
            .blankLine()
            .line(netMax ? "<green>MAX</green>" : "<yellow>▶ Klik untuk Upgrade</yellow>")
            .build(),
            e -> {
                if (netMax) {
                    failSound(player);
                    return;
                }
                if (profile.fishingLevel() < nextNet.requiredFishingLevel()) {
                    sendMsg(player, "<red>Butuh <yellow>Fishing Lv " + nextNet.requiredFishingLevel()
                        + "</yellow> (kurang " + (nextNet.requiredFishingLevel() - profile.fishingLevel()) + " Lv) untuk upgrade Fish Net!</red>");
                    failSound(player);
                    return;
                }
                if (!charge(player, econ, nextNet.upgradeCost())) return;
                profile.setFishNetLevel(nextNet.level());
                plugin.getPlayerDataCache().saveProfileAsync(profile);
                sendMsg(player, "<green>Fish Net berhasil di-upgrade ke <white>Tier Lv " + nextNet.level() + "</white>!</green>");
                okSound(player);
                open(player);
            });

        // Slot 22: Upgrade Bait Bag
        int curBagLv = profile.baitBagLevel();
        boolean bagMax = curBagLv >= BaitBagTier.values().length;
        BaitBagTier nextBag = bagMax ? BaitBagTier.ofLevel(curBagLv) : BaitBagTier.ofLevel(curBagLv + 1);
        setButton(22, GuiItemBuilder.of(Material.BUNDLE)
            .name("<green><bold>Upgrade Bait Bag</bold></green> <gray>(Tier Lv " + curBagLv + ")</gray>")
            .line(bagMax
                ? "<green>Sudah mencapai level maksimal!</green>"
                : "<gray>Berikutnya: <white>Lv " + nextBag.level() + " (" + nextBag.maxBaitTypes()
                    + " jenis × " + nextBag.maxPerBait() + ")</white></gray>")
            .line(bagMax ? "" : "<gray>Syarat: <yellow>Lv " + nextBag.requiredFishingLevel()
                + "</yellow> + <gold>" + econ.format(nextBag.upgradeCost()) + "</gold></gray>")
            .blankLine()
            .line(bagMax ? "<green>MAX</green>" : "<yellow>▶ Klik untuk Upgrade</yellow>")
            .build(),
            e -> {
                if (bagMax) {
                    failSound(player);
                    return;
                }
                if (profile.fishingLevel() < nextBag.requiredFishingLevel()) {
                    sendMsg(player, "<red>Butuh <yellow>Fishing Lv " + nextBag.requiredFishingLevel()
                        + "</yellow> (kurang " + (nextBag.requiredFishingLevel() - profile.fishingLevel()) + " Lv) untuk upgrade Bait Bag!</red>");
                    failSound(player);
                    return;
                }
                if (!charge(player, econ, nextBag.upgradeCost())) return;
                profile.setBaitBagLevel(nextBag.level());
                plugin.getPlayerDataCache().saveProfileAsync(profile);
                sendMsg(player, "<green>Bait Bag berhasil di-upgrade ke <white>Tier Lv " + nextBag.level() + "</white>!</green>");
                okSound(player);
                open(player);
            });

        // Slot 24: Unlock Rig Preset Slot (2..4)
        int curSlots = profile.unlockedRigSlots();
        boolean slotsMax = curSlots >= 4;
        int nextSlot = Math.min(4, curSlots + 1);
        MainSettings.RigSlotRequirement req = settings.rig().slotRequirement(nextSlot);
        setButton(24, GuiItemBuilder.of(Material.CRAFTING_TABLE)
            .name("<yellow><bold>Unlock Rig Preset Slot</bold></yellow> <gray>(" + curSlots + "/4)</gray>")
            .line(slotsMax
                ? "<green>Seluruh 4 preset slot sudah terbuka!</green>"
                : "<gray>Buka <white>Rig Preset #" + nextSlot + "</white>: <yellow>Lv " + req.requiredLevel()
                    + "</yellow> + <gold>" + econ.format(req.unlockCost()) + "</gold></gray>")
            .blankLine()
            .line(slotsMax ? "<green>MAX</green>" : "<yellow>▶ Klik untuk Unlock Slot #" + nextSlot + "</yellow>")
            .build(),
            e -> {
                if (slotsMax) {
                    failSound(player);
                    return;
                }
                if (profile.fishingLevel() < req.requiredLevel()) {
                    sendMsg(player, "<red>Butuh <yellow>Fishing Lv " + req.requiredLevel()
                        + "</yellow> (kurang " + (req.requiredLevel() - profile.fishingLevel()) + " Lv) untuk membuka Rig Preset #" + nextSlot + "!</red>");
                    failSound(player);
                    return;
                }
                if (!charge(player, econ, req.unlockCost())) return;
                profile.setUnlockedRigSlots(nextSlot);
                plugin.getPlayerDataCache().saveProfileAsync(profile);
                sendMsg(player, "<green>Rig Preset <white>#" + nextSlot + "</white> berhasil dibuka!</green>");
                okSound(player);
                open(player);
            });
    }

    private void renderServicesTab(Player player, EconomyProvider econ) {
        ContentRegistry reg = plugin.getConfigManager().registry();
        ItemResolver resolver = plugin.getHookManager().items();

        int[] previewSlots = {28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
        double totalRepairCost = 0.0;
        int damagedCount = 0;
        int previewIdx = 0;

        for (OwnedRod owned : profile.ownedRods().values()) {
            Rod def = reg.rod(owned.rodId()).orElse(null);
            if (def != null && owned.durability() < def.maxDurability()) {
                double cost = Math.round((def.maxDurability() - owned.durability()) * def.repairCostPerPoint() * 100.0) / 100.0;
                totalRepairCost += cost;
                damagedCount++;
                if (previewIdx < previewSlots.length) {
                    setButton(previewSlots[previewIdx++], GuiItemBuilder.of(resolver.resolve(def.item()))
                        .name(def.displayName() + " <gold>(" + String.format("%.0f%%", RigBalanceEvaluator.pct(owned.durability(), def.maxDurability())) + ")</gold>")
                        .line("<gray>Biaya Repair: <gold>" + econ.format(cost) + "</gold></gray>")
                        .blankLine()
                        .line("<yellow>▶ Klik untuk repair item ini saja</yellow>")
                        .build(),
                        e -> repairSingleRod(player, econ, owned, def));
                }
            }
        }
        for (OwnedReel owned : profile.ownedReels().values()) {
            Reel def = reg.reel(owned.reelId()).orElse(null);
            if (def != null && owned.durability() < def.maxDurability()) {
                double cost = Math.round((def.maxDurability() - owned.durability()) * def.repairCostPerPoint() * 100.0) / 100.0;
                totalRepairCost += cost;
                damagedCount++;
                if (previewIdx < previewSlots.length) {
                    setButton(previewSlots[previewIdx++], GuiItemBuilder.of(resolver.resolve(def.item()))
                        .name(def.displayName() + " <gold>(" + String.format("%.0f%%", RigBalanceEvaluator.pct(owned.durability(), def.maxDurability())) + ")</gold>")
                        .line("<gray>Biaya Repair: <gold>" + econ.format(cost) + "</gold></gray>")
                        .blankLine()
                        .line("<yellow>▶ Klik untuk repair item ini saja</yellow>")
                        .build(),
                        e -> repairSingleReel(player, econ, owned, def));
                }
            }
        }

        final double repairCostFinal = Math.round(totalRepairCost * 100.0) / 100.0;
        final int damagedFinal = damagedCount;

        setButton(22, GuiItemBuilder.of(Material.ANVIL)
            .name("<gold><bold>Repair Semua Rod & Reel</bold></gold>")
            .line("<gray>Item perlu diperbaiki: <white>" + damagedFinal + "</white></gray>")
            .line("<gray>Total Biaya          : <gold>" + econ.format(repairCostFinal) + "</gold></gray>")
            .blankLine()
            .line(damagedFinal > 0 ? "<yellow>▶ Klik untuk perbaiki semua hingga 100%</yellow>" : "<green>✔ Semua Rod & Reel sudah 100%</green>")
            .glint(damagedFinal > 0)
            .build(),
            e -> {
                // Hitung ulang biaya live saat klik agar anti-double-charge!
                double liveCost = 0.0;
                int liveDamaged = 0;
                for (OwnedRod owned : profile.ownedRods().values()) {
                    Rod def = reg.rod(owned.rodId()).orElse(null);
                    if (def != null && owned.durability() < def.maxDurability()) {
                        liveCost += Math.round((def.maxDurability() - owned.durability()) * def.repairCostPerPoint() * 100.0) / 100.0;
                        liveDamaged++;
                    }
                }
                for (OwnedReel owned : profile.ownedReels().values()) {
                    Reel def = reg.reel(owned.reelId()).orElse(null);
                    if (def != null && owned.durability() < def.maxDurability()) {
                        liveCost += Math.round((def.maxDurability() - owned.durability()) * def.repairCostPerPoint() * 100.0) / 100.0;
                        liveDamaged++;
                    }
                }
                if (liveDamaged <= 0) {
                    failSound(player);
                    open(player);
                    return;
                }
                liveCost = Math.round(liveCost * 100.0) / 100.0;
                GGFishRepairEvent repairEvent = new GGFishRepairEvent(player, liveDamaged, liveCost);
                Bukkit.getPluginManager().callEvent(repairEvent);
                if (repairEvent.isCancelled()) {
                    failSound(player);
                    return;
                }
                if (!charge(player, econ, repairEvent.getCost())) return;
                for (OwnedRod owned : profile.ownedRods().values()) {
                    reg.rod(owned.rodId()).ifPresent(def -> owned.setDurability(def.maxDurability()));
                }
                for (OwnedReel owned : profile.ownedReels().values()) {
                    reg.reel(owned.reelId()).ifPresent(def -> owned.setDurability(def.maxDurability()));
                }
                profile.markDirty();
                plugin.getRigItemService().refreshEquippedRod(player, profile);
                plugin.getPlayerDataCache().saveProfileAsync(profile);
                sendMsg(player, "<green>Semua Rod & Reel berhasil diperbaiki ke 100%!</green>");
                player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.1f);
                open(player);
            });
    }

    private void repairSingleRod(Player player, EconomyProvider econ, OwnedRod owned, Rod def) {
        if (owned.durability() >= def.maxDurability()) { open(player); return; }
        double cost = Math.round((def.maxDurability() - owned.durability()) * def.repairCostPerPoint() * 100.0) / 100.0;
        GGFishRepairEvent repairEvent = new GGFishRepairEvent(player, 1, cost);
        Bukkit.getPluginManager().callEvent(repairEvent);
        if (repairEvent.isCancelled()) { failSound(player); return; }
        if (!charge(player, econ, repairEvent.getCost())) return;
        owned.setDurability(def.maxDurability());
        profile.markDirty();
        plugin.getRigItemService().refreshEquippedRod(player, profile);
        plugin.getPlayerDataCache().saveProfileAsync(profile);
        sendMsg(player, "<green>Berhasil memperbaiki </green>" + def.displayName() + " <green>ke 100%!</green>");
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.15f);
        open(player);
    }

    private void repairSingleReel(Player player, EconomyProvider econ, OwnedReel owned, Reel def) {
        if (owned.durability() >= def.maxDurability()) { open(player); return; }
        double cost = Math.round((def.maxDurability() - owned.durability()) * def.repairCostPerPoint() * 100.0) / 100.0;
        GGFishRepairEvent repairEvent = new GGFishRepairEvent(player, 1, cost);
        Bukkit.getPluginManager().callEvent(repairEvent);
        if (repairEvent.isCancelled()) { failSound(player); return; }
        if (!charge(player, econ, repairEvent.getCost())) return;
        owned.setDurability(def.maxDurability());
        profile.markDirty();
        plugin.getRigItemService().refreshEquippedRod(player, profile);
        plugin.getPlayerDataCache().saveProfileAsync(profile);
        sendMsg(player, "<green>Berhasil memperbaiki </green>" + def.displayName() + " <green>ke 100%!</green>");
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.15f);
        open(player);
    }

    // ------------------------------------------------------------------ Helpers

    private <T> Comparator<T> comparatorFor(
        java.util.function.ToIntFunction<T> levelFn,
        java.util.function.ToDoubleFunction<T> priceFn
    ) {
        return switch (sortMode) {
            case LEVEL_ASC -> Comparator.comparingInt(levelFn).thenComparingDouble(priceFn);
            case LEVEL_DESC -> Comparator.comparingInt(levelFn).reversed().thenComparingDouble(priceFn);
            case PRICE_ASC -> Comparator.comparingDouble(priceFn).thenComparingInt(levelFn);
            case PRICE_DESC -> Comparator.comparingDouble(priceFn).reversed().thenComparingInt(levelFn);
        };
    }

    private boolean charge(Player player, EconomyProvider econ, double amount) {
        if (amount <= 0.0) return true;
        if (!econ.isAvailable()) {
            sendMsg(player, "<yellow>Plugin ekonomi (Vault + EssentialsX/CMI) belum aktif di server.</yellow>");
            failSound(player);
            return false;
        }
        if (!econ.has(player, amount)) {
            sendMsg(player, "<red>Uang tidak cukup! Butuh <gold>" + econ.format(amount) + "</gold>.</red>");
            failSound(player);
            return false;
        }
        if (!econ.withdraw(player, amount)) {
            sendMsg(player, "<red>Transaksi gagal diproses oleh Vault.</red>");
            failSound(player);
            return false;
        }
        return true;
    }

    private void switchTab(Player player, Tab next) {
        if (this.tab == next) return;
        this.tab = next;
        this.page = 0;
        this.pendingSellKey = null;
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
        open(player);
    }

    private void sendMsg(Player player, String body) {
        Messages msg = plugin.getConfigManager().messages();
        player.sendMessage(msg.parse(msg.raw("prefix", "") + body));
    }

    private static void okSound(Player player) {
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
    }

    private static void failSound(Player player) {
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
    }
}
