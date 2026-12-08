package id.gukgukcraft.ggfish.engine.forecast;

import id.gukgukcraft.ggfish.config.model.ZoneDefinition;

import java.util.Objects;

/**
 * Kurva Peak Hour Forecast deterministik per zona berbasis {@link ServerFishingClock}.
 * Menghasilkan prediksi konsisten untuk Hari Ini hingga +4 hari ke depan (tidak berubah saat restart).
 */
public final class ForecastService {

    public enum ActivityLevel {
        LOW("Low", "<gray>", 0.90, 0.92),
        MODERATE("Moderate", "<yellow>", 1.00, 1.00),
        HIGH("High", "<green>", 1.12, 1.15),
        PEAK("Peak", "<aqua><bold>", 1.25, 1.35);

        private final String label;
        private final String colorTag;
        private final double defaultWeightBonus;
        private final double defaultBiteSpeedBonus;

        ActivityLevel(String label, String colorTag, double defaultWeightBonus, double defaultBiteSpeedBonus) {
            this.label = label;
            this.colorTag = colorTag;
            this.defaultWeightBonus = defaultWeightBonus;
            this.defaultBiteSpeedBonus = defaultBiteSpeedBonus;
        }

        public String label() { return label; }
        public String colorTag() { return colorTag; }
        public double defaultWeightBonus() { return defaultWeightBonus; }
        public double defaultBiteSpeedBonus() { return defaultBiteSpeedBonus; }

        public String styledLabel() {
            return colorTag + label + "</reset>";
        }
    }

    public record SlotForecast(
        long fishingDay,
        int slotIndex,
        int startHour,
        int scorePct,
        ActivityLevel level,
        double weightBonus,
        double biteSpeedBonus
    ) {
        public String hourRangeLabel() {
            return String.format("%02d:00–%02d:00", startHour, (startHour + 2) % 24);
        }
    }

    private final ServerFishingClock clock;

    public ForecastService(ServerFishingClock clock) {
        this.clock = clock;
    }

    public ServerFishingClock clock() {
        return clock;
    }

    public SlotForecast currentForecast(ZoneDefinition zone) {
        String zoneId = zone != null ? zone.id() : "open_water";
        return forecastFor(zone, zoneId, 0, clock.currentSlot());
    }

    public SlotForecast[] dayForecast(ZoneDefinition zone, int dayOffset) {
        String zoneId = zone != null ? zone.id() : "open_water";
        SlotForecast[] slots = new SlotForecast[ServerFishingClock.SLOTS_PER_DAY];
        for (int i = 0; i < ServerFishingClock.SLOTS_PER_DAY; i++) {
            slots[i] = forecastFor(zone, zoneId, dayOffset, i);
        }
        return slots;
    }

    public SlotForecast forecastFor(ZoneDefinition zone, String zoneId, int dayOffset, int slotIndex) {
        long day = clock.fishingDay() + Math.max(0, dayOffset);
        int clampedSlot = Math.floorMod(slotIndex, ServerFishingClock.SLOTS_PER_DAY);

        // Gelombang sinus natural 2-puncak (fajar & senja) + fase deterministik per (day, zoneId)
        long seed = Objects.hash(day, zoneId, clock.weatherSeed());
        double phaseShift = ((Math.abs(seed) % 360) / 360.0) * Math.PI * 2.0;
        double t = (clampedSlot / (double) ServerFishingClock.SLOTS_PER_DAY) * Math.PI * 2.0;

        double wave = 0.50
            + 0.32 * Math.sin(2.0 * t + phaseShift)
            + 0.18 * Math.cos(t - phaseShift * 0.5);
        int scorePct = (int) Math.round(Math.max(10.0, Math.min(100.0, wave * 100.0)));

        ActivityLevel level;
        if (scorePct >= 78) {
            level = ActivityLevel.PEAK;
        } else if (scorePct >= 56) {
            level = ActivityLevel.HIGH;
        } else if (scorePct >= 34) {
            level = ActivityLevel.MODERATE;
        } else {
            level = ActivityLevel.LOW;
        }

        double weightBonus = level.defaultWeightBonus();
        double biteBonus = level.defaultBiteSpeedBonus();
        if (level == ActivityLevel.PEAK && zone != null) {
            weightBonus = zone.forecast().peakWeightBonus();
            biteBonus = zone.forecast().peakBiteSpeedBonus();
        }

        return new SlotForecast(day, clampedSlot, clampedSlot * 2, scorePct, level, weightBonus, biteBonus);
    }
}
