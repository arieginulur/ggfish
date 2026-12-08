package id.gukgukcraft.ggfish.config.model;

import id.gukgukcraft.ggfish.config.model.Enums.DepthLayer;
import id.gukgukcraft.ggfish.config.model.Enums.FishNature;
import id.gukgukcraft.ggfish.config.model.Enums.Weather;

import java.util.List;
import java.util.Set;

/** Definisi spesies ikan dari fish/**&#47;*.yml. */
public record FishDefinition(
    String id,
    String displayName,
    ItemRef item,
    boolean eventOnly,
    Set<String> tags,
    int lootWeight,
    double minWeightKg,
    double maxWeightKg,
    double lengthCmPerKg,
    double basePricePerKg,
    double baseXp,
    FishNature nature,
    MinigameProfile minigame,
    Conditions conditions,
    TrophyTrade trophyTrade
) {

    public record MinigameProfile(double difficulty, double baseTensionPull) {}

    public record Conditions(
        Set<String> zones,
        Set<WaterType> waterTypes,
        Set<DepthLayer> depthLayers,
        int minDepth,
        List<TimeWindow> peakHours,
        Set<Weather> preferredWeathers,
        Set<String> requiredHooks,
        Set<String> requiredBaits,
        double minRodLoadKg
    ) {
        public boolean hasGearRequirements() {
            return !requiredHooks.isEmpty() || !requiredBaits.isEmpty() || minRodLoadKg > 0.0;
        }
    }

    /** {@code null} pada FishDefinition jika spesies tidak bisa ditukar di NPC Trophy. */
    public record TrophyTrade(WeightTier minTier, ItemRef reward, double tradeFee) {}

    public boolean hasTrophyTrade() {
        return trophyTrade != null;
    }

    /** Posisi berat pada kurva spesies (0.0–1.0). */
    public double curvePosition(double weightKg) {
        double range = maxWeightKg - minWeightKg;
        return range <= 0 ? 1.0 : (weightKg - minWeightKg) / range;
    }

    /** Jendela jam berbasis menit-dalam-hari (0–1439), mendukung lintas tengah malam. */
    public record TimeWindow(int startMinute, int endMinute) {

        public boolean contains(int minuteOfDay) {
            if (startMinute <= endMinute) {
                return minuteOfDay >= startMinute && minuteOfDay < endMinute;
            }
            return minuteOfDay >= startMinute || minuteOfDay < endMinute;
        }

        /** Format {@code HH:mm-HH:mm}. */
        public static TimeWindow parse(String raw) {
            String[] parts = raw.trim().split("-");
            if (parts.length != 2) {
                throw new IllegalArgumentException("invalid time window '" + raw + "' (expected HH:mm-HH:mm)");
            }
            return new TimeWindow(parseMinute(parts[0]), parseMinute(parts[1]));
        }

        private static int parseMinute(String hhmm) {
            String[] hm = hhmm.trim().split(":");
            if (hm.length != 2) {
                throw new IllegalArgumentException("invalid time '" + hhmm + "'");
            }
            int h = Integer.parseInt(hm[0]);
            int m = Integer.parseInt(hm[1]);
            if (h < 0 || h > 24 || m < 0 || m > 59) {
                throw new IllegalArgumentException("time out of range '" + hhmm + "'");
            }
            return Math.min(1440, h * 60 + m) % 1440;
        }
    }
}
