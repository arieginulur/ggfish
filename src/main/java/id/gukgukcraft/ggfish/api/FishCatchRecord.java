package id.gukgukcraft.ggfish.api;

import id.gukgukcraft.ggfish.config.model.WeightTier;
import id.gukgukcraft.ggfish.database.model.CaughtFish;
import id.gukgukcraft.ggfish.engine.loot.RolledFish;

/**
 * Snapshot publik hasil tangkapan ikan untuk event &amp; Virtual Quest Delivery API.
 */
public record FishCatchRecord(
    long catchId,
    String fishId,
    double weightKg,
    double lengthCm,
    WeightTier weightTier,
    String originZone,
    double baseValue
) {
    public static FishCatchRecord fromCaughtFish(CaughtFish fish) {
        return new FishCatchRecord(
            fish.catchId(),
            fish.fishId(),
            fish.weightKg(),
            fish.lengthCm(),
            fish.weightTier(),
            fish.originZone(),
            fish.baseValue()
        );
    }

    public static FishCatchRecord fromRolledFish(RolledFish fish) {
        return new FishCatchRecord(
            0L,
            fish.definition().id(),
            fish.weightKg(),
            fish.lengthCm(),
            fish.weightTier(),
            fish.originZoneId(),
            fish.baseValue()
        );
    }
}
