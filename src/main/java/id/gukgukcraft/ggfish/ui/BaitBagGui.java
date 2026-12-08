package id.gukgukcraft.ggfish.ui;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.ContentRegistry;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Bait;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.RigLoadout;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import id.gukgukcraft.ggfish.mechanics.storage.BaitBagService;
import id.gukgukcraft.ggfish.mechanics.storage.BaitBagTier;
import id.gukgukcraft.ggfish.mechanics.storage.TackleStockHelper;
import id.gukgukcraft.ggfish.ui.CustomGuiSupport.SuiteTab;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * GUI Bait Bag virtual (54-slot 1:1 dengan {@code baitbag.png}):
 * Panel kiri = Active Bait Pedestal &amp; Mode Tong Sampah; Panel kanan = Grid 6×4 (24 slot/halaman) dengan angka stack.
 */
public final class BaitBagGui extends MenuHolder {

    private static final int[] STORAGE_SLOTS = {
        12, 13, 14, 15, 16, 17,
        21, 22, 23, 24, 25, 26,
        30, 31, 32, 33, 34, 35,
        39, 40, 41, 42, 43, 44
    };

    private final GGFish plugin;
    private final PlayerProfile profile;
    private final boolean customOverlay;
    private int page = 0;
    private boolean trashMode = false;

    public BaitBagGui(GGFish plugin, Player player, PlayerProfile profile) {
        super(6, CustomGuiSupport.resolveTitle(plugin, player, SuiteTab.BAITBAG));
        this.plugin = plugin;
        this.profile = profile;
        this.customOverlay = CustomGuiSupport.hasOverlay(plugin, player, SuiteTab.BAITBAG);
    }

    @Override
    protected void render(Player player) {
        ContentRegistry reg = plugin.getConfigManager().registry();
        ItemResolver r = plugin.getHookManager().items();
        BaitBagTier tier = BaitBagTier.ofLevel(profile.baitBagLevel());
        RigLoadout rig = profile.activeRig();

        CustomGuiSupport.renderTopTabs(this, plugin, player, profile, SuiteTab.BAITBAG);

        // Slot 19 (col 1, row 2): Active Bait Pedestal
        Bait activeBait = reg.bait(rig.baitId()).orElse(null);
        if (activeBait != null && rig.baitAmount() > 0) {
            setItem(19, GuiItemBuilder.of(r.resolve(activeBait.item()))
                .amount(TackleStockHelper.visualStackAmount(rig.baitAmount()))
                .name("<green><bold>Active Bait:</bold></green> " + activeBait.displayName())
                .line("<gray>Terpasang di Rig #" + rig.slot() + ": <white>x" + rig.baitAmount() + "</white></gray>")
                .line("<gray>Stok Bait Bag: <aqua>x" + profile.baitAmount(activeBait.id()) + "</aqua></gray>")
                .line("<green>Auto-Refill: ON</green>")
                .glint(true)
                .build());
        } else {
            setItem(19, GuiItemBuilder.of(Material.BROWN_DYE)
                .name("<gray><bold>Active Bait: Kosong</bold></gray>")
                .line("<gray>Pilih umpan di panel kanan untuk memuat ke Rig #" + rig.slot() + ".</gray>")
                .build());
        }

        // Slot 28 (col 1, row 3): Tong Sampah (Trash Mode) khusus Bait
        setButton(28, GuiItemBuilder.of(trashMode ? Material.LAVA_BUCKET : Material.CAULDRON)
            .name(trashMode ? "<red><bold>🗑 MODE BUANG: AKTIF</bold></red>" : "<gray><bold>🗑 Tong Sampah (OFF)</bold></gray>")
            .line(trashMode
                ? "<red>Klik umpan di kanan untuk membuangnya!</red>"
                : "<gray>Buang umpan lama untuk mengosongkan slot jenis Bait Bag.</gray>")
            .line(trashMode
                ? "<yellow>Klik: Buang x16 | Shift-Klik: Buang semua</yellow>"
                : "<yellow>Klik untuk mengaktifkan Mode Buang</yellow>")
            .glint(trashMode)
            .build(),
            e -> {
                trashMode = !trashMode;
                player.playSound(player.getLocation(),
                    trashMode ? Sound.BLOCK_IRON_TRAPDOOR_OPEN : Sound.UI_BUTTON_CLICK, 0.8f, trashMode ? 0.9f : 1.2f);
                open(player);
            });

        // Right 6x4 Storage Grid
        List<Map.Entry<String, Integer>> list = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : profile.baitBag().entrySet()) {
            if (entry.getValue() > 0 && reg.bait(entry.getKey()).isPresent()) {
                list.add(entry);
            }
        }
        int totalPages = Math.max(1, (int) Math.ceil((double) list.size() / STORAGE_SLOTS.length));
        if (page >= totalPages) page = totalPages - 1;

        int start = page * STORAGE_SLOTS.length;
        int end = Math.min(list.size(), start + STORAGE_SLOTS.length);
        for (int i = start; i < end; i++) {
            Map.Entry<String, Integer> entry = list.get(i);
            String baitId = entry.getKey();
            int amount = entry.getValue();
            Bait def = reg.bait(baitId).orElseThrow();
            boolean equipped = baitId.equals(rig.baitId());

            GuiItemBuilder card = GuiItemBuilder.of(r.resolve(def.item()))
                .amount(TackleStockHelper.visualStackAmount(amount))
                .name(def.displayName() + " <white>x" + amount + "</white>")
                .line("<gray>Lure Speed: <white>" + String.format("%.2fx", def.lureSpeedBonus()) + "</white></gray>")
                .line("<gray>Stok Bag  : <aqua>x" + amount + "</aqua> <dark_gray>/ " + tier.maxPerBait() + "</dark_gray></gray>")
                .line("<gray>Tags: <aqua>" + String.join(", ", def.attractedTags()) + "</aqua></gray>")
                .blankLine();

            if (trashMode) {
                int chunk = Math.min(16, amount);
                card.line("<red><bold>🗑 MODE BUANG AKTIF</bold></red>")
                    .line("<yellow>Klik: Buang x" + chunk + " | Shift-Klik: Buang semua (x" + amount + ")</yellow>");
            } else {
                card.line(equipped
                    ? "<green>Aktif di Rig #" + rig.slot() + " (" + rig.baitAmount() + ")</green>"
                    : "<yellow>Klik untuk muat ke Rig #" + rig.slot() + "</yellow>");
            }

            setButton(STORAGE_SLOTS[i - start], card.glint(equipped && !trashMode).build(), e -> {
                if (trashMode) {
                    int drop = e.isShiftClick() ? amount : Math.min(16, amount);
                    profile.setBaitAmount(baitId, amount - drop);
                    profile.markDirty();
                    plugin.getPlayerDataCache().saveProfileAsync(profile);
                    Messages msg = plugin.getConfigManager().messages();
                    player.sendMessage(msg.parse(msg.raw("prefix", "") + "<gray>Membuang <white>" + drop + "x</white> </gray>"
                        + def.displayName() + "<gray> dari Bait Bag.</gray>"));
                    player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.7f, 1.1f);
                    open(player);
                    return;
                }
                int loaded = plugin.getBaitBagService().equipBaitFromBag(
                    profile, rig, baitId, BaitBagService.DEFAULT_RIG_STACK
                );
                if (loaded > 0) {
                    plugin.getRigItemService().refreshEquippedRod(player, profile);
                    plugin.getPlayerDataCache().saveProfileAsync(profile);
                    player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.25f);
                    open(player);
                } else {
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                }
            });
        }

        // Row 5, Slots 45..47: Wide HUB MENU button
        CustomGuiSupport.renderHubMenuButton(this, plugin, player, profile, customOverlay, 45, 46, 47);

        // Row 5, Slots 49..52: Wide BAG TIER INFO bar
        for (int s : new int[]{49, 50, 51, 52}) {
            setItem(s, GuiItemBuilder.of(UiIcons.paintedOr(r, customOverlay, s == 50 ? UiIcons.BAITBAG : UiIcons.TRANSPARENT))
                .name("<green><bold>Bait Bag Tier Lv " + tier.level() + "</bold></green>")
                .line("<gray>Slot Jenis: <white>" + list.size() + " / " + tier.maxBaitTypes() + "</white></gray>")
                .line("<gray>Max / Jenis: <white>" + tier.maxPerBait() + "</white></gray>")
                .line("<dark_gray>Upgrade kapasitas di NPC Tackle & Repair.</dark_gray>")
                .build());
        }

        if (page > 0) {
            setButton(48, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.ARROW_PREV))
                .name("<aqua>◀ Halaman Sebelumnya</aqua>").build(),
                e -> { page--; open(player); });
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
