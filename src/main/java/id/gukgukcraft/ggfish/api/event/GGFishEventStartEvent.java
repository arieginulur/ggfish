package id.gukgukcraft.ggfish.api.event;

import id.gukgukcraft.ggfish.config.model.EventDefinition;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

import java.time.Instant;

/**
 * Dipicu saat Periodic World Event, Rare Hunt, atau Seasonal Event dimulai.
 */
public final class GGFishEventStartEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final EventDefinition eventDefinition;
    private final Instant endsAt;

    public GGFishEventStartEvent(EventDefinition eventDefinition, Instant endsAt) {
        this.eventDefinition = eventDefinition;
        this.endsAt = endsAt;
    }

    public EventDefinition getEventDefinition() {
        return eventDefinition;
    }

    public Instant getEndsAt() {
        return endsAt;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
