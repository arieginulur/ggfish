package id.gukgukcraft.ggfish.engine.zone;

import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.config.model.Enums.DepthLayer;
import id.gukgukcraft.ggfish.database.PlayerDataCache;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.engine.event.EventManager;
import id.gukgukcraft.ggfish.engine.forecast.ForecastService;
import id.gukgukcraft.ggfish.engine.loot.DepthSelector;
import id.gukgukcraft.ggfish.mechanics.rig.RigItemService;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * Task periodik (10 ticks sync) yang menampilkan ActionBar info zona, kedalaman air,
 * status Boat/Nautilus, serta peringatan Soft-Gate saat pemain memegang Equipped Rod.
 * Menggunakan Clean Unicode agar 100% terbaca rapi di Java maupun Bedrock.
 */
public final class ZoneActionBarTask implements Runnable {

    private final ZoneEngine zoneEngine;
    private final DepthSelector depthSelector;
    private final ForecastService forecastService;
    private final RigItemService rigItems;
    private final PlayerDataCache playerCache;
    private final ConfigManager configManager;
    private EventManager eventManager;
    private Predicate<UUID> suppressCheck = uuid -> false;

    public ZoneActionBarTask(
        ZoneEngine zoneEngine,
        DepthSelector depthSelector,
        ForecastService forecastService,
        RigItemService rigItems,
        PlayerDataCache playerCache,
        ConfigManager configManager
    ) {
        this.zoneEngine = zoneEngine;
        this.depthSelector = depthSelector;
        this.forecastService = forecastService;
        this.rigItems = rigItems;
        this.playerCache = playerCache;
        this.configManager = configManager;
    }

    public void setEventManager(EventManager eventManager) {
        this.eventManager = eventManager;
    }

    public void setSuppressCheck(Predicate<UUID> suppressCheck) {
        this.suppressCheck = suppressCheck == null ? uuid -> false : suppressCheck;
    }

    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (suppressCheck.test(player.getUniqueId())) continue;
            if (!rigItems.isEquippedRod(player.getInventory().getItemInMainHand())) continue;

            int level = playerCache.get(player.getUniqueId())
                .map(PlayerProfile::fishingLevel)
                .orElse(1);

            Location previewLoc = zoneEngine.findPreviewWater(player);
            ZoneResult result = zoneEngine.evaluate(player, previewLoc, level);
            DepthLayer effective = result.water().inWater()
                ? depthSelector.resolveEffective(player.getUniqueId(), result.water().depth())
                : depthSelector.getSelected(player.getUniqueId());
            player.sendActionBar(formatActionBar(player, previewLoc, result, effective));
        }
    }

    private Component formatActionBar(Player player, Location previewLoc, ZoneResult result, DepthLayer effectiveDepth) {
        if (eventManager != null) {
            var insideHunt = eventManager.findHuntEventAt(previewLoc)
                .or(() -> eventManager.findHuntEventAt(player.getLocation()));
            if (insideHunt.isPresent()) {
                var ae = insideHunt.get();
                String stock = ae.definition().hasCatchLimit()
                    ? " <dark_gray>|</dark_gray> <red>Sisa " + ae.remainingCatches().get() + "</red>"
                    : "";
                return configManager.messages().parse(
                    "<aqua>🌊</aqua> " + ae.definition().displayName()
                        + " <green>(Dalam Area)</green> <dark_gray>|</dark_gray> <yellow>" + ae.formattedRemaining() + "</yellow>" + stock
                );
            }
        }
        String zoneText = result.hasZone()
            ? result.zone().displayName()
            : "<gray>Perairan Bebas</gray>";

        WaterEnvironment water = result.water();
        String depthText = water.inWater()
            ? "<aqua>" + water.depth() + "m</aqua> <dark_gray>[" + effectiveDepth.name() + "]</dark_gray>"
            : "<dark_gray>[" + effectiveDepth.name() + "]</dark_gray>";

        String mountText = water.onAquaticMount()
            ? "<green>Ya</green>"
            : "<gray>Tidak</gray>";

        ForecastService.SlotForecast fc = forecastService.currentForecast(result.zone());

        StringBuilder sb = new StringBuilder();
        sb.append("<white>📍</white> ").append(zoneText)
            .append(" <dark_gray>|</dark_gray> <aqua>🌊</aqua> ").append(depthText)
            .append(" <dark_gray>|</dark_gray> <yellow>⛵</yellow> ").append(mountText)
            .append(" <dark_gray>|</dark_gray> <gray>📈</gray> ").append(fc.level().styledLabel());

        if (result.isBlocked()) {
            sb.append(" <dark_gray>|</dark_gray> <red>✖ ").append(shortStatus(result)).append("</red>");
        } else {
            boolean showedHunt = false;
            if (eventManager != null) {
                var nearest = eventManager.findNearestHuntEvent(player.getLocation());
                if (nearest.isPresent()) {
                    double dist = nearest.get().horizontalDistanceTo(player.getLocation());
                    if (dist <= 300.0) {
                        sb.append(" <dark_gray>|</dark_gray> <red>🦈 Hunt: ").append((int) Math.round(dist)).append("m</red>");
                        showedHunt = true;
                    }
                }
            }
            if (!showedHunt && result.underRecommendedLevel() && result.hasZone()) {
                sb.append(" <dark_gray>|</dark_gray> <gold>⚠ Rec. Lv ")
                    .append(result.zone().recommendedLevel()).append("+</gold>");
            }
        }

        return configManager.messages().parse(sb.toString());
    }

    private static String shortStatus(ZoneResult r) {
        if (r.levelGateBlocked()) return "Locked Lv " + r.zone().recommendedLevel() + "+";
        if (r.missingBoat()) return "Wajib Boat";
        if (r.failsSkyLight()) return "Butuh Langit Terbuka";
        if (r.failsOpenWater()) return "Bukan Open Water";
        if (r.failsMinDepth()) return "Air Terlalu Dangkal";
        return "Diblokir";
    }
}
