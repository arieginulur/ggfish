package id.gukgukcraft.ggfish.engine.zone;

import id.gukgukcraft.ggfish.config.model.Enums.DepthLayer;

/** Hasil inspeksi lingkungan air di lokasi target/bobber. */
public record WaterEnvironment(
    boolean inWater,
    int depth,
    boolean openWater,
    boolean hasSkyLight,
    boolean onAquaticMount
) {

    public static WaterEnvironment dry(boolean onAquaticMount) {
        return new WaterEnvironment(false, 0, false, true, onAquaticMount);
    }

    public DepthLayer depthLayer() {
        return DepthLayer.fromDepth(Math.max(1, depth));
    }
}
