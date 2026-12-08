package id.gukgukcraft.ggfish.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Dipicu saat Fishing Level pemain naik (hingga level cap di {@code config.yml}).
 */
public final class GGFishLevelUpEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final int oldLevel;
    private final int newLevel;
    private final long xpAdded;

    public GGFishLevelUpEvent(Player player, int oldLevel, int newLevel, long xpAdded) {
        super(player);
        this.oldLevel = oldLevel;
        this.newLevel = newLevel;
        this.xpAdded = xpAdded;
    }

    public int getOldLevel() {
        return oldLevel;
    }

    public int getNewLevel() {
        return newLevel;
    }

    public long getXpAdded() {
        return xpAdded;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
