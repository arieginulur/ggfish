package id.gukgukcraft.ggfish.database.model;

import id.gukgukcraft.ggfish.config.model.WeightTier;

import java.time.Instant;
import java.util.UUID;

/** Satu baris ikan virtual di Fish Net ({@code gf_fish_net}). */
public record CaughtFish(
    long catchId,
    UUID playerUuid,
    String fishId,
    double weightKg,
    double lengthCm,
    WeightTier weightTier,
    String originZone,
    double baseValue,
    Instant caughtAt
) {

    public String formattedWeight() {
        return String.format("%.2f kg", weightKg);
    }

    public String formattedLength() {
        return String.format("%.1f cm", lengthCm);
    }
}
