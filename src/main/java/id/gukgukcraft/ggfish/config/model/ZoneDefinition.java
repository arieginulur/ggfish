package id.gukgukcraft.ggfish.config.model;

import id.gukgukcraft.ggfish.config.model.Enums.GateMode;

import java.util.List;
import java.util.Set;

/** Definisi zona Frontier Map dari zones.yml. */
public record ZoneDefinition(
    String id,
    String displayName,
    WaterType waterType,
    GateMode gateMode,
    int recommendedLevel,
    boolean requireBoat,
    int openWaterRadius,
    boolean requireSkyLight,
    int minDepth,
    int maxDepth,
    int priority,
    Matcher matcher,
    Forecast forecast
) {

    /**
     * Aturan pencocokan lokasi. Jika ada region/cuboid/radius, minimal salah satu harus cocok.
     * Jika tidak ada sama sekali, zona dicocokkan hanya lewat world + biome.
     */
    public record Matcher(
        String world,
        Set<String> worldGuardRegions,
        List<Cuboid> cuboids,
        List<RadiusPoint> radiusPoints,
        Set<String> biomes
    ) {
        public boolean hasSpatialRules() {
            return !worldGuardRegions.isEmpty() || !cuboids.isEmpty() || !radiusPoints.isEmpty();
        }
    }

    public record Forecast(double peakWeightBonus, double peakBiteSpeedBonus) {}

    public record Cuboid(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

        public boolean contains(int x, int y, int z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }

        /** Format {@code x1,y1,z1:x2,y2,z2}. */
        public static Cuboid parse(String raw) {
            String[] corners = raw.trim().split(":");
            if (corners.length != 2) {
                throw new IllegalArgumentException("invalid cuboid '" + raw + "' (expected x1,y1,z1:x2,y2,z2)");
            }
            int[] a = parseInts(corners[0], 3, raw);
            int[] b = parseInts(corners[1], 3, raw);
            return new Cuboid(
                Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]),
                Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2])
            );
        }
    }

    public record RadiusPoint(int x, int z, int radius) {

        public boolean contains(int px, int pz) {
            long dx = (long) px - x;
            long dz = (long) pz - z;
            return dx * dx + dz * dz <= (long) radius * radius;
        }

        /** Format {@code x,z,radius}. */
        public static RadiusPoint parse(String raw) {
            int[] v = parseInts(raw, 3, raw);
            if (v[2] <= 0) {
                throw new IllegalArgumentException("radius must be > 0 in '" + raw + "'");
            }
            return new RadiusPoint(v[0], v[1], v[2]);
        }
    }

    private static int[] parseInts(String part, int expected, String raw) {
        String[] tokens = part.trim().split(",");
        if (tokens.length != expected) {
            throw new IllegalArgumentException("invalid coordinates '" + raw + "'");
        }
        int[] out = new int[expected];
        for (int i = 0; i < expected; i++) {
            out[i] = Integer.parseInt(tokens[i].trim());
        }
        return out;
    }
}
