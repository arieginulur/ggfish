package id.gukgukcraft.ggfish.engine.zone;

import id.gukgukcraft.ggfish.api.event.GGFishCastEvent;
import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.database.PlayerDataCache;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.engine.event.EventManager;
import id.gukgukcraft.ggfish.mechanics.antimacro.AntiMacroService;
import id.gukgukcraft.ggfish.mechanics.rig.RigBalanceEvaluator;
import id.gukgukcraft.ggfish.mechanics.rig.RigItemService;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.Optional;

/**
 * Validasi awal saat pemain melempar ({@link PlayerFishEvent.State#FISHING}) memakai Equipped Rod:
 * memeriksa kelengkapan/durability Rig serta aturan Zona (Hard Gate, Boat, Open Water, Sky Light, Depth).
 */
public final class ZoneCastGuardListener implements Listener {

    private final ZoneEngine zoneEngine;
    private final RigItemService rigItems;
    private final PlayerDataCache playerCache;
    private final ConfigManager configManager;
    private final AntiMacroService antiMacro;
    private final EventManager eventManager;

    public ZoneCastGuardListener(
        ZoneEngine zoneEngine,
        RigItemService rigItems,
        PlayerDataCache playerCache,
        ConfigManager configManager,
        AntiMacroService antiMacro,
        EventManager eventManager
    ) {
        this.zoneEngine = zoneEngine;
        this.rigItems = rigItems;
        this.playerCache = playerCache;
        this.configManager = configManager;
        this.antiMacro = antiMacro;
        this.eventManager = eventManager;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onCast(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.FISHING) return;

        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        ItemStack held = hand == EquipmentSlot.OFF_HAND
            ? player.getInventory().getItemInOffHand()
            : player.getInventory().getItemInMainHand();

        if (!rigItems.isEquippedRod(held)) return;

        // Cek Anti-Macro ringan ("Line Tangled!") sebelum cast
        if (antiMacro != null && antiMacro.handleCastAttempt(player)) {
            event.setCancelled(true);
            return;
        }

        Optional<PlayerProfile> opt = playerCache.get(player.getUniqueId());
        if (opt.isEmpty()) {
            event.setCancelled(true);
            configManager.messages().send(player, "general.profile-loading");
            return;
        }

        PlayerProfile profile = opt.get();
        int rigSlot = rigItems.getRigSlot(held);
        if (rigSlot < 1 || rigSlot > profile.unlockedRigSlots()) {
            rigSlot = profile.activeRigSlot();
        }

        RigBalanceEvaluator.Assessment assessment = RigBalanceEvaluator.evaluate(
            profile,
            profile.rig(rigSlot),
            configManager.registry(),
            configManager.settings().rig().lowDurabilityWarnPct()
        );
        if (!assessment.castReady()) {
            event.setCancelled(true);
            String firstIssue = assessment.issues().isEmpty() ? "Rig belum lengkap." : assessment.issues().get(0);
            configManager.messages().send(player, "rig.not-ready-to-cast",
                Placeholder.unparsed("reason", firstIssue));
            return;
        }

        Location previewWater = zoneEngine.findPreviewWater(player);
        ZoneResult zoneResult = zoneEngine.evaluate(player, previewWater, profile.fishingLevel());
        if (zoneResult.isBlocked()) {
            event.setCancelled(true);
            configManager.messages().send(player, "zone.blocked",
                Placeholder.unparsed("reason", zoneResult.blockReason()));
            return;
        }

        GGFishCastEvent castEvent = new GGFishCastEvent(player, zoneResult, assessment);
        Bukkit.getPluginManager().callEvent(castEvent);
        if (castEvent.isCancelled()) {
            event.setCancelled(true);
            return;
        }
        if (eventManager != null) {
            eventManager.recordFishingActivity(player.getUniqueId());
        }

        if (zoneResult.underRecommendedLevel() && zoneResult.hasZone()) {
            configManager.messages().send(player, "zone.soft-gate-warn",
                Placeholder.unparsed("lvl", String.valueOf(zoneResult.zone().recommendedLevel())));
        }
    }
}
