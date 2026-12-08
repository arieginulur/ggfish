package id.gukgukcraft.ggfish.config.model;

/** Jenis perairan natural GGFish (tanpa Lava/Void). */
public enum WaterType {
    FRESHWATER,
    SALTWATER,
    /** Hanya untuk affinity tackle: cocok di semua jenis perairan. */
    ANY;

    public boolean matches(WaterType other) {
        return this == ANY || other == ANY || this == other;
    }
}
