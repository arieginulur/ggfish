package id.gukgukcraft.ggfish.api;

import id.gukgukcraft.ggfish.config.model.WeightTier;
import id.gukgukcraft.ggfish.database.model.CaughtFish;

/**
 * Kriteria filter ikan di Virtual Fish Net untuk Quest NPC / Virtual Delivery API.
 * Field yang {@code null} atau {@code <= 0} dianggap tidak membatasi (wildcard).
 */
public record FishFilter(
    String fishId,
    WeightTier minTier,
    double minWeightKg,
    String originZone
) {
    public boolean matches(CaughtFish fish) {
        if (fish == null) return false;
        if (fishId != null && !fishId.isBlank() && !fishId.equalsIgnoreCase(fish.fishId())) {
            return false;
        }
        if (minTier != null && fish.weightTier().ordinal() < minTier.ordinal()) {
            return false;
        }
        if (minWeightKg > 0.0 && fish.weightKg() < minWeightKg) {
            return false;
        }
        if (originZone != null && !originZone.isBlank()
            && (fish.originZone() == null || !originZone.equalsIgnoreCase(fish.originZone()))) {
            return false;
        }
        return true;
    }

    public static FishFilter bySpecies(String fishId) {
        return new FishFilter(fishId, null, 0.0, null);
    }
}
