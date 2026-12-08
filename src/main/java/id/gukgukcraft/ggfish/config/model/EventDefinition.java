package id.gukgukcraft.ggfish.config.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Definisi World Event / Rare Hunt Vortex / Seasonal Event modular dari {@code events.yml}.
 */
public record EventDefinition(
    String id,
    String displayName,
    EventType type,
    boolean major,
    int durationMinutes,
    int intervalMinutes,
    String startDateMmDd,
    String endDateMmDd,
    Set<String> targetZones,
    double biteSpeedBonus,
    double weightBonus,
    Set<String> unlockFishIds,
    double huntRadius,
    int maxCatches,
    List<String> spawnPoints
) {
    public enum EventType {
        ACTIVITY_BOOST,
        RARE_HUNT,
        SEASONAL
    }

    public EventDefinition {
        targetZones = Collections.unmodifiableSet(new LinkedHashSet<>(targetZones));
        unlockFishIds = Collections.unmodifiableSet(new LinkedHashSet<>(unlockFishIds));
        spawnPoints = Collections.unmodifiableList(new ArrayList<>(spawnPoints));
    }

    public boolean isGlobal() {
        return targetZones.isEmpty();
    }

    public boolean hasHuntVortex() {
        return huntRadius > 0.0;
    }

    public boolean hasCatchLimit() {
        return maxCatches > 0;
    }

    public boolean appliesToZone(String zoneId) {
        if (targetZones.isEmpty()) return true;
        return zoneId != null && targetZones.contains(zoneId);
    }

    public boolean isSeasonalCalendar() {
        return type == EventType.SEASONAL && startDateMmDd != null && !startDateMmDd.isBlank()
            && endDateMmDd != null && !endDateMmDd.isBlank();
    }
}
