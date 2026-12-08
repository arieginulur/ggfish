package id.gukgukcraft.ggfish.api.event;

import id.gukgukcraft.ggfish.api.FishCatchRecord;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;

/**
 * Dipicu tepat sebelum uang penjualan ikan dicairkan di NPC Fish Merchant.
 * Plugin Job Fisherman dapat memodifikasi {@link #setPriceMultiplier(double)} (mis. {@code 1.08} untuk +8% bonus).
 */
public final class GGFishSellEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String harbourId;
    private final List<FishCatchRecord> soldFish;
    private final double basePayout;
    private double priceMultiplier = 1.0;

    public GGFishSellEvent(Player player, String harbourId, List<FishCatchRecord> soldFish, double basePayout) {
        super(player);
        this.harbourId = harbourId;
        this.soldFish = Collections.unmodifiableList(soldFish);
        this.basePayout = basePayout;
    }

    public String getHarbourId() {
        return harbourId;
    }

    public List<FishCatchRecord> getSoldFish() {
        return soldFish;
    }

    public double getBasePayout() {
        return basePayout;
    }

    public double getPriceMultiplier() {
        return priceMultiplier;
    }

    public void setPriceMultiplier(double priceMultiplier) {
        this.priceMultiplier = Math.max(0.0, priceMultiplier);
    }

    public double getFinalPayout() {
        return Math.round(basePayout * priceMultiplier * 100.0) / 100.0;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
