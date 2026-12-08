package id.gukgukcraft.ggfish.api.event;

import id.gukgukcraft.ggfish.engine.zone.ZoneResult;
import id.gukgukcraft.ggfish.mechanics.rig.RigBalanceEvaluator;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Dipicu saat pemain melempar kail menggunakan Equipped Rod GGFish setelah lolos validasi Rig &amp; Zona.
 */
public final class GGFishCastEvent extends PlayerEvent implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final ZoneResult zoneResult;
    private final RigBalanceEvaluator.Assessment rig;
    private boolean cancelled;

    public GGFishCastEvent(Player player, ZoneResult zoneResult, RigBalanceEvaluator.Assessment rig) {
        super(player);
        this.zoneResult = zoneResult;
        this.rig = rig;
    }

    public ZoneResult getZoneResult() {
        return zoneResult;
    }

    public RigBalanceEvaluator.Assessment getRig() {
        return rig;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
