package id.gukgukcraft.ggfish.config.model;

/**
 * Weight Tiers realistis (tanpa mutasi). Batas kurva berupa persentase posisi berat
 * di antara {@code min-weight-kg} dan {@code max-weight-kg} spesies.
 */
public enum WeightTier {
    YOUNG(0.00, 0.20, 0.70, 0.75),
    COMMON(0.20, 0.85, 1.00, 1.00),
    TROPHY(0.85, 0.97, 1.80, 1.60),
    UNIQUE(0.97, 1.00, 3.00, 2.50);

    private final double curveStart;
    private final double curveEnd;
    private final double priceMultiplier;
    private final double xpMultiplier;

    WeightTier(double curveStart, double curveEnd, double priceMultiplier, double xpMultiplier) {
        this.curveStart = curveStart;
        this.curveEnd = curveEnd;
        this.priceMultiplier = priceMultiplier;
        this.xpMultiplier = xpMultiplier;
    }

    public double curveStart() { return curveStart; }
    public double curveEnd() { return curveEnd; }
    public double priceMultiplier() { return priceMultiplier; }
    public double xpMultiplier() { return xpMultiplier; }

    public boolean isTrophyEligible() {
        return this == TROPHY || this == UNIQUE;
    }

    /** Menentukan tier dari posisi kurva 0.0–1.0. */
    public static WeightTier fromCurve(double position) {
        double p = Math.max(0.0, Math.min(1.0, position));
        for (WeightTier tier : values()) {
            if (p < tier.curveEnd) {
                return tier;
            }
        }
        return UNIQUE;
    }
}
