package id.gukgukcraft.ggfish.config.model;

import java.util.List;

/** Definisi Zone Mission dari {@code missions.yml}. */
public record MissionDefinition(
    String id,
    String zoneId,
    String displayName,
    List<String> description,
    Objective objective,
    Rewards rewards
) {

    public enum ObjectiveType {
        CATCH_FISH
    }

    public record Objective(
        ObjectiveType type,
        String fishId,          // null/blank = spesies apa saja
        WeightTier minTier,     // null = tier apa saja
        String requiredZoneId,  // null/blank = zona apa saja
        int amount
    ) {}

    public record Rewards(
        long fishingXp,
        double money,
        String unlockBadgeId    // boleh null
    ) {}
}
