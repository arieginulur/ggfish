package id.gukgukcraft.ggfish.engine.zone;

import id.gukgukcraft.ggfish.config.model.ZoneDefinition;

/** Hasil evaluasi zona + validasi aturan memancing di lokasi tertentu. */
public record ZoneResult(
    ZoneDefinition zone,
    WaterEnvironment water,
    boolean levelGateBlocked,
    boolean underRecommendedLevel,
    boolean missingBoat,
    boolean failsOpenWater,
    boolean failsSkyLight,
    boolean failsMinDepth
) {

    public boolean hasZone() {
        return zone != null;
    }

    /** Alasan pemblokiran lempar jika ada, atau {@code null} jika diizinkan. */
    public String blockReason() {
        if (zone == null) return null;
        if (levelGateBlocked) {
            return "Membutuhkan Fishing Lv " + zone.recommendedLevel() + " untuk memancing di zona ini.";
        }
        if (missingBoat) {
            return "Zona ini mengharuskan kamu memancing dari atas Boat / Nautilus.";
        }
        if (water.inWater()) {
            if (failsSkyLight) {
                return "Air harus berada di ruang terbuka (membutuhkan cahaya langit).";
            }
            if (failsOpenWater) {
                int side = zone.openWaterRadius() * 2 + 1;
                return "Membutuhkan perairan terbuka minimal " + side + "x" + side + " blok.";
            }
            if (failsMinDepth) {
                return "Air terlalu dangkal (minimal kedalaman " + zone.minDepth() + "m, sekarang " + water.depth() + "m).";
            }
        }
        return null;
    }

    public boolean isBlocked() {
        return blockReason() != null;
    }
}
