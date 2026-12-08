package id.gukgukcraft.ggfish.database.model;

import id.gukgukcraft.ggfish.config.model.WeightTier;

import java.time.Instant;
import java.util.UUID;

/** Data model progres jangka panjang: Bestiary, Global Server Record, dan Zone Mission. */
public final class ProgressionModels {

    private ProgressionModels() {}

    public static final class BestiaryEntry {
        private final String fishId;
        private int caughtCount;
        private double maxWeightKg;
        private double maxLengthCm;
        private WeightTier highestTier;
        private final Instant firstCaughtAt;

        public BestiaryEntry(
            String fishId,
            int caughtCount,
            double maxWeightKg,
            double maxLengthCm,
            WeightTier highestTier,
            Instant firstCaughtAt
        ) {
            this.fishId = fishId;
            this.caughtCount = caughtCount;
            this.maxWeightKg = maxWeightKg;
            this.maxLengthCm = maxLengthCm;
            this.highestTier = highestTier;
            this.firstCaughtAt = firstCaughtAt == null ? Instant.now() : firstCaughtAt;
        }

        public String fishId() { return fishId; }
        public int caughtCount() { return caughtCount; }
        public double maxWeightKg() { return maxWeightKg; }
        public double maxLengthCm() { return maxLengthCm; }
        public WeightTier highestTier() { return highestTier; }
        public Instant firstCaughtAt() { return firstCaughtAt; }

        /** Mengembalikan {@code true} jika tangkapan ini memecahkan Personal Best (PB). */
        public boolean recordCatch(double weightKg, double lengthCm, WeightTier tier) {
            this.caughtCount++;
            boolean newPb = weightKg > this.maxWeightKg;
            if (newPb) this.maxWeightKg = weightKg;
            if (lengthCm > this.maxLengthCm) this.maxLengthCm = lengthCm;
            if (tier.ordinal() > this.highestTier.ordinal()) this.highestTier = tier;
            return newPb;
        }
    }

    public record GlobalRecord(
        String fishId,
        UUID holderUuid,
        String holderName,
        double weightKg,
        double lengthCm,
        WeightTier weightTier,
        String originZone,
        Instant achievedAt
    ) {}

    public static final class MissionProgress {
        private final String missionId;
        private int progress;
        private boolean completed;
        private boolean claimed;

        public MissionProgress(String missionId, int progress, boolean completed, boolean claimed) {
            this.missionId = missionId;
            this.progress = Math.max(0, progress);
            this.completed = completed;
            this.claimed = claimed;
        }

        public String missionId() { return missionId; }
        public int progress() { return progress; }
        public boolean isCompleted() { return completed; }
        public boolean isClaimed() { return claimed; }

        /** Menambah progres 1; mengembalikan {@code true} jika baru saja selesai. */
        public boolean increment(int targetAmount) {
            if (completed) return false;
            this.progress = Math.min(targetAmount, this.progress + 1);
            if (this.progress >= targetAmount) {
                this.completed = true;
                return true;
            }
            return false;
        }

        public void markClaimed() {
            this.claimed = true;
        }
    }
}
