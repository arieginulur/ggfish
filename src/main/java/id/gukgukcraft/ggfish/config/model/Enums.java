package id.gukgukcraft.ggfish.config.model;

/** Holder kecil untuk enum-enum sederhana agar package tidak berantakan. */
public final class Enums {

    private Enums() {}

    public enum FishNature { CALM, STEADY, ERRATIC, AGGRESSIVE, HEAVY }

    public enum GateMode { SOFT, HARD }

    public enum HookType { STANDARD_HOOK, LURE }

    public enum Weather { CLEAR, RAIN, STORM }

    public enum RigBalance { BALANCED, MISMATCHED, RISKY }

    public enum DepthLayer {
        SHALLOW(1, 2),
        MID(3, 6),
        DEEP(7, Integer.MAX_VALUE);

        private final int minDepth;
        private final int maxDepth;

        DepthLayer(int minDepth, int maxDepth) {
            this.minDepth = minDepth;
            this.maxDepth = maxDepth;
        }

        public int minDepth() { return minDepth; }
        public int maxDepth() { return maxDepth; }

        public static DepthLayer fromDepth(int depth) {
            if (depth <= SHALLOW.maxDepth) return SHALLOW;
            if (depth <= MID.maxDepth) return MID;
            return DEEP;
        }
    }
}
