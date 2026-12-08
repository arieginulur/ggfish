package id.gukgukcraft.ggfish.mechanics.storage;

/** 5 Tier kapasitas Bait Bag virtual sesuai {@code 02-GAME-DESIGN.md} §5.C. */
public enum BaitBagTier {
    LV1(1, 1, 4, 64, 0.0),
    LV2(2, 6, 8, 128, 1200.0),
    LV3(3, 14, 12, 256, 4500.0),
    LV4(4, 22, 18, 512, 12000.0),
    LV5(5, 30, 24, 1024, 28000.0);

    private final int level;
    private final int requiredFishingLevel;
    private final int maxBaitTypes;
    private final int maxPerBait;
    private final double upgradeCost;

    BaitBagTier(int level, int requiredFishingLevel, int maxBaitTypes, int maxPerBait, double upgradeCost) {
        this.level = level;
        this.requiredFishingLevel = requiredFishingLevel;
        this.maxBaitTypes = maxBaitTypes;
        this.maxPerBait = maxPerBait;
        this.upgradeCost = upgradeCost;
    }

    public int level() { return level; }
    public int requiredFishingLevel() { return requiredFishingLevel; }
    public int maxBaitTypes() { return maxBaitTypes; }
    public int maxPerBait() { return maxPerBait; }
    public double upgradeCost() { return upgradeCost; }

    public static BaitBagTier ofLevel(int level) {
        int clamped = Math.max(1, Math.min(values().length, level));
        return values()[clamped - 1];
    }
}
