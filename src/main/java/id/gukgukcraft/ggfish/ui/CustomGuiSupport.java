package id.gukgukcraft.ggfish.ui;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.Optional;

/**
 * Helper terpadu untuk seluruh 9 Full-Dark Custom Chest GUI Overlay bergaya Fishing Planet (Java + ItemsAdder)
 * sekaligus fallback bersih &amp; 1-tap untuk pemain Bedrock / server tanpa ItemsAdder pack.
 */
public final class CustomGuiSupport {

    public enum SuiteTab {
        HUB("ggfish:gui_hub", "main-menu"),
        WORKBENCH("ggfish:gui_workbench", "workbench"),
        FISHNET("ggfish:gui_fishnet", "fish-net"),
        BAITBAG("ggfish:gui_baitbag", "bait-bag"),
        FORECAST("ggfish:gui_forecast", "forecast"),
        BESTIARY("ggfish:gui_bestiary", "bestiary"),
        MISSIONS("ggfish:gui_missions", "missions"),
        PROFILE("ggfish:gui_profile", "profile"),
        SETTINGS("ggfish:gui_settings", "settings"),
        NPC_TACKLE("ggfish:gui_npc_tackle", "npc-tackle"),
        NPC_MERCHANT("ggfish:gui_npc_merchant", "npc-merchant"),
        NPC_TROPHY("ggfish:gui_npc_trophy", "npc-trophy");

        private final String fontImageId;
        private final String messageTitleKey;

        SuiteTab(String fontImageId, String messageTitleKey) {
            this.fontImageId = fontImageId;
            this.messageTitleKey = messageTitleKey;
        }

        public String fontImageId() { return fontImageId; }
        public String messageTitleKey() { return messageTitleKey; }
    }

    private CustomGuiSupport() {}

    /** Mengembalikan {@code true} HANYA jika pemain Java dan ItemsAdder FontImage overlay tersedia. */
    public static boolean hasOverlay(GGFish plugin, Player player, SuiteTab tab) {
        if (plugin.getHookManager().platform().isBedrock(player)) return false;
        return plugin.getHookManager().fonts().exists(tab.fontImageId());
    }

    /** Membangun judul Inventory: glyph ItemsAdder (-8px, warna WHITE agar tidak redup) untuk Java, atau teks bersih untuk Bedrock. */
    public static Component resolveTitle(GGFish plugin, Player player, SuiteTab tab) {
        boolean bedrock = plugin.getHookManager().platform().isBedrock(player);
        if (!bedrock) {
            Optional<String> shifted = plugin.getHookManager().fonts().shiftedGlyph(tab.fontImageId(), -8);
            if (shifted.isPresent()) {
                return Component.text(shifted.get(), NamedTextColor.WHITE);
            }
        }
        return plugin.getConfigManager().messages().guiTitle(tab.messageTitleKey(), bedrock);
    }

    /** Memasang 5 tab navigasi seragam pada Row 0, Slots 4..8 sesuai peta piksel seluruh GUI texture. */
    public static void renderTopTabs(
        MenuHolder menu,
        GGFish plugin,
        Player player,
        PlayerProfile profile,
        SuiteTab activeTab
    ) {
        ItemResolver r = plugin.getHookManager().items();

        menu.setButton(4, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.WORKBENCH))
            .name((activeTab == SuiteTab.WORKBENCH ? "<green><bold>▶ " : "<yellow>") + "Workbench" + (activeTab == SuiteTab.WORKBENCH ? "</bold></green>" : "</yellow>"))
            .line("<gray>Rod Locker & Perakitan Rig</gray>")
            .glint(activeTab == SuiteTab.WORKBENCH)
            .build(),
            e -> switchTab(plugin, player, profile, activeTab, SuiteTab.WORKBENCH));

        boolean physical = plugin.getConfigManager().settings().fishStorage().isPhysical();
        int invPhys = physical ? plugin.getPhysicalFishService().scanInventory(player.getInventory()).size() : 0;
        String netSub = physical
            ? "<gray>Fish Net (<white>" + profile.fishNet().size() + "</white>) · Inv (<aqua>" + invPhys + "</aqua>)</gray>"
            : "<gray>Tangkapan Virtual (<white>" + profile.fishNet().size() + "</white>)</gray>";
        menu.setButton(5, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.FISHNET))
            .name((activeTab == SuiteTab.FISHNET ? "<green><bold>▶ " : "<aqua>") + "Fish Net" + (activeTab == SuiteTab.FISHNET ? "</bold></green>" : "</aqua>"))
            .line(netSub)
            .glint(activeTab == SuiteTab.FISHNET)
            .build(),
            e -> switchTab(plugin, player, profile, activeTab, SuiteTab.FISHNET));

        menu.setButton(6, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.BAITBAG))
            .name((activeTab == SuiteTab.BAITBAG ? "<green><bold>▶ " : "<green>") + "Bait Bag" + (activeTab == SuiteTab.BAITBAG ? "</bold></green>" : "</green>"))
            .line("<gray>Stok Umpan & Auto-Refill</gray>")
            .glint(activeTab == SuiteTab.BAITBAG)
            .build(),
            e -> switchTab(plugin, player, profile, activeTab, SuiteTab.BAITBAG));

        menu.setButton(7, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.FORECAST))
            .name((activeTab == SuiteTab.FORECAST ? "<green><bold>▶ " : "<yellow>") + "Forecast" + (activeTab == SuiteTab.FORECAST ? "</bold></green>" : "</yellow>"))
            .line("<gray>Grafik Peak Hour 5 Hari</gray>")
            .glint(activeTab == SuiteTab.FORECAST)
            .build(),
            e -> switchTab(plugin, player, profile, activeTab, SuiteTab.FORECAST));

        menu.setButton(8, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.BESTIARY))
            .name((activeTab == SuiteTab.BESTIARY ? "<green><bold>▶ " : "<light_purple>") + "Bestiary" + (activeTab == SuiteTab.BESTIARY ? "</bold></green>" : "</light_purple>"))
            .line("<gray>Ensiklopedia & Rekor Server</gray>")
            .glint(activeTab == SuiteTab.BESTIARY)
            .build(),
            e -> switchTab(plugin, player, profile, activeTab, SuiteTab.BESTIARY));
    }

    /** Memasang tombol lebar HUB MENU pada daftar slot yang terlukis di texture. */
    public static void renderHubMenuButton(
        MenuHolder menu,
        GGFish plugin,
        Player player,
        PlayerProfile profile,
        boolean customOverlay,
        int... slots
    ) {
        ItemResolver r = plugin.getHookManager().items();
        for (int i = 0; i < slots.length; i++) {
            int s = slots[i];
            menu.setButton(s, GuiItemBuilder.of(UiIcons.paintedOr(r, customOverlay, i == 0 ? UiIcons.ARROW_PREV : UiIcons.TRANSPARENT))
                .name("<yellow><bold>◀ Kembali ke GGFish Hub</bold></yellow>")
                .line("<gray>Buka menu utama (Missions, Profile, Settings).</gray>")
                .build(),
                e -> {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.1f);
                    new MainMenuGui(plugin, player, profile).open(player);
                });
        }
    }

    private static void switchTab(GGFish plugin, Player player, PlayerProfile profile, SuiteTab current, SuiteTab target) {
        if (current == target) return;
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
        switch (target) {
            case HUB -> new MainMenuGui(plugin, player, profile).open(player);
            case WORKBENCH -> new RigWorkbenchGui(plugin, player, profile).open(player);
            case FISHNET -> new FishNetGui(plugin, player, profile).open(player);
            case BAITBAG -> new BaitBagGui(plugin, player, profile).open(player);
            case FORECAST -> new ForecastGui(plugin, player, profile).open(player);
            case BESTIARY -> new BestiaryGui(plugin, player, profile).open(player);
            case MISSIONS -> new MissionsGui(plugin, player, profile).open(player);
            case PROFILE -> new ProfileBadgesGui(plugin, player, profile).open(player);
            case SETTINGS -> new SettingsGui(plugin, player, profile).open(player);
            case NPC_TACKLE, NPC_MERCHANT, NPC_TROPHY -> new MainMenuGui(plugin, player, profile).open(player);
        }
    }
}
