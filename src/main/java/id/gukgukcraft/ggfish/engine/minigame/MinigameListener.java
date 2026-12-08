package id.gukgukcraft.ggfish.engine.minigame;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.PlayerSettingsEnums.ControlMode;
import id.gukgukcraft.ggfish.engine.minigame.FishingSession.Stage;
import id.gukgukcraft.ggfish.engine.zone.ZoneEngine;
import id.gukgukcraft.ggfish.mechanics.rig.RigBalanceEvaluator;
import id.gukgukcraft.ggfish.mechanics.rig.RigItemService;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.Optional;

/**
 * Listener lengkap input &amp; proteksi minigame GGFish (Purpur 1.21.11+, Java &amp; Bedrock):
 * <ul>
 *     <li>{@link PlayerFishEvent}: mulai sesi, Hook-Set saat {@code STRIKE!}, cancel {@code REEL_IN} &amp; vanilla {@code BITE}</li>
 *     <li>{@link PlayerInputEvent}: baca Hold/Release {@code Shift} akurat untuk Java + Active Retrieve Lure</li>
 *     <li>{@link EntityDismountEvent}: kunci pemain di atas {@code Boat}/{@code ChestBoat}/{@code Nautilus}</li>
 *     <li>{@link PlayerInteractEvent}: kontrol {@code Tap/Click} ramah layar sentuh Bedrock</li>
 *     <li>{@link PlayerSwapHandItemsEvent}: ganti {@code DRAG I–III} via {@code [F]} saat duel</li>
 * </ul>
 */
public final class MinigameListener implements Listener {

    private final GGFish plugin;
    private final MinigameManager manager;

    public MinigameListener(GGFish plugin, MinigameManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        Player player = event.getPlayer();
        RigItemService rigItems = plugin.getRigItemService();

        if (event.getState() == PlayerFishEvent.State.FISHING) {
            EquipmentSlot hand = event.getHand();
            ItemStack held = hand == EquipmentSlot.OFF_HAND
                ? player.getInventory().getItemInOffHand()
                : player.getInventory().getItemInMainHand();
            if (!rigItems.isEquippedRod(held)) return;
            if (!rigItems.isOwner(held, player)) {
                event.setCancelled(true);
                return;
            }

            Optional<PlayerProfile> profileOpt = plugin.getPlayerDataCache().get(player.getUniqueId());
            if (profileOpt.isEmpty()) return;

            PlayerProfile profile = profileOpt.get();
            int rigSlot = rigItems.getRigSlot(held);
            if (rigSlot < 1 || rigSlot > profile.unlockedRigSlots()) {
                rigSlot = profile.activeRigSlot();
            }
            RigBalanceEvaluator.Assessment assessment = RigBalanceEvaluator.evaluate(
                profile,
                profile.rig(rigSlot),
                plugin.getConfigManager().registry(),
                plugin.getConfigManager().settings().rig().lowDurabilityWarnPct()
            );
            if (!assessment.castReady()) return;

            // Auto-return Hold Fish saat melempar pancing (anti-exploit)
            plugin.getHoldFishService().clearHoldFish(player);
            manager.startSession(player, event.getHook(), rigSlot, profile, assessment);
            return;
        }

        if (!manager.hasActiveSession(player.getUniqueId())) return;

        switch (event.getState()) {
            case REEL_IN -> {
                if (manager.handleReelInAttempt(player)) {
                    event.setCancelled(true);
                }
            }
            case BITE, CAUGHT_FISH -> {
                // Jangan biarkan vanilla bite/loot menggandakan tangkapan GGFish
                event.setCancelled(true);
            }
            case IN_GROUND, CAUGHT_ENTITY, FAILED_ATTEMPT -> {
                if (manager.isInFight(player.getUniqueId())) {
                    event.setCancelled(true);
                } else {
                    manager.cancelSession(player.getUniqueId(), false);
                }
            }
            default -> {
                // no-op
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerInput(PlayerInputEvent event) {
        Player player = event.getPlayer();
        manager.getSession(player.getUniqueId()).ifPresent(session -> {
            boolean wasSneaking = session.isHoldingSneak();
            boolean nowSneaking = event.getInput().isSneak();
            session.setHoldingSneak(nowSneaking);

            // Rising edge Sneak saat menunggu dengan Lure -> Active Retrieve
            if (!wasSneaking && nowSneaking
                && session.stage() == Stage.WAITING
                && session.isLureRig()
                && session.effectiveControlMode() == ControlMode.SNEAK) {
                manager.handleLureActiveRetrieve(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDismount(EntityDismountEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!manager.needsDismountLock(player.getUniqueId())) return;
        if (ZoneEngine.isOnAquaticMount(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onLeftClick(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_AIR && action != Action.LEFT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        manager.getSession(player.getUniqueId()).ifPresent(session -> {
            if (session.stage() == Stage.FIGHTING && session.effectiveControlMode() == ControlMode.LEFT_CLICK) {
                session.triggerTapReel();
                event.setCancelled(true);
            } else if (session.stage() == Stage.WAITING
                && session.isLureRig()
                && session.effectiveControlMode() == ControlMode.LEFT_CLICK) {
                manager.handleLureActiveRetrieve(player);
                event.setCancelled(true);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        manager.getSession(player.getUniqueId()).ifPresent(session -> {
            if (session.stage() == Stage.FIGHTING) {
                event.setCancelled(true);
                FishingSession.DragLevel next = session.cycleDrag();
                float pitch = switch (next) {
                    case LOW -> 1.05f;
                    case MEDIUM -> 1.30f;
                    case HIGH -> 1.60f;
                };
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, pitch);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSlotSwitch(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        if (manager.hasActiveSession(player.getUniqueId())) {
            manager.cancelSession(player.getUniqueId(), true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        manager.cancelSession(event.getEntity().getUniqueId(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        manager.cancelSession(event.getPlayer().getUniqueId(), true);
    }
}
