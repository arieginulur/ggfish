package id.gukgukcraft.ggfish.ui;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.ContentRegistry;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;
import id.gukgukcraft.ggfish.database.model.CaughtFish;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import id.gukgukcraft.ggfish.mechanics.storage.FishNetService;
import id.gukgukcraft.ggfish.mechanics.storage.FishNetTier;
import id.gukgukcraft.ggfish.mechanics.storage.HoldFishService;
import id.gukgukcraft.ggfish.ui.CustomGuiSupport.SuiteTab;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * GUI Fish Net (54-slot 1:1 dengan {@code fishnet.png}):
 * <ul>
 *     <li>Mode {@code PHYSICAL}: Klik ikan = Ambil ke Inventory (Withdraw Ikan Fisik), tombol Deposit dari Inventory, &amp; Manual Release</li>
 *     <li>Mode {@code VIRTUAL}: Klik ikan = Hold Fish (Virtual Flex Mode soulbound) &amp; Manual Release</li>
 * </ul>
 */
public final class FishNetGui extends MenuHolder {

    public enum SortMode {
        NEWEST("Terbaru", Comparator.comparingLong(CaughtFish::catchId).reversed()),
        HEAVIEST("Terberat", Comparator.comparingDouble(CaughtFish::weightKg).reversed()),
        VALUE("Termahal", Comparator.comparingDouble(CaughtFish::baseValue).reversed()),
        TIER("Kelas / Tier", Comparator.comparingInt((CaughtFish f) -> f.weightTier().ordinal()).reversed()
            .thenComparing(Comparator.comparingDouble(CaughtFish::weightKg).reversed()));

        private final String label;
        private final Comparator<CaughtFish> comparator;

        SortMode(String label, Comparator<CaughtFish> comparator) {
            this.label = label;
            this.comparator = comparator;
        }

        public String label() { return label; }
        public Comparator<CaughtFish> comparator() { return comparator; }

        public SortMode next() {
            SortMode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }
    }

    public enum ClickActionMode { PRIMARY_TAKE, MANUAL_RELEASE }

    private static final int ITEMS_PER_PAGE = 36; // Grid penuh 9x4 (Slots 9..44)

    private final GGFish plugin;
    private final PlayerProfile profile;
    private final boolean customOverlay;
    private int page;
    private SortMode sortMode = SortMode.NEWEST;
    private ClickActionMode actionMode = ClickActionMode.PRIMARY_TAKE;
    private boolean busy;

    public FishNetGui(GGFish plugin, Player player, PlayerProfile profile) {
        super(6, CustomGuiSupport.resolveTitle(plugin, player, SuiteTab.FISHNET));
        this.plugin = plugin;
        this.profile = profile;
        this.customOverlay = CustomGuiSupport.hasOverlay(plugin, player, SuiteTab.FISHNET);
    }

    @Override
    protected void render(Player player) {
        ContentRegistry reg = plugin.getConfigManager().registry();
        ItemResolver r = plugin.getHookManager().items();
        Messages msg = plugin.getConfigManager().messages();
        FishNetTier tier = FishNetTier.ofLevel(profile.fishNetLevel());
        boolean physicalMode = plugin.getConfigManager().settings().fishStorage().isPhysical();

        // Row 0, Slots 4..8: Unified 5 Top Tabs
        CustomGuiSupport.renderTopTabs(this, plugin, player, profile, SuiteTab.FISHNET);

        List<CaughtFish> all = new ArrayList<>(profile.fishNet());
        all.sort(sortMode.comparator());

        int totalPages = Math.max(1, (int) Math.ceil((double) all.size() / ITEMS_PER_PAGE));
        if (page >= totalPages) page = totalPages - 1;

        // Row 0, Slots 0..3: Weight Capacity Pill
        double curWeight = profile.fishNetTotalWeightKg();
        for (int s : new int[]{0, 1, 2, 3}) {
            setItem(s, GuiItemBuilder.of(UiIcons.paintedOr(r, customOverlay, s == 1 ? Material.WATER_BUCKET : Material.BLACK_STAINED_GLASS_PANE))
                .name("<aqua><bold>Fish Net (Tier Lv " + tier.level() + ")</bold></aqua>")
                .line("<gray>Kapasitas : <white>" + String.format("%.2f / %.0f kg", curWeight, tier.maxTotalWeightKg()) + "</white></gray>")
                .line("<gray>Max 1 Ikan: <white>" + String.format("%.0f kg", tier.maxSingleFishKg()) + "</white></gray>")
                .line("<gray>Total     : <white>" + all.size() + " ekor</white> <dark_gray>(Hal " + (page + 1) + "/" + totalPages + ")</dark_gray></gray>")
                .line("<gray>Mode      : <aqua>" + (physicalMode ? "Ikan Fisik + Overflow Inv" : "Virtual Fish Net") + "</aqua></gray>")
                .build());
        }

        // Rows 1..4 (Slots 9..44): 9x4 Fish Grid
        int start = page * ITEMS_PER_PAGE;
        int end = Math.min(all.size(), start + ITEMS_PER_PAGE);
        for (int i = start; i < end; i++) {
            CaughtFish fish = all.get(i);
            int invSlot = 9 + (i - start);
            FishDefinition def = reg.fishById(fish.fishId()).orElse(null);
            String name = def != null ? def.displayName() : "<white>" + fish.fishId() + "</white>";
            String zoneName = reg.zone(fish.originZone()).map(ZoneDefinition::displayName)
                .orElse("<gray>" + fish.originZone() + "</gray>");

            GuiItemBuilder icon = def != null
                ? GuiItemBuilder.of(r.resolve(def.item()))
                : GuiItemBuilder.of(Material.COD);

            String tierBadge = switch (fish.weightTier()) {
                case YOUNG -> "<gray>[YOUNG]</gray>";
                case COMMON -> "<white>[COMMON]</white>";
                case TROPHY -> "<gold><bold>[TROPHY]</bold></gold>";
                case UNIQUE -> "<light_purple><bold>[UNIQUE]</bold></light_purple>";
            };

            String primaryActionLabel = physicalMode
                ? "<aqua>▶ Klik: Ambil ke Inventory (Ikan Fisik)</aqua>"
                : "<aqua>▶ Klik: Pegang Ikan (Hold Fish / Flex)</aqua>";

            icon.name(name + " " + tierBadge)
                .line("<gray>Berat   : <white>" + fish.formattedWeight() + "</white></gray>")
                .line("<gray>Panjang : <white>" + fish.formattedLength() + "</white></gray>")
                .line("<gray>Nilai   : <green>" + String.format("%.1f", fish.baseValue()) + "</green></gray>")
                .line("<gray>Lokasi  : </gray>" + zoneName)
                .blankLine()
                .line(actionMode == ClickActionMode.PRIMARY_TAKE
                    ? primaryActionLabel
                    : "<red>▶ Klik: Lepas ke Air (Manual Release)</red>")
                .glint(fish.weightTier().isTrophyEligible());

            setButton(invSlot, icon.build(), e -> {
                if (busy) return;
                if (actionMode == ClickActionMode.PRIMARY_TAKE) {
                    if (physicalMode) {
                        if (player.getInventory().firstEmpty() == -1) {
                            msg.send(player, "fishnet.hold-inventory-full");
                            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
                            return;
                        }
                        busy = true;
                        plugin.getFishNetService().withdrawToPhysical(player, profile, fish).whenComplete((ok, err) -> {
                            Bukkit.getScheduler().runTask(plugin, () -> {
                                busy = false;
                                if (!player.isOnline() || err != null || !Boolean.TRUE.equals(ok)) return;
                                player.sendMessage(msg.parse(msg.raw("prefix", "") + "<green>Mengambil </green>"
                                    + name + " <gray>(" + fish.formattedWeight() + ") ke Inventory!</gray>"));
                                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.2f);
                                open(player);
                            });
                        });
                    } else {
                        HoldFishService.HoldResult res = plugin.getHoldFishService().holdFish(player, profile, fish);
                        switch (res) {
                            case HELD, REPLACED_PREVIOUS -> {
                                msg.send(player, "fishnet.hold-equipped");
                                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.2f);
                                player.closeInventory();
                            }
                            case INVENTORY_FULL -> {
                                msg.send(player, "fishnet.hold-inventory-full");
                                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
                            }
                            case UNKNOWN_SPECIES -> player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
                        }
                    }
                } else {
                    busy = true;
                    plugin.getFishNetService().manualRelease(player, profile, fish.catchId()).whenComplete((ok, err) -> {
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            busy = false;
                            if (!player.isOnline() || err != null || !Boolean.TRUE.equals(ok)) return;
                            msg.send(player, "fishnet.manual-released");
                            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 0.7f, 1.2f);
                            open(player);
                        });
                    });
                }
            });
        }

        // Row 5 Controls (exact 1:1 with fishnet.png!)
        if (page > 0) {
            setButton(45, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.ARROW_PREV))
                .name("<aqua>◀ Halaman Sebelumnya</aqua>").build(),
                e -> { page--; open(player); });
        }

        setButton(46, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.SORT))
            .name("<yellow><bold>Sortir:</bold></yellow> <white>" + sortMode.label() + "</white>")
            .line("<gray>Klik untuk ubah urutan.</gray>").build(),
            e -> { sortMode = sortMode.next(); page = 0; player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f); open(player); });

        // Slots 47..50: Wide PRIMARY / RELEASE 1-tap mode toggle
        boolean isPrimary = actionMode == ClickActionMode.PRIMARY_TAKE;
        String primaryLabel = physicalMode ? "<aqua>AMBIL (FISIK)</aqua>" : "<aqua>HOLD FISH</aqua>";
        for (int s : new int[]{47, 48, 49, 50}) {
            setButton(s, GuiItemBuilder.of(UiIcons.paintedOr(r, customOverlay, isPrimary ? Material.SPYGLASS : Material.BUCKET))
                .name("<white><bold>Mode Klik:</bold></white> " + (isPrimary ? primaryLabel : "<red>MANUAL RELEASE</red>"))
                .line("<gray>Klik untuk mengganti mode aksi 1-tap pada ikan.</gray>")
                .build(),
                e -> {
                    actionMode = isPrimary ? ClickActionMode.MANUAL_RELEASE : ClickActionMode.PRIMARY_TAKE;
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    open(player);
                });
        }

        // Slot 51: Hub Menu shortcut
        setButton(51, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.SETTINGS))
            .name("<yellow><bold>◀ GGFish Hub</bold></yellow>")
            .line("<gray>Kembali ke menu utama.</gray>").build(),
            e -> {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.1f);
                new MainMenuGui(plugin, player, profile).open(player);
            });

        // Slot 52: Deposit Physical Fish (mode PHYSICAL) / Return Hold Fish (mode VIRTUAL) / Trophy Safeguard
        int invPhysicalCount = physicalMode ? plugin.getPhysicalFishService().scanInventory(player.getInventory()).size() : 0;
        boolean hasHeld = !physicalMode && plugin.getHoldFishService().findHoldFishSlot(player.getInventory()) >= 0;

        if (physicalMode && invPhysicalCount > 0) {
            setButton(52, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.CLAIM))
                .amount(Math.min(64, invPhysicalCount))
                .name("<green><bold>Simpan ke Fish Net (" + invPhysicalCount + ")</bold></green>")
                .line("<gray>Masukkan Ikan Fisik dari Inventory ke Fish Net</gray>")
                .line("<gray>sesuai sisa kapasitas berat (<white>" + String.format("%.1f/%.0fkg", curWeight, tier.maxTotalWeightKg()) + "</white>).</gray>")
                .blankLine()
                .line("<yellow>▶ Klik untuk Deposit semua yang muat</yellow>")
                .build(),
                e -> {
                    if (busy) return;
                    busy = true;
                    plugin.getFishNetService().depositPhysicalFromInventoryAsync(player, profile).whenComplete((sum, err) -> {
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            busy = false;
                            if (!player.isOnline() || err != null || sum == null) return;
                            if (sum.deposited() > 0) {
                                player.sendMessage(msg.parse(msg.raw("prefix", "") + "<green>Menyimpan <white>" + sum.deposited()
                                    + " ekor</white> Ikan Fisik ke Fish Net!"
                                    + (sum.skipped() > 0 ? " <gray>(" + sum.skipped() + " terlalu berat/penuh)</gray>" : "") + "</green>"));
                                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.85f, 1.25f);
                                open(player);
                            } else {
                                player.sendMessage(msg.parse(msg.raw("prefix", "") + "<yellow>Fish Net penuh atau ikan melebihi Max Single Fish ("
                                    + String.format("%.0fkg", tier.maxSingleFishKg()) + ").</yellow>"));
                                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
                            }
                        });
                    });
                });
        } else if (hasHeld) {
            setButton(52, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.RELEASE))
                .name("<aqua><bold>Simpan Hold Fish</bold></aqua>")
                .line("<gray>Kembalikan ikan di tangan ke Fish Net.</gray>").build(),
                e -> {
                    plugin.getHoldFishService().clearHoldFish(player);
                    msg.send(player, "fishnet.hold-returned");
                    open(player);
                });
        } else {
            boolean protect = profile.protectTrophy();
            setButton(52, GuiItemBuilder.of(UiIcons.resolve(r, protect ? UiIcons.BALANCE_OK : UiIcons.BALANCE_WARN))
                .name("<gold><bold>Trophy Safeguard:</bold></gold> " + (protect ? "<green>ON</green>" : "<red>OFF</red>"))
                .line("<gray>Klik untuk toggle proteksi Trophy/Unique.</gray>").build(),
                e -> {
                    profile.setProtectTrophy(!protect);
                    plugin.getPlayerDataCache().saveProfileAsync(profile);
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    open(player);
                });
        }

        if (page + 1 < totalPages) {
            setButton(53, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.ARROW_NEXT))
                .name("<aqua>Halaman Berikutnya ▶</aqua>").build(),
                e -> { page++; open(player); });
        }

        if (!customOverlay) {
            fillBackground(Material.BLACK_STAINED_GLASS_PANE);
        }
    }
}
