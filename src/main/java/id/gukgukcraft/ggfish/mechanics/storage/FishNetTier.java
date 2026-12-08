package id.gukgukcraft.ggfish.mechanics.storage;

/** 6 Tier kapasitas Fish Net virtual sesuai {@code 02-GAME-DESIGN.md} §5.A. */
public enum FishNetTier {
    LV1(1, 1, 15.0, 5.0, 0.0),
    LV2(2, 5, 35.0, 12.0, 1500.0),
    LV3(3, 12, 70.0, 25.0, 5500.0),
    LV4(4, 20, 120.0, 50.0, 15000.0),
    LV5(5, 28, 200.0, 90.0, 32000.0),
    LV6(6, 35, 350.0, 200.0, 65000.0);

    private final int level;
    private final int requiredFishingLevel;
    private final double maxTotalWeightKg;
    private final double maxSingleFishKg;
    private final double upgradeCost;

    FishNetTier(int level, int requiredFishingLevel, double maxTotalWeightKg, double maxSingleFishKg, double upgradeCost) {
        this.level = level;
        this.requiredFishingLevel = requiredFishingLevel;
        this.maxTotalWeightKg = maxTotalWeightKg;
        this.maxSingleFishKg = maxSingleFishKg;
        this.upgradeCost = upgradeCost;
    }

    public int level() { return level; }
    public int requiredFishingLevel() { return requiredFishingLevel; }
    public double maxTotalWeightKg() { return maxTotalWeightKg; }
    public double maxSingleFishKg() { return maxSingleFishKg; }
    public double upgradeCost() { return upgradeCost; }

    public static FishNetTier ofLevel(int level) {
        int clamped = Math.max(1, Math.min(values().length, level));
        return values()[clamped - 1];
    }
}
