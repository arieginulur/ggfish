package id.gukgukcraft.ggfish.ui;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.PlayerSettingsEnums.CatchMode;
import id.gukgukcraft.ggfish.database.model.PlayerSettingsEnums.ControlMode;
import id.gukgukcraft.ggfish.database.model.PlayerSettingsEnums.EventAlertMode;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import id.gukgukcraft.ggfish.ui.CustomGuiSupport.SuiteTab;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/**
 * GUI Pengaturan Memancing per pemain (54-slot 1:1 dengan {@code settings.png}, 1-tap Java &amp; Bedrock).
 */
public final class SettingsGui extends MenuHolder {

    private final GGFish plugin;
    private final PlayerProfile profile;
    private final boolean customOverlay;

    public SettingsGui(GGFish plugin, Player player, PlayerProfile profile) {
        super(6, CustomGuiSupport.resolveTitle(plugin, player, SuiteTab.SETTINGS));
        this.plugin = plugin;
        this.profile = profile;
        this.customOverlay = CustomGuiSupport.hasOverlay(plugin, player, SuiteTab.SETTINGS);
    }

    @Override
    protected void render(Player player) {
        boolean bedrock = plugin.getHookManager().platform().isBedrock(player);
        ItemResolver r = plugin.getHookManager().items();

        // Row 0, Slots 4..8: Unified 5 Suite Tabs
        CustomGuiSupport.renderTopTabs(this, plugin, player, profile, SuiteTab.SETTINGS);

        // Card 1 (Col 2 -> Slots 20 & 29): Catch Mode (AUTO_KEEP vs AUTO_RELEASE +35% XP)
        boolean autoKeep = profile.catchMode() == CatchMode.AUTO_KEEP;
        boolean physicalMode = plugin.getConfigManager().settings().fishStorage().isPhysical();
        Runnable toggleCatch = () -> {
            profile.setCatchMode(autoKeep ? CatchMode.AUTO_RELEASE : CatchMode.AUTO_KEEP);
            plugin.getPlayerDataCache().saveProfileAsync(profile);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
            open(player);
        };
        setButton(20, GuiItemBuilder.of(UiIcons.resolve(r, autoKeep ? UiIcons.FISHNET : UiIcons.RELEASE))
            .name("<aqua><bold>Mode Tangkapan</bold></aqua>")
            .line("<gray>Saat ini: " + (autoKeep ? "<green>AUTO KEEP</green>" : "<gold>AUTO RELEASE (+35% XP)</gold>") + "</gray>")
            .line(physicalMode
                ? "<gray>AUTO KEEP: masuk Fish Net → overflow Ikan Fisik ke Inv.</gray>"
                : "<gray>AUTO KEEP: ikan otomatis masuk Fish Net.</gray>")
            .line("<gray>AUTO RELEASE: langsung dilepas demi <yellow>+35% XP</yellow>.</gray>")
            .build(),
            e -> toggleCatch.run());
        setButton(29, GuiItemBuilder.of(UiIcons.resolve(r, autoKeep ? UiIcons.TOGGLE_ON : UiIcons.TOGGLE_OFF))
            .name(autoKeep ? "<green><bold>AUTO KEEP</bold></green>" : "<gold><bold>AUTO RELEASE (+35% XP)</bold></gold>")
            .line("<yellow>▶ Klik untuk mengganti mode</yellow>")
            .build(),
            e -> toggleCatch.run());

        // Card 2 (Col 4 -> Slots 22 & 31): Trophy Safeguard
        boolean protect = profile.protectTrophy();
        Runnable toggleProtect = () -> {
            profile.setProtectTrophy(!protect);
            plugin.getPlayerDataCache().saveProfileAsync(profile);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
            open(player);
        };
        setButton(22, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.TROPHY_PLAQUE))
            .name("<gold><bold>Trophy Safeguard</bold></gold>")
            .line("<gray>Saat <white>ON</white>, ikan <gold>TROPHY</gold> & <light_purple>UNIQUE</light_purple></gray>")
            .line("<gray>tetap disimpan ke Fish Net meski Auto-Release aktif.</gray>")
            .glint(protect)
            .build(),
            e -> toggleProtect.run());
        setButton(31, GuiItemBuilder.of(UiIcons.resolve(r, protect ? UiIcons.TOGGLE_ON : UiIcons.TOGGLE_OFF))
            .name("<gold><bold>Safeguard:</bold></gold> " + (protect ? "<green><bold>ON</bold></green>" : "<red><bold>OFF</bold></red>"))
            .line("<yellow>▶ Klik untuk toggle</yellow>")
            .build(),
            e -> toggleProtect.run());

        // Card 3 (Col 6 -> Slots 24 & 33): Minigame Control Mode (AUTO / SNEAK / LEFT_CLICK)
        ControlMode current = profile.controlMode();
        ControlMode effective = profile.effectiveControlMode(bedrock);
        Runnable cycleControl = () -> {
            ControlMode next = switch (current) {
                case AUTO -> ControlMode.SNEAK;
                case SNEAK -> ControlMode.LEFT_CLICK;
                case LEFT_CLICK -> ControlMode.AUTO;
            };
            profile.setControlMode(next);
            plugin.getPlayerDataCache().saveProfileAsync(profile);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
            open(player);
        };
        setButton(24, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.SETTINGS))
            .name("<yellow><bold>Kontrol Minigame</bold></yellow>")
            .line("<gray>Platform terdeteksi: <aqua>" + (bedrock ? "Bedrock" : "Java") + "</aqua></gray>")
            .line("<gray>Kontrol aktif saat ini: <green>" + effective.name() + "</green></gray>")
            .line("<gray>AUTO: Java = Hold Shift, Bedrock = Tap/Click</gray>")
            .build(),
            e -> cycleControl.run());
        setButton(33, GuiItemBuilder.of(UiIcons.resolve(r, current == ControlMode.AUTO ? UiIcons.TOGGLE_ON : UiIcons.BALANCE_WARN))
            .name("<yellow><bold>Mode:</bold></yellow> <white><bold>" + current.name() + "</bold></white>")
            .line("<yellow>▶ Klik untuk ganti (AUTO → SNEAK → LEFT_CLICK)</yellow>")
            .build(),
            e -> cycleControl.run());

        // Row 5, Slots 45..47: Wide HUB MENU button
        CustomGuiSupport.renderHubMenuButton(this, plugin, player, profile, customOverlay, 45, 46, 47);

        // Row 5, Slots 48..53: Event Alert Notification Mode (ACTIVE_ONLY -> ALL -> OFF)
        EventAlertMode alertMode = profile.eventAlertMode();
        for (int s : new int[]{48, 49, 50, 51, 52, 53}) {
            setButton(s, GuiItemBuilder.of(UiIcons.paintedOr(r, customOverlay, s == 50 ? UiIcons.DEMAND : UiIcons.TRANSPARENT))
                .name("<aqua><bold>Notifikasi Event:</bold></aqua> <white><bold>" + alertMode.name() + "</bold></white>")
                .line("<gray>ACTIVE_ONLY: Event rutin hanya tampil saat sedang memancing.</gray>")
                .line("<gray>ALL: Terima semua pengumuman event memancing.</gray>")
                .line("<gray>OFF: Bisukan seluruh pengumuman event di chat.</gray>")
                .blankLine()
                .line("<yellow>▶ Klik untuk mengganti mode notifikasi</yellow>")
                .build(),
                e -> {
                    EventAlertMode next = switch (alertMode) {
                        case ACTIVE_ONLY -> EventAlertMode.ALL;
                        case ALL -> EventAlertMode.OFF;
                        case OFF -> EventAlertMode.ACTIVE_ONLY;
                    };
                    profile.setEventAlertMode(next);
                    plugin.getPlayerDataCache().saveProfileAsync(profile);
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    open(player);
                });
        }

        if (!customOverlay) {
            fillBackground(Material.BLACK_STAINED_GLASS_PANE);
        }
    }
}
