package id.gukgukcraft.ggfish.ui.npc;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.ContentRegistry;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.database.model.CaughtFish;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.hook.economy.EconomyProvider;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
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
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * NPC Trophy / Taxidermy Trade GUI (54 slot, ramah 1-tap Java &amp; Bedrock + Pagination):
 * menukar ikan kelas {@code TROPHY} / {@code UNIQUE} dari <b>Fish Net</b> maupun <b>Inventory (Ikan Fisik)</b>
 * menjadi item dekorasi permanen ItemsAdder dengan urutan transaksi aman (charge → consume → refund jika gagal).
 */
public final class TrophyTradeGui extends MenuHolder {

    private static final int ITEMS_PER_PAGE = 28;

    private record EligibleTrophy(
        boolean fromInventory,
        int invSlot,
        String physicalUid,
        FishDefinition def,
        CaughtFish fish,
        String catcherName
    ) {}

    private final GGFish plugin;
    private final PlayerProfile profile;
    private final boolean customOverlay;
    private int page = 0;
    private boolean busy = false;

    public TrophyTradeGui(GGFish plugin, Player player, PlayerProfile profile) {
        super(6, CustomGuiSupport.resolveTitle(plugin, player, SuiteTab.NPC_TROPHY));
        this.plugin = plugin;
        this.profile = profile;
        this.customOverlay = CustomGuiSupport.hasOverlay(plugin, player, SuiteTab.NPC_TROPHY);
    }

    @Override
    protected void render(Player player) {
        ContentRegistry reg = plugin.getConfigManager().registry();
        ItemResolver resolver = plugin.getHookManager().items();
        EconomyProvider econ = plugin.getHookManager().economy();

        List<EligibleTrophy> eligible = new ArrayList<>();
        for (CaughtFish f : profile.fishNet()) {
            FishDefinition def = reg.fishById(f.fishId()).orElse(null);
            if (def == null || !def.hasTrophyTrade()) continue;
            if (f.weightTier().ordinal() >= def.trophyTrade().minTier().ordinal()) {
                eligible.add(new EligibleTrophy(false, -1, null, def, f, player.getName()));
            }
        }
        for (SlottedPhysicalFish sp : plugin.getPhysicalFishService().scanInventory(player.getInventory())) {
            PhysicalFishData d = sp.data();
            FishDefinition def = reg.fishById(d.fishId()).orElse(null);
            if (def == null || !def.hasTrophyTrade()) continue;
            if (d.weightTier().ordinal() >= def.trophyTrade().minTier().ordinal()) {
                eligible.add(new EligibleTrophy(
                    true, sp.inventorySlot(), d.uniqueUid(), def,
                    d.toTransientCaughtFish(player.getUniqueId()), d.catcherName()
                ));
            }
        }

        int totalPages = Math.max(1, (int) Math.ceil((double) eligible.size() / ITEMS_PER_PAGE));
        if (page >= totalPages) page = totalPages - 1;

        setItem(4, GuiItemBuilder.of(UiIcons.resolve(resolver, UiIcons.TROPHY_PLAQUE))
            .name("<gold><bold>Taxidermy / Trophy Trade</bold></gold>")
            .line("<gray>Tukarkan ikan <gold>TROPHY</gold> / <light_purple>UNIQUE</light_purple> dari Fish Net</gray>")
            .line("<gray>atau Ikan Fisik di Inventory menjadi dekorasi permanen!</gray>")
            .line("<dark_gray>Memenuhi syarat: " + eligible.size() + " ekor (Hal " + (page + 1) + "/" + totalPages + ")</dark_gray>")
            .build());

        if (eligible.isEmpty()) {
            setItem(22, GuiItemBuilder.of(UiIcons.resolve(resolver, UiIcons.FISH_UNKNOWN))
                .name("<gray>Belum Ada Ikan Trophy / Unique</gray>")
                .line("<dark_gray>Tangkap ikan kelas TROPHY atau UNIQUE</dark_gray>")
                .line("<dark_gray>(di Fish Net atau Inventory) untuk ditukar di sini.</dark_gray>")
                .build());
        } else {
            int start = page * ITEMS_PER_PAGE;
            int end = Math.min(eligible.size(), start + ITEMS_PER_PAGE);
            int gridIdx = 0;
            for (int i = start; i < end; i++) {
                EligibleTrophy entry = eligible.get(i);
                FishDefinition def = entry.def();
                CaughtFish fish = entry.fish();
                double fee = def.trophyTrade().tradeFee();

                GuiItemBuilder icon = GuiItemBuilder.of(resolver.resolve(def.trophyTrade().reward()))
                    .name("<gold><bold>★ Trophy:</bold></gold> " + def.displayName() + " <gray>[" + fish.weightTier().name() + "]</gray>")
                    .line("<gray>Sumber  : " + (entry.fromInventory() ? "<aqua>Inventory (Fisik)</aqua>" : "<gray>Fish Net</gray>") + "</gray>")
                    .line("<gray>Berat   : <white>" + fish.formattedWeight() + "</white></gray>")
                    .line("<gray>Panjang : <white>" + fish.formattedLength() + "</white></gray>")
                    .line("<gray>Biaya   : <gold>" + (fee > 0 ? econ.format(fee) : "Gratis") + "</gold></gray>")
                    .blankLine()
                    .line("<yellow>▶ Klik untuk menukar menjadi Trophy Decor</yellow>")
                    .glint(true);

                setButton(gridSlotFor(gridIdx++), icon.build(), e -> tradeTrophy(player, entry, fee));
            }
        }

        if (page > 0) {
            setButton(46, GuiItemBuilder.of(UiIcons.resolve(resolver, UiIcons.ARROW_PREV))
                .name("<aqua>◀ Halaman Sebelumnya</aqua>").build(),
                e -> { page--; open(player); });
        }

        setButton(49, GuiItemBuilder.of(UiIcons.resolve(resolver, UiIcons.CLOSE))
            .name("<red><bold>Tutup</bold></red>")
            .build(),
            e -> player.closeInventory());

        if (page + 1 < totalPages) {
            setButton(52, GuiItemBuilder.of(UiIcons.resolve(resolver, UiIcons.ARROW_NEXT))
                .name("<aqua>Halaman Berikutnya ▶</aqua>").build(),
                e -> { page++; open(player); });
        }

        if (!customOverlay) {
            fillBackground(Material.BLACK_STAINED_GLASS_PANE);
        }
    }

    private void tradeTrophy(Player player, EligibleTrophy entry, double fee) {
        if (busy) return;
        EconomyProvider econ = plugin.getHookManager().economy();
        boolean needsEmptySlot = !entry.fromInventory() || entry.invSlot() == 40;
        if (needsEmptySlot && player.getInventory().firstEmpty() == -1) {
            sendMsg(player, "<red>Inventory penuh! Kosongkan 1 slot untuk menerima Trophy Decor.</red>");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
            return;
        }
        if (fee > 0.0) {
            if (!econ.isAvailable()) {
                sendMsg(player, "<yellow>Plugin ekonomi (Vault + EssentialsX/CMI) belum aktif di server.</yellow>");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
                return;
            }
            if (!econ.has(player, fee)) {
                sendMsg(player, "<red>Uang tidak cukup! Biaya taxidermy: <gold>" + econ.format(fee) + "</gold>.</red>");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
                return;
            }
            // Potong biaya Vault TERLEBIH DAHULU; jika ikan gagal diambil, langsung refund agar ikan langka tidak pernah hilang!
            if (!econ.withdraw(player, fee)) {
                sendMsg(player, "<red>Transaksi Vault gagal.</red>");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
                return;
            }
        }

        if (entry.fromInventory()) {
            if (!plugin.getPhysicalFishService().removeExact(player.getInventory(), entry.invSlot(), entry.physicalUid())) {
                if (fee > 0.0) econ.deposit(player, fee);
                open(player);
                return;
            }
            deliverTrophy(player, entry);
            return;
        }

        busy = true;
        plugin.getFishNetService().consumeFishAtomic(player, profile, List.of(entry.fish().catchId()))
            .whenComplete((consumed, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                busy = false;
                if (err != null || consumed == null || consumed.isEmpty()) {
                    if (fee > 0.0) econ.deposit(player, fee);
                    if (player.isOnline()) open(player);
                    return;
                }
                if (!player.isOnline()) {
                    if (fee > 0.0) econ.deposit(player, fee);
                    plugin.getFishNetService().restoreFishAsync(profile.uuid(), consumed.get(0));
                    return;
                }
                deliverTrophy(player, entry);
            }));
    }

    private void deliverTrophy(Player player, EligibleTrophy entry) {
        ItemStack trophyItem = plugin.getTrophyItemService().buildTrophyItem(entry.def(), entry.fish(), entry.catcherName());
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(trophyItem);
        for (ItemStack extra : leftover.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), extra);
        }
        sendMsg(player, "<gold><bold>★ Trophy dibuat!</bold></gold> " + entry.def().displayName()
            + " <gray>(" + entry.fish().formattedWeight() + ") masuk ke inventory kamu!</gray>");
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.15f);
        open(player);
    }

    private void sendMsg(Player player, String body) {
        Messages msg = plugin.getConfigManager().messages();
        player.sendMessage(msg.parse(msg.raw("prefix", "") + body));
    }

    private static int gridSlotFor(int idx) {
        int row = idx / 7;
        int col = idx % 7;
        return (row + 1) * 9 + (col + 1);
    }
}
