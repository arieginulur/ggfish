package id.gukgukcraft.ggfish.engine.loot;

import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.config.model.Enums.DepthLayer;
import id.gukgukcraft.ggfish.mechanics.rig.RigItemService;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Menyimpan &amp; memutar cepat target kedalaman ({@code SHALLOW → MID → DEEP}) sebelum melempar:
 * <ul>
 *     <li>Java: tekan {@code [F]} ({@link PlayerSwapHandItemsEvent}) saat memegang Alat Pancing</li>
 *     <li>Bedrock &amp; alternatif: {@code Sneak + Left-Click} saat memegang Alat Pancing</li>
 * </ul>
 * Dilengkapi auto-clamp ke dasar air aktual agar pemain tidak pernah zonk.
 */
public final class DepthSelector implements Listener {

    private final ConcurrentHashMap<UUID, DepthLayer> selected = new ConcurrentHashMap<>();
    private final RigItemService rigItems;
    private final ConfigManager configManager;
    private Predicate<UUID> inActiveMinigame = uuid -> false;

    public DepthSelector(RigItemService rigItems, ConfigManager configManager) {
        this.rigItems = rigItems;
        this.configManager = configManager;
    }

    public void setMinigameActiveCheck(Predicate<UUID> check) {
        this.inActiveMinigame = check == null ? uuid -> false : check;
    }

    public DepthLayer getSelected(UUID uuid) {
        return selected.getOrDefault(uuid, DepthLayer.MID);
    }

    /** Auto-clamp pilihan depth pemain agar tidak melebihi kedalaman air sebenarnya. */
    public DepthLayer resolveEffective(UUID uuid, int actualWaterDepth) {
        DepthLayer chosen = getSelected(uuid);
        DepthLayer maxAvailable = DepthLayer.fromDepth(Math.max(1, actualWaterDepth));
        return chosen.ordinal() > maxAvailable.ordinal() ? maxAvailable : chosen;
    }

    public DepthLayer cycle(Player player) {
        DepthLayer current = getSelected(player.getUniqueId());
        DepthLayer next = switch (current) {
            case SHALLOW -> DepthLayer.MID;
            case MID -> DepthLayer.DEEP;
            case DEEP -> DepthLayer.SHALLOW;
        };
        selected.put(player.getUniqueId(), next);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
        player.sendActionBar(configManager.messages().parse(
            "<aqua>Target Depth:</aqua> <white><bold>" + depthLabel(next) + "</bold></white>"
        ));
        return next;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        if (inActiveMinigame.test(player.getUniqueId())) return;
        if (!rigItems.isEquippedRod(player.getInventory().getItemInMainHand())) return;

        event.setCancelled(true);
        cycle(player);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSneakLeftClick(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_AIR && action != Action.LEFT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        if (!player.isSneaking()) return;
        if (inActiveMinigame.test(player.getUniqueId())) return;
        if (!rigItems.isEquippedRod(player.getInventory().getItemInMainHand())) return;

        event.setCancelled(true);
        cycle(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        selected.remove(event.getPlayer().getUniqueId());
    }

    public static String depthLabel(DepthLayer layer) {
        return switch (layer) {
            case SHALLOW -> "SHALLOW (1-2m)";
            case MID -> "MID (3-6m)";
            case DEEP -> "DEEP (7m+)";
        };
    }
}
