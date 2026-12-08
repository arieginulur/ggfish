package id.gukgukcraft.ggfish.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Dipicu sebelum biaya perbaikan durability Rod &amp; Reel dipotong di NPC Tackle &amp; Repair.
 * Plugin Job Fisherman dapat memberikan diskon ringan dengan {@link #setCost(double)}.
 */
public final class GGFishRepairEvent extends PlayerEvent implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final int repairedItemCount;
    private final double baseCost;
    private double cost;
    private boolean cancelled;

    public GGFishRepairEvent(Player player, int repairedItemCount, double baseCost) {
        super(player);
        this.repairedItemCount = repairedItemCount;
        this.baseCost = baseCost;
        this.cost = baseCost;
    }

    public int getRepairedItemCount() {
        return repairedItemCount;
    }

    public double getBaseCost() {
        return baseCost;
    }

    public double getCost() {
        return cost;
    }

    public void setCost(double cost) {
        this.cost = Math.max(0.0, Math.round(cost * 100.0) / 100.0);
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
