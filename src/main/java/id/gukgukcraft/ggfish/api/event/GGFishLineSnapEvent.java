package id.gukgukcraft.ggfish.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Dipicu saat senar (Line) putus akibat Overload Tension selama minigame.
 */
public final class GGFishLineSnapEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String lostLineId;
    private final String lostHookOrLureId;

    public GGFishLineSnapEvent(Player player, @Nullable String lostLineId, @Nullable String lostHookOrLureId) {
        super(player);
        this.lostLineId = lostLineId;
        this.lostHookOrLureId = lostHookOrLureId;
    }

    public @Nullable String getLostLineId() {
        return lostLineId;
    }

    public @Nullable String getLostHookOrLureId() {
        return lostHookOrLureId;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
