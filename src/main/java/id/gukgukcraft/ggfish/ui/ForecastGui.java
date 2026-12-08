package id.gukgukcraft.ggfish.ui;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.ContentRegistry;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.config.model.HarbourDefinition;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.engine.forecast.ForecastService;
import id.gukgukcraft.ggfish.engine.forecast.ForecastService.ActivityLevel;
import id.gukgukcraft.ggfish.engine.forecast.ForecastService.SlotForecast;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import id.gukgukcraft.ggfish.ui.CustomGuiSupport.SuiteTab;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Deterministic Forecast Bar Chart (54-slot 1:1 dengan {@code forecast.png}):
 * Row 0 = Day Switcher &amp; Top Tabs; Row 1 = Peak &amp; Harbour Demand; Rows 2–3 = 12 Slot AM/PM.
 */
public final class ForecastGui extends MenuHolder {

    private static final int[] CHART_SLOTS = {
        19, 20, 21, 22, 23, 24,
        28, 29, 30, 31, 32, 33
    };

    private final GGFish plugin;
    private final PlayerProfile profile;
    private final boolean customOverlay;
    private final List<ZoneDefinition> zones;
    private final List<HarbourDefinition> harbours;
    private int zoneIndex;
    private int harbourIndex;
    private int dayOffset;

    public ForecastGui(GGFish plugin, Player player, PlayerProfile profile) {
        super(6, CustomGuiSupport.resolveTitle(plugin, player, SuiteTab.FORECAST));
        this.plugin = plugin;
        this.profile = profile;
        this.customOverlay = CustomGuiSupport.hasOverlay(plugin, player, SuiteTab.FORECAST);
        this.zones = new ArrayList<>(plugin.getConfigManager().registry().zones().values());
        this.harbours = new ArrayList<>(plugin.getConfigManager().registry().harbours().values());

        ZoneDefinition current = plugin.getZoneEngine().resolveZone(player.getLocation()).orElse(null);
        if (current != null) {
            for (int i = 0; i < zones.size(); i++) {
                if (zones.get(i).id().equals(current.id())) {
                    this.zoneIndex = i;
                    break;
                }
            }
            for (int i = 0; i < harbours.size(); i++) {
                if (harbours.get(i).demandPoolZones().contains(current.id())) {
                    this.harbourIndex = i;
                    break;
                }
            }
        }
    }

    @Override
    protected void render(Player player) {
        ForecastService forecast = plugin.getForecastService();
        ItemResolver r = plugin.getHookManager().items();
        ContentRegistry reg = plugin.getConfigManager().registry();
        ZoneDefinition selectedZone = zones.isEmpty() ? null : zones.get(zoneIndex);
        String zoneLabel = selectedZone != null ? selectedZone.displayName() : "<gray>Perairan Bebas</gray>";
        String dayLabel = dayOffset == 0 ? "Hari Ini" : "+" + dayOffset + " Hari";

        // Row 0, Slots 4..8: Unified 5 Top Tabs
        CustomGuiSupport.renderTopTabs(this, plugin, player, profile, SuiteTab.FORECAST);

        // Row 0, Slots 0..2: Day & Zone Switcher
        setButton(0, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.ARROW_PREV))
            .name("<aqua>◀ Hari Sebelumnya</aqua>")
            .line("<gray>Saat ini: <white>" + dayLabel + "</white></gray>").build(),
            e -> {
                if (dayOffset > 0) {
                    dayOffset--;
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.1f);
                    open(player);
                }
            });

        setButton(1, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.FORECAST))
            .name("<gold><bold>Day #" + (forecast.clock().fishingDay() + dayOffset) + "</bold></gold> <aqua>(" + dayLabel + ")</aqua>")
            .line("<gray>Zona: </gray>" + zoneLabel)
            .line("<gray>Jam Server: <white>" + forecast.clock().formattedClockTime() + "</white></gray>")
            .blankLine()
            .line("<yellow>▶ Klik untuk ganti Zona</yellow>").build(),
            e -> {
                if (!zones.isEmpty()) {
                    zoneIndex = (zoneIndex + 1) % zones.size();
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    open(player);
                }
            });

        setButton(2, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.ARROW_NEXT))
            .name("<aqua>Hari Berikutnya ▶</aqua>")
            .line("<gray>Prediksi hingga <white>+4 Hari</white>.</gray>").build(),
            e -> {
                if (dayOffset < 4) {
                    dayOffset++;
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    open(player);
                }
            });

        // Row 1: Slot 9 (Forecast Status) & Slot 17 (Harbour P1 Daily Demand)
        SlotForecast nowFc = forecast.currentForecast(selectedZone);
        setItem(9, GuiItemBuilder.of(UiIcons.resolve(r, iconFor(nowFc.level())))
            .name("<gold><bold>Aktivitas Sekarang</bold></gold>")
            .line("<gray>Status: </gray>" + nowFc.level().styledLabel() + " <dark_gray>(" + nowFc.scorePct() + "%)</dark_gray>")
            .line("<gray>Bite Speed: <aqua>" + String.format("%.2fx", nowFc.biteSpeedBonus()) + "</aqua></gray>")
            .line("<gray>Weight Mod: <green>" + String.format("%.2fx", nowFc.weightBonus()) + "</green></gray>")
            .build());

        HarbourDefinition selectedHarbour = harbours.isEmpty() ? null : harbours.get(harbourIndex);
        String harbourId = selectedHarbour != null ? selectedHarbour.id() : "P1";
        String harbourLabel = selectedHarbour != null ? selectedHarbour.displayName() : "<gold>Harbour P1</gold>";
        Set<String> demandSpecies = plugin.getHarbourDemandService().getDemandSpecies(harbourId);
        int remQuota = plugin.getHarbourDemandService().getRemainingQuota(player.getUniqueId(), harbourId);
        int maxQuota = plugin.getHarbourDemandService().dailyQuotaLimit();
        int bonusPct = (int) Math.round((plugin.getHarbourDemandService().bonusMultiplier() - 1.0) * 100.0);

        GuiItemBuilder demandCard = GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.DEMAND))
            .name("<gold><bold>Harbour Demand</bold></gold> <gray>(" + harbourId + ")</gray>")
            .line("<gray>Pelabuhan: </gray>" + harbourLabel)
            .line("<gray>Bonus jual <gold>+" + bonusPct + "%</gold> hari ini:</gray>");
        for (String fid : demandSpecies) {
            demandCard.line(" <gold>★</gold> " + reg.fishById(fid).map(FishDefinition::displayName).orElse(fid));
        }
        demandCard.blankLine()
            .line("<gray>Sisa Kuota Hari Ini: <aqua>" + remQuota + " / " + maxQuota + "</aqua></gray>");
        if (harbours.size() > 1) {
            demandCard.line("<yellow>▶ Klik untuk ganti Pelabuhan (" + (harbourIndex + 1) + "/" + harbours.size() + ")</yellow>");
        }
        setButton(17, demandCard.build(), e -> {
            if (harbours.size() > 1) {
                harbourIndex = (harbourIndex + 1) % harbours.size();
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                open(player);
            }
        });

        // Rows 2..3 (Slots 19..24 AM & 28..33 PM): 12-Slot Custom Bar Chart
        SlotForecast[] daySlots = forecast.dayForecast(selectedZone, dayOffset);
        int nowSlot = forecast.clock().currentSlot();
        for (int i = 0; i < 12; i++) {
            SlotForecast sf = daySlots[i];
            boolean isNow = dayOffset == 0 && i == nowSlot;
            setItem(CHART_SLOTS[i], GuiItemBuilder.of(UiIcons.resolve(r, iconFor(sf.level())))
                .name((isNow ? "<gold><bold>▲ NOW · </bold></gold>" : "")
                    + "<white><bold>" + sf.hourRangeLabel() + "</bold></white>")
                .line("<gray>Aktivitas : </gray>" + sf.level().styledLabel() + " <dark_gray>(" + sf.scorePct() + "%)</dark_gray>")
                .line("<gray>Bite Speed: <aqua>" + String.format("%.2fx", sf.biteSpeedBonus()) + "</aqua></gray>")
                .line("<gray>Weight Mod: <green>" + String.format("%.2fx", sf.weightBonus()) + "</green></gray>")
                .glint(isNow || sf.level() == ActivityLevel.PEAK)
                .build());
        }

        // Row 5, Slots 45..47: Wide HUB MENU button (transparent overlay on forecast.png)
        CustomGuiSupport.renderHubMenuButton(this, plugin, player, profile, customOverlay, 45, 46, 47);

        // Row 5, Slots 48..53: Internal Clock Sync & Active World Events strip
        var activeEvents = plugin.getEventManager().activeEvents();
        for (int s : new int[]{48, 49, 50, 51, 52, 53}) {
            GuiItemBuilder info = GuiItemBuilder.of(UiIcons.paintedOr(r, customOverlay, s == 50 ? UiIcons.FORECAST : UiIcons.TRANSPARENT))
                .name("<aqua><bold>Internal Clock & World Events</bold></aqua>")
                .line("<gray>Hari Server: <white>Day #" + forecast.clock().fishingDay() + "</white></gray>")
                .line("<gray>Jam Server : <white>" + forecast.clock().formattedClockTime() + "</white></gray>")
                .blankLine();
            if (activeEvents.isEmpty()) {
                info.line("<dark_gray>Belum ada World Event aktif saat ini.</dark_gray>");
            } else {
                info.line("<gold><bold>★ Event Sedang Berlangsung:</bold></gold>");
                for (var ae : activeEvents) {
                    info.line(" <yellow>• </yellow>" + ae.definition().displayName()
                        + " <aqua>(" + ae.formattedRemaining() + ")</aqua>");
                }
            }
            setItem(s, info.build());
        }

        if (!customOverlay) {
            fillBackground(Material.BLACK_STAINED_GLASS_PANE);
        }
    }

    private static id.gukgukcraft.ggfish.config.model.ItemRef iconFor(ActivityLevel level) {
        return switch (level) {
            case LOW -> UiIcons.FORECAST_LOW;
            case MODERATE -> UiIcons.FORECAST_MED;
            case HIGH -> UiIcons.FORECAST_HIGH;
            case PEAK -> UiIcons.FORECAST_PEAK;
        };
    }
}
