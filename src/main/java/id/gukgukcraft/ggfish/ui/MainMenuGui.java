package id.gukgukcraft.ggfish.ui;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.ContentRegistry;
import id.gukgukcraft.ggfish.config.model.BadgeDefinition;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import id.gukgukcraft.ggfish.mechanics.rig.RigItemService;
import id.gukgukcraft.ggfish.mechanics.storage.BaitBagTier;
import id.gukgukcraft.ggfish.mechanics.storage.FishNetTier;
import id.gukgukcraft.ggfish.ui.CustomGuiSupport.SuiteTab;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/**
 * Central Hub GUI ({@code /fish} / {@code /fish menu}, 54-slot 1:1 dengan {@code hub.png}).
 * Otomatis memakai Full-Dark Overlay pada Java + ItemsAdder dan layout bersih pada Bedrock.
 */
public final class MainMenuGui extends MenuHolder {

    private final GGFish plugin;
    private final PlayerProfile profile;
    private final boolean customOverlay;

    public MainMenuGui(GGFish plugin, Player player, PlayerProfile profile) {
        super(6, CustomGuiSupport.resolveTitle(plugin, player, SuiteTab.HUB));
        this.plugin = plugin;
        this.profile = profile;
        this.customOverlay = CustomGuiSupport.hasOverlay(plugin, player, SuiteTab.HUB);
    }

    @Override
    protected void render(Player player) {
        ContentRegistry reg = plugin.getConfigManager().registry();
        ItemResolver r = plugin.getHookManager().items();
        FishNetTier netTier = FishNetTier.ofLevel(profile.fishNetLevel());
        BaitBagTier bagTier = BaitBagTier.ofLevel(profile.baitBagLevel());

        long claimableMissions = reg.missions().keySet().stream()
            .map(profile::missionProgress)
            .filter(m -> m.isCompleted() && !m.isClaimed())
            .count();

        long regularTotal = reg.fish().values().stream().filter(f -> !f.eventOnly()).count();
        long regularUnlocked = reg.fish().values().stream()
            .filter(f -> !f.eventOnly() && profile.bestiaryEntry(f.id()).isPresent())
            .count();

        String activeBadge = profile.activeBadgeId() == null
            ? "<dark_gray>Belum dipasang</dark_gray>"
            : reg.badge(profile.activeBadgeId()).map(BadgeDefinition::displayText).orElse(profile.activeBadgeId());

        // Row 1 (10, 12, 14, 16): RIG, NET, BAIT, TIME
        setButton(10, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.WORKBENCH))
            .name("<yellow><bold>Rod Locker & Workbench</bold></yellow>")
            .line("<gray>Rakit Rod, Reel, Line, Hook/Lure, & Bait.</gray>")
            .line("<gray>Preset Aktif: <white>Rig #" + profile.activeRigSlot() + "</white></gray>")
            .blankLine()
            .line("<yellow>▶ Klik untuk membuka</yellow>")
            .build(),
            e -> openSub(player, new RigWorkbenchGui(plugin, player, profile)));

        boolean physicalMode = plugin.getConfigManager().settings().fishStorage().isPhysical();
        int invPhysical = physicalMode ? plugin.getPhysicalFishService().scanInventory(player.getInventory()).size() : 0;
        GuiItemBuilder netCard = GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.FISHNET))
            .name("<aqua><bold>Fish Net</bold></aqua> <gray>(Tier Lv " + netTier.level() + ")</gray>")
            .line("<gray>Fish Net : <white>" + profile.fishNet().size() + " ekor</white> <dark_gray>("
                + String.format("%.1f / %.0f kg", profile.fishNetTotalWeightKg(), netTier.maxTotalWeightKg()) + ")</dark_gray></gray>");
        if (physicalMode) {
            netCard.line("<gray>Inventory: <aqua>" + invPhysical + " ekor</aqua> <dark_gray>(Ikan Fisik)</dark_gray></gray>");
        }
        netCard.blankLine().line("<yellow>▶ Klik untuk membuka</yellow>");
        setButton(12, netCard.build(),
            e -> openSub(player, new FishNetGui(plugin, player, profile)));

        setButton(14, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.BAITBAG))
            .name("<green><bold>Bait Bag</bold></green> <gray>(Tier Lv " + bagTier.level() + ")</gray>")
            .line("<gray>Stok Umpan: <white>" + profile.baitBag().size() + " / " + bagTier.maxBaitTypes() + " jenis</white></gray>")
            .line("<gray>Auto-Refill: <green>Aktif</green></gray>")
            .blankLine()
            .line("<yellow>▶ Klik untuk membuka</yellow>")
            .build(),
            e -> openSub(player, new BaitBagGui(plugin, player, profile)));

        setButton(16, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.FORECAST))
            .name("<aqua><bold>Fishing Forecast</bold></aqua>")
            .line("<gray>Jam Server: <white>Day #" + plugin.getFishingClock().fishingDay()
                + " · " + plugin.getFishingClock().formattedClockTime() + "</white></gray>")
            .line("<gray>Lihat grafik <aqua>Peak Hour</aqua> 5 hari ke depan.</gray>")
            .blankLine()
            .line("<yellow>▶ Klik untuk melihat Forecast</yellow>")
            .build(),
            e -> openSub(player, new ForecastGui(plugin, player, profile)));

        // Row 3 (28, 30, 32, 34): BOOK, QUEST, BADGE, OPT
        setButton(28, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.BESTIARY))
            .name("<gold><bold>Bestiary & Global Records</bold></gold>")
            .line("<gray>Spesies Ditemukan: <white>" + regularUnlocked + " / " + regularTotal + "</white></gray>")
            .line("<gray>Lihat Personal Best & Rekor Server.</gray>")
            .blankLine()
            .line("<yellow>▶ Klik untuk membuka</yellow>")
            .build(),
            e -> openSub(player, new BestiaryGui(plugin, player, profile)));

        setButton(30, GuiItemBuilder.of(UiIcons.resolve(r, claimableMissions > 0 ? UiIcons.CLAIM : UiIcons.MISSIONS))
            .name("<green><bold>Zone Missions</bold></green>" + (claimableMissions > 0
                ? " <gold><bold>(" + claimableMissions + " Klaim!)</bold></gold>" : ""))
            .line("<gray>Selesaikan misi per zona untuk XP, uang,</gray>")
            .line("<gray>dan <gold>Achievement Badges</gold>.</gray>")
            .blankLine()
            .line("<yellow>▶ Klik untuk membuka</yellow>")
            .glint(claimableMissions > 0)
            .build(),
            e -> openSub(player, new MissionsGui(plugin, player, profile)));

        setButton(32, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.PROFILE))
            .name("<light_purple><bold>Profile & Badges</bold></light_purple>")
            .line("<gray>Level: <green>Lv " + profile.fishingLevel() + "</green> <dark_gray>|</dark_gray> <gray>Caught: <white>" + profile.totalCaught() + "</white></gray>")
            .line("<gray>Badge Aktif: </gray>" + activeBadge)
            .blankLine()
            .line("<yellow>▶ Klik untuk atur Badge</yellow>")
            .build(),
            e -> openSub(player, new ProfileBadgesGui(plugin, player, profile)));

        setButton(34, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.SETTINGS))
            .name("<yellow><bold>Fishing Settings</bold></yellow>")
            .line("<gray>Auto-Keep / Auto-Release, Trophy Safeguard,</gray>")
            .line("<gray>dan Kontrol Minigame (Java/Bedrock).</gray>")
            .blankLine()
            .line("<yellow>▶ Klik untuk membuka</yellow>")
            .build(),
            e -> openSub(player, new SettingsGui(plugin, player, profile)));

        // Row 5, Slots 45..47: Wide EQUIP ROD button (100% clean transparent overlay on hub.png)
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
                            plugin.getConfigManager().messages().send(player, "rig.equipped",
                                Placeholder.unparsed("slot", String.valueOf(profile.activeRigSlot())));
                            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.9f, 1.1f);
                            player.closeInventory();
                        }
                        case UPDATED_IN_PLACE -> {
                            plugin.getConfigManager().messages().send(player, "rig.updated",
                                Placeholder.unparsed("slot", String.valueOf(profile.activeRigSlot())));
                            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.9f, 1.2f);
                            player.closeInventory();
                        }
                        case NO_ROD_IN_RIG -> plugin.getConfigManager().messages().send(player, "rig.no-rod-selected");
                        case INVENTORY_FULL -> plugin.getConfigManager().messages().send(player, "rig.inventory-full");
                    }
                });
        }

        // Row 5, Slot 48: Unequip Rod (dedicated square slot)
        setButton(48, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.UNEQUIP))
            .name("<gold><bold>Unequip Rod</bold></gold>")
            .line("<gray>Simpan kembali Alat Pancing dari inventory.</gray>")
            .build(),
            e -> {
                if (plugin.getMinigameManager() != null) {
                    plugin.getMinigameManager().cancelSession(player.getUniqueId(), true);
                }
                if (plugin.getRigItemService().unequipRod(player)) {
                    plugin.getConfigManager().messages().send(player, "rig.unequipped");
                    player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_GENERIC, 0.8f, 0.9f);
                    open(player);
                } else {
                    plugin.getConfigManager().messages().send(player, "rig.not-equipped");
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                }
            });

        // Row 5, Slot 53: Close (custom dark-crimson X icon)
        setButton(53, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.CLOSE))
            .name("<red><bold>Tutup</bold></red>")
            .build(),
            e -> player.closeInventory());

        if (!customOverlay) {
            fillBackground(Material.BLACK_STAINED_GLASS_PANE);
        }
    }

    private static void openSub(Player player, MenuHolder next) {
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
        next.open(player);
    }
}
