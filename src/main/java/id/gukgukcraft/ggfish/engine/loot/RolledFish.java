package id.gukgukcraft.ggfish.engine.loot;

import id.gukgukcraft.ggfish.config.model.Enums.DepthLayer;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.config.model.WeightTier;

/** Hasil roll satu ekor ikan sebelum masuk minigame / Fish Net. */
public record RolledFish(
    FishDefinition definition,
    double weightKg,
    double lengthCm,
    WeightTier weightTier,
    String originZoneId,
    double baseValue,
    DepthLayer effectiveDepthLayer
) {

    public String formattedWeight() {
        return String.format("%.2f kg", weightKg);
    }

    public String formattedLength() {
        return String.format("%.1f cm", lengthCm);
    }
}
