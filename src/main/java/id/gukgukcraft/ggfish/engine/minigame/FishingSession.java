package id.gukgukcraft.ggfish.engine.minigame;

import id.gukgukcraft.ggfish.config.model.Enums.DepthLayer;
import id.gukgukcraft.ggfish.config.model.Enums.FishNature;
import id.gukgukcraft.ggfish.database.model.PlayerSettingsEnums.ControlMode;
import id.gukgukcraft.ggfish.engine.loot.RolledFish;
import id.gukgukcraft.ggfish.engine.zone.ZoneResult;
import id.gukgukcraft.ggfish.mechanics.rig.RigBalanceEvaluator;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.entity.FishHook;

import java.util.UUID;

/** State lengkap satu sesi memancing pemain dari lempar, menunggu, hook-set, hingga duel ikan. */
public final class FishingSession {

    public enum Stage {
        CASTING,
        WAITING,
        NIBBLE,
        STRIKE,
        FIGHTING
    }

    public enum FightPhase {
        TIRED,
        RUN,
        THRASH,
        LAST_STAND
    }

    public enum DragLevel {
        LOW("DRAG I", 0.75, 0.82),
        MEDIUM("DRAG II", 1.00, 1.00),
        HIGH("DRAG III", 1.28, 1.22);

        private final String label;
        private final double multiplier;
        private final double pullMultiplier;

        DragLevel(String label, double multiplier, double pullMultiplier) {
            this.label = label;
            this.multiplier = multiplier;
            this.pullMultiplier = pullMultiplier;
        }

        public String label() { return label; }
        public double multiplier() { return multiplier; }
        public double pullMultiplier() { return pullMultiplier; }

        public DragLevel next() {
            return switch (this) {
                case LOW -> MEDIUM;
                case MEDIUM -> HIGH;
                case HIGH -> LOW;
            };
        }
    }

    private final UUID playerUuid;
    private final FishHook hook;
    private final int rigSlot;
    private final RigBalanceEvaluator.Assessment rig;
    private final ControlMode effectiveControlMode;
    private final boolean bedrock;

    private Stage stage = Stage.CASTING;
    private ZoneResult zoneResult;
    private DepthLayer effectiveDepth = DepthLayer.MID;
    private RolledFish fish;

    private int tickCount;
    private int stageTicks;
    private int waitTicksRemaining;
    private int nibblesRemaining;
    private int strikeTicksElapsed;
    private long strikeTriggeredAtMs;
    private int lureRetrieveCooldown;
    private double approachAngle;
    private boolean deadWater;
    private double lureAmbushChance;

    // Input state
    private boolean holdingSneak;
    private int tapReelTicks;
    private DragLevel dragLevel = DragLevel.MEDIUM;

    // Fight state
    private FightPhase fightPhase = FightPhase.RUN;
    private int phaseTicksRemaining;
    private double initialDistanceMeters;
    private double distanceMeters;
    private double maxEscapeDistanceMeters;
    private double fishStamina;
    private double tension;
    private double overloadThreshold;
    private double overloadGraceSeconds;
    private double overloadElapsedSeconds;
    private double slackElapsedSeconds;
    private double spoolOutSeconds;
    private int swimDirection; // -1 = left, 0 = center, +1 = right
    private boolean counterSteering;
    private boolean midLastStandTriggered;
    private boolean lastStandTriggered;
    private int surgeCooldownTicks;
    private int surgeBannerTicks;
    private int flipCooldownTicks;
    private double reelEngagement;
    private boolean wasReelingLastTick;
    private int ticksSinceRelease = 99;
    private double spamHeat;
    private BossBar bossBar;

    public FishingSession(
        UUID playerUuid,
        FishHook hook,
        int rigSlot,
        RigBalanceEvaluator.Assessment rig,
        ControlMode effectiveControlMode,
        boolean bedrock
    ) {
        this.playerUuid = playerUuid;
        this.hook = hook;
        this.rigSlot = rigSlot;
        this.rig = rig;
        this.effectiveControlMode = effectiveControlMode;
        this.bedrock = bedrock;
    }

    public UUID playerUuid() { return playerUuid; }
    public FishHook hook() { return hook; }
    public int rigSlot() { return rigSlot; }
    public RigBalanceEvaluator.Assessment rig() { return rig; }
    public ControlMode effectiveControlMode() { return effectiveControlMode; }
    public boolean isBedrock() { return bedrock; }

    public Stage stage() { return stage; }
    public void setStage(Stage stage) {
        this.stage = stage;
        this.stageTicks = 0;
    }

    public ZoneResult zoneResult() { return zoneResult; }
    public void setZoneResult(ZoneResult zoneResult) { this.zoneResult = zoneResult; }

    public DepthLayer effectiveDepth() { return effectiveDepth; }
    public void setEffectiveDepth(DepthLayer effectiveDepth) { this.effectiveDepth = effectiveDepth; }

    public RolledFish fish() { return fish; }
    public void setFish(RolledFish fish) { this.fish = fish; }

    public int tickCount() { return tickCount; }
    public int stageTicks() { return stageTicks; }
    public void incrementTicks() {
        this.tickCount++;
        this.stageTicks++;
        if (this.tapReelTicks > 0) this.tapReelTicks--;
        if (this.lureRetrieveCooldown > 0) this.lureRetrieveCooldown--;
        if (this.surgeCooldownTicks > 0) this.surgeCooldownTicks--;
        if (this.surgeBannerTicks > 0) this.surgeBannerTicks--;
        if (this.flipCooldownTicks > 0) this.flipCooldownTicks--;
    }

    public boolean isDeadWater() { return deadWater; }
    public void setDeadWater(boolean deadWater) { this.deadWater = deadWater; }

    public double lureAmbushChance() { return lureAmbushChance; }
    public void setLureAmbushChance(double lureAmbushChance) { this.lureAmbushChance = lureAmbushChance; }

    public int waitTicksRemaining() { return waitTicksRemaining; }
    public void setWaitTicksRemaining(int ticks) { this.waitTicksRemaining = Math.max(0, ticks); }
    public void reduceWaitTicks(int amount) { this.waitTicksRemaining = Math.max(10, this.waitTicksRemaining - amount); }

    public int nibblesRemaining() { return nibblesRemaining; }
    public void setNibblesRemaining(int nibbles) { this.nibblesRemaining = nibbles; }

    public int strikeTicksElapsed() { return strikeTicksElapsed; }
    public void incrementStrikeTicks() { this.strikeTicksElapsed++; }
    public void markStrikeTriggered() { this.strikeTriggeredAtMs = System.currentTimeMillis(); }
    public long strikeReactionMs() {
        return strikeTriggeredAtMs > 0L
            ? Math.max(1L, System.currentTimeMillis() - strikeTriggeredAtMs)
            : strikeTicksElapsed * 50L;
    }

    public boolean canTriggerLureRetrieve() { return lureRetrieveCooldown <= 0; }
    public void markLureRetrieved() { this.lureRetrieveCooldown = 12; }

    public double approachAngle() { return approachAngle; }
    public void setApproachAngle(double approachAngle) { this.approachAngle = approachAngle; }

    public boolean isHoldingSneak() { return holdingSneak; }
    public void setHoldingSneak(boolean holdingSneak) { this.holdingSneak = holdingSneak; }

    public void triggerTapReel() { this.tapReelTicks = 7; }

    public boolean isReeling() {
        return effectiveControlMode == ControlMode.LEFT_CLICK ? tapReelTicks > 0 : holdingSneak;
    }

    public DragLevel dragLevel() { return dragLevel; }
    public DragLevel cycleDrag() {
        this.dragLevel = this.dragLevel.next();
        return this.dragLevel;
    }

    public FightPhase fightPhase() { return fightPhase; }
    public void setFightPhase(FightPhase fightPhase, int durationTicks) {
        this.fightPhase = fightPhase;
        this.phaseTicksRemaining = Math.max(10, durationTicks);
    }

    public int phaseTicksRemaining() { return phaseTicksRemaining; }
    public void decrementPhaseTicks() { if (phaseTicksRemaining > 0) phaseTicksRemaining--; }

    public double initialDistanceMeters() { return initialDistanceMeters; }
    public double distanceMeters() { return distanceMeters; }
    public double maxEscapeDistanceMeters() { return maxEscapeDistanceMeters; }
    public void setInitialDistanceMeters(double d) {
        this.initialDistanceMeters = d;
        this.distanceMeters = d;
        this.maxEscapeDistanceMeters = d * 1.45;
    }
    public void addDistance(double delta) {
        this.distanceMeters = Math.max(0.0, Math.min(maxEscapeDistanceMeters + 2.0, this.distanceMeters + delta));
    }

    public double fishStamina() { return fishStamina; }
    public void setFishStamina(double stamina) { this.fishStamina = Math.max(0.0, Math.min(100.0, stamina)); }
    public void drainStamina(double amount) { setFishStamina(this.fishStamina - amount); }

    public double tension() { return tension; }
    public void setTension(double tension) { this.tension = Math.max(0.0, Math.min(100.0, tension)); }
    public void addTension(double delta) { setTension(this.tension + delta); }

    public double overloadThreshold() { return overloadThreshold; }
    public void setOverloadThreshold(double overloadThreshold) { this.overloadThreshold = overloadThreshold; }

    public double overloadGraceSeconds() { return overloadGraceSeconds; }
    public void setOverloadGraceSeconds(double overloadGraceSeconds) { this.overloadGraceSeconds = overloadGraceSeconds; }

    public double overloadElapsedSeconds() { return overloadElapsedSeconds; }
    public void addOverloadTime(double dt) { this.overloadElapsedSeconds = Math.max(0.0, this.overloadElapsedSeconds + dt); }
    public void decayOverloadTime(double dt) { this.overloadElapsedSeconds = Math.max(0.0, this.overloadElapsedSeconds - dt); }

    /** True jika Tension sudah mentok di ujung puncak bar (>= 96%) sehingga timer Line Snap aktif. */
    public boolean isPeakOverload() { return tension >= 96.0; }

    /** Rasio progres menuju putus senar (0.0 .. 1.0). */
    public double overloadProgress() {
        return Math.max(0.0, Math.min(1.0, overloadElapsedSeconds / Math.max(0.1, overloadGraceSeconds)));
    }

    /** True jika jarak ikan hampir menyentuh batas maksimal Spool-Out (>= 88%). */
    public boolean isNearSpoolOut() {
        return maxEscapeDistanceMeters > 0.0 && distanceMeters >= maxEscapeDistanceMeters * 0.88;
    }

    public double slackElapsedSeconds() { return slackElapsedSeconds; }
    public void addSlackTime(double dt) { this.slackElapsedSeconds = Math.max(0.0, this.slackElapsedSeconds + dt); }
    public void resetSlackTime() { this.slackElapsedSeconds = 0.0; }

    public double spoolOutSeconds() { return spoolOutSeconds; }
    public void addSpoolOutTime(double dt) { this.spoolOutSeconds = Math.max(0.0, this.spoolOutSeconds + dt); }
    public void resetSpoolOutTime() { this.spoolOutSeconds = 0.0; }

    public int swimDirection() { return swimDirection; }
    public void setSwimDirection(int swimDirection) { this.swimDirection = swimDirection; }

    public boolean isCounterSteering() { return counterSteering; }
    public void setCounterSteering(boolean counterSteering) { this.counterSteering = counterSteering; }

    public boolean isMidLastStandTriggered() { return midLastStandTriggered; }
    public void markMidLastStandTriggered() { this.midLastStandTriggered = true; }

    public boolean isLastStandTriggered() { return lastStandTriggered; }
    public void markLastStandTriggered() { this.lastStandTriggered = true; }

    public int surgeCooldownTicks() { return surgeCooldownTicks; }
    public void setSurgeCooldownTicks(int ticks) { this.surgeCooldownTicks = Math.max(0, ticks); }
    public boolean isSurgeBannerActive() { return surgeBannerTicks > 0; }
    public void triggerSurgeBanner(int ticks) { this.surgeBannerTicks = Math.max(0, ticks); }

    public int flipCooldownTicks() { return flipCooldownTicks; }
    public void setFlipCooldownTicks(int ticks) { this.flipCooldownTicks = Math.max(0, ticks); }

    public double reelEngagement() { return reelEngagement; }
    public void setReelEngagement(double v) { this.reelEngagement = Math.max(0.0, Math.min(1.0, v)); }

    public boolean wasReelingLastTick() { return wasReelingLastTick; }
    public void setWasReelingLastTick(boolean v) { this.wasReelingLastTick = v; }

    public int ticksSinceRelease() { return ticksSinceRelease; }
    public void setTicksSinceRelease(int ticks) { this.ticksSinceRelease = Math.max(0, ticks); }

    public double spamHeat() { return spamHeat; }
    public void setSpamHeat(double heat) { this.spamHeat = Math.max(0.0, Math.min(3.0, heat)); }

    public boolean isApexBoss() {
        return fish != null && (fish.definition().eventOnly() || fish.weightKg() >= 45.0);
    }

    public BossBar bossBar() { return bossBar; }
    public void setBossBar(BossBar bossBar) { this.bossBar = bossBar; }

    public FishNature fishNature() {
        return fish != null ? fish.definition().nature() : FishNature.STEADY;
    }

    public boolean isLureRig() {
        return rig.hookLure() != null && rig.hookLure().isLure();
    }

    public boolean needsBoatDismountLock() {
        return stage == Stage.FIGHTING
            || stage == Stage.STRIKE
            || (isLureRig() && (stage == Stage.WAITING || stage == Stage.NIBBLE));
    }
}
