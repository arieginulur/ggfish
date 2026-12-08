package id.gukgukcraft.ggfish.database.model;

import id.gukgukcraft.ggfish.database.model.PlayerSettingsEnums.CatchMode;
import id.gukgukcraft.ggfish.database.model.PlayerSettingsEnums.ControlMode;
import id.gukgukcraft.ggfish.database.model.PlayerSettingsEnums.EventAlertMode;
import id.gukgukcraft.ggfish.database.model.ProgressionModels.BestiaryEntry;
import id.gukgukcraft.ggfish.database.model.ProgressionModels.MissionProgress;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * State in-memory pemain yang di-load async saat join, dimodifikasi di memory,
 * dan di-flush berkala + saat quit/shutdown.
 */
public final class PlayerProfile {

    private final UUID uuid;
    private volatile String username;
    private volatile int fishingLevel;
    private volatile long fishingXp;
    private volatile int totalCaught;
    private volatile double totalWeightCaught;
    private volatile int fishNetLevel;
    private volatile int baitBagLevel;
    private volatile int unlockedRigSlots;
    private volatile int activeRigSlot;
    private volatile String activeBadgeId;
    private volatile CatchMode catchMode;
    private volatile boolean protectTrophy;
    private volatile boolean sellProtectTrophy;
    private volatile ControlMode controlMode;
    private volatile EventAlertMode eventAlertMode;

    private final Map<String, OwnedRod> ownedRods = new ConcurrentHashMap<>();
    private final Map<String, OwnedReel> ownedReels = new ConcurrentHashMap<>();
    private final Map<String, Integer> lineStock = new ConcurrentHashMap<>();
    private final Map<String, Integer> hookLureStock = new ConcurrentHashMap<>();
    private final Map<Integer, RigLoadout> rigs = new ConcurrentHashMap<>();
    private final List<CaughtFish> fishNet = new CopyOnWriteArrayList<>();
    private final Map<String, Integer> baitBag = new ConcurrentHashMap<>();
    private final Map<String, BestiaryEntry> bestiary = new ConcurrentHashMap<>();
    private final Map<String, MissionProgress> missions = new ConcurrentHashMap<>();
    private final Set<String> unlockedBadges = ConcurrentHashMap.newKeySet();

    private final AtomicLong changeVersion = new AtomicLong(0L);
    private final AtomicLong savedVersion = new AtomicLong(0L);

    public PlayerProfile(
        UUID uuid,
        String username,
        int fishingLevel,
        long fishingXp,
        int totalCaught,
        double totalWeightCaught,
        int fishNetLevel,
        int baitBagLevel,
        int unlockedRigSlots,
        int activeRigSlot,
        String activeBadgeId,
        CatchMode catchMode,
        boolean protectTrophy,
        boolean sellProtectTrophy,
        ControlMode controlMode,
        EventAlertMode eventAlertMode
    ) {
        this.uuid = uuid;
        this.username = username;
        this.fishingLevel = Math.max(1, fishingLevel);
        this.fishingXp = Math.max(0L, fishingXp);
        this.totalCaught = Math.max(0, totalCaught);
        this.totalWeightCaught = Math.max(0.0, totalWeightCaught);
        this.fishNetLevel = Math.max(1, fishNetLevel);
        this.baitBagLevel = Math.max(1, baitBagLevel);
        this.unlockedRigSlots = Math.max(1, Math.min(4, unlockedRigSlots));
        this.activeRigSlot = Math.max(1, Math.min(this.unlockedRigSlots, activeRigSlot));
        this.activeBadgeId = activeBadgeId;
        this.catchMode = catchMode == null ? CatchMode.AUTO_KEEP : catchMode;
        this.protectTrophy = protectTrophy;
        this.sellProtectTrophy = sellProtectTrophy;
        this.controlMode = controlMode == null ? ControlMode.AUTO : controlMode;
        this.eventAlertMode = eventAlertMode == null ? EventAlertMode.ACTIVE_ONLY : eventAlertMode;
    }

    public static PlayerProfile createDefault(UUID uuid, String username) {
        PlayerProfile profile = new PlayerProfile(
            uuid, username,
            1, 0L, 0, 0.0,
            1, 1, 1, 1,
            null,
            CatchMode.AUTO_KEEP, true, true,
            ControlMode.AUTO, EventAlertMode.ACTIVE_ONLY
        );
        profile.markDirty();
        return profile;
    }

    public UUID uuid() { return uuid; }
    public String username() { return username; }
    public int fishingLevel() { return fishingLevel; }
    public long fishingXp() { return fishingXp; }
    public int totalCaught() { return totalCaught; }
    public double totalWeightCaught() { return totalWeightCaught; }
    public int fishNetLevel() { return fishNetLevel; }
    public int baitBagLevel() { return baitBagLevel; }
    public int unlockedRigSlots() { return unlockedRigSlots; }
    public int activeRigSlot() { return activeRigSlot; }
    public String activeBadgeId() { return activeBadgeId; }
    public CatchMode catchMode() { return catchMode; }
    public boolean protectTrophy() { return protectTrophy; }
    public boolean sellProtectTrophy() { return sellProtectTrophy; }
    public ControlMode controlMode() { return controlMode; }
    public EventAlertMode eventAlertMode() { return eventAlertMode; }

    public ControlMode effectiveControlMode(boolean bedrock) {
        return controlMode.resolveFor(bedrock);
    }

    public boolean isDirty() { return changeVersion.get() > savedVersion.get(); }
    public long version() { return changeVersion.get(); }
    public void markDirty() { changeVersion.incrementAndGet(); }
    public void markSaved(long snapshotVersion) { savedVersion.accumulateAndGet(snapshotVersion, Math::max); }
    public void clearDirty() { markSaved(changeVersion.get()); }

    public void setUsername(String username) {
        if (username != null && !username.equals(this.username)) {
            this.username = username;
            markDirty();
        }
    }

    public void setFishingLevel(int fishingLevel) {
        this.fishingLevel = Math.max(1, fishingLevel);
        markDirty();
    }

    public void setFishingXp(long fishingXp) {
        this.fishingXp = Math.max(0L, fishingXp);
        markDirty();
    }

    public void recordCatchStats(double weightKg) {
        this.totalCaught++;
        this.totalWeightCaught += Math.max(0.0, weightKg);
        markDirty();
    }

    public void setFishNetLevel(int fishNetLevel) {
        this.fishNetLevel = Math.max(1, fishNetLevel);
        markDirty();
    }

    public void setBaitBagLevel(int baitBagLevel) {
        this.baitBagLevel = Math.max(1, baitBagLevel);
        markDirty();
    }

    public void setUnlockedRigSlots(int unlockedRigSlots) {
        this.unlockedRigSlots = Math.max(1, Math.min(4, unlockedRigSlots));
        markDirty();
    }

    public void setActiveRigSlot(int slot) {
        if (slot >= 1 && slot <= this.unlockedRigSlots) {
            this.activeRigSlot = slot;
            markDirty();
        }
    }

    public void setActiveBadgeId(String activeBadgeId) {
        this.activeBadgeId = activeBadgeId;
        markDirty();
    }

    public void setCatchMode(CatchMode catchMode) {
        this.catchMode = catchMode;
        markDirty();
    }

    public void setProtectTrophy(boolean protectTrophy) {
        this.protectTrophy = protectTrophy;
        markDirty();
    }

    public void setSellProtectTrophy(boolean sellProtectTrophy) {
        this.sellProtectTrophy = sellProtectTrophy;
        markDirty();
    }

    public void setControlMode(ControlMode controlMode) {
        this.controlMode = controlMode;
        markDirty();
    }

    public void setEventAlertMode(EventAlertMode eventAlertMode) {
        this.eventAlertMode = eventAlertMode;
        markDirty();
    }

    // ------------------------------------------------------------------ Rod Locker & Rigs

    public Map<String, OwnedRod> ownedRods() {
        return Collections.unmodifiableMap(ownedRods);
    }

    public Optional<OwnedRod> rod(String rodId) {
        return Optional.ofNullable(rodId == null ? null : ownedRods.get(rodId));
    }

    public boolean ownsRod(String rodId) {
        return rodId != null && ownedRods.containsKey(rodId);
    }

    public void putRod(OwnedRod rod) {
        ownedRods.put(rod.rodId(), rod);
    }

    public boolean removeRod(String rodId) {
        if (rodId == null) return false;
        boolean removed = ownedRods.remove(rodId) != null;
        if (removed) {
            for (RigLoadout rig : rigs.values()) {
                if (rodId.equals(rig.rodId())) {
                    rig.setRodId(null);
                }
            }
            markDirty();
        }
        return removed;
    }

    public Map<String, OwnedReel> ownedReels() {
        return Collections.unmodifiableMap(ownedReels);
    }

    public Optional<OwnedReel> reel(String reelId) {
        return Optional.ofNullable(reelId == null ? null : ownedReels.get(reelId));
    }

    public boolean ownsReel(String reelId) {
        return reelId != null && ownedReels.containsKey(reelId);
    }

    public void putReel(OwnedReel reel) {
        ownedReels.put(reel.reelId(), reel);
    }

    public boolean removeReel(String reelId) {
        if (reelId == null) return false;
        boolean removed = ownedReels.remove(reelId) != null;
        if (removed) {
            for (RigLoadout rig : rigs.values()) {
                if (reelId.equals(rig.reelId())) {
                    rig.setReelId(null);
                }
            }
            markDirty();
        }
        return removed;
    }

    // ------------------------------------------------------------------ Line (meters) & Hook/Lure Stock

    public Map<String, Integer> lineStock() {
        return Collections.unmodifiableMap(lineStock);
    }

    public int lineMeters(String lineId) {
        return lineId == null ? 0 : lineStock.getOrDefault(lineId, 0);
    }

    public void setLineMeters(String lineId, int meters) {
        if (lineId == null) return;
        if (meters <= 0) {
            lineStock.remove(lineId);
        } else {
            lineStock.put(lineId, meters);
        }
    }

    public Map<String, Integer> hookLureStock() {
        return Collections.unmodifiableMap(hookLureStock);
    }

    public int hookLureAmount(String hookId) {
        return hookId == null ? 0 : hookLureStock.getOrDefault(hookId, 0);
    }

    public void setHookLureAmount(String hookId, int amount) {
        if (hookId == null) return;
        if (amount <= 0) {
            hookLureStock.remove(hookId);
        } else {
            hookLureStock.put(hookId, amount);
        }
    }

    public Map<Integer, RigLoadout> rigs() {
        return Collections.unmodifiableMap(rigs);
    }

    public RigLoadout rig(int slot) {
        return rigs.computeIfAbsent(slot, RigLoadout::empty);
    }

    public RigLoadout activeRig() {
        return rig(activeRigSlot);
    }

    public void putRig(RigLoadout loadout) {
        rigs.put(loadout.slot(), loadout);
    }

    // ------------------------------------------------------------------ Fish Net & Bait Bag

    public List<CaughtFish> fishNet() {
        return Collections.unmodifiableList(new ArrayList<>(fishNet));
    }

    public void addCaughtFish(CaughtFish fish) {
        fishNet.add(fish);
    }

    public Optional<CaughtFish> findCaughtFish(long catchId) {
        for (CaughtFish f : fishNet) {
            if (f.catchId() == catchId) return Optional.of(f);
        }
        return Optional.empty();
    }

    public boolean removeCaughtFish(long catchId) {
        return fishNet.removeIf(f -> f.catchId() == catchId);
    }

    public double fishNetTotalWeightKg() {
        double sum = 0.0;
        for (CaughtFish f : fishNet) sum += f.weightKg();
        return sum;
    }

    public Map<String, Integer> baitBag() {
        return Collections.unmodifiableMap(baitBag);
    }

    public int baitAmount(String baitId) {
        return baitId == null ? 0 : baitBag.getOrDefault(baitId, 0);
    }

    public void setBaitAmount(String baitId, int amount) {
        if (baitId == null) return;
        if (amount <= 0) {
            baitBag.remove(baitId);
        } else {
            baitBag.put(baitId, amount);
        }
    }

    // ------------------------------------------------------------------ Bestiary, Missions & Badges

    public Map<String, BestiaryEntry> bestiary() {
        return Collections.unmodifiableMap(bestiary);
    }

    public Optional<BestiaryEntry> bestiaryEntry(String fishId) {
        return Optional.ofNullable(fishId == null ? null : bestiary.get(fishId));
    }

    public void putBestiary(BestiaryEntry entry) {
        bestiary.put(entry.fishId(), entry);
    }

    public Map<String, MissionProgress> missions() {
        return Collections.unmodifiableMap(missions);
    }

    public MissionProgress missionProgress(String missionId) {
        return missions.computeIfAbsent(missionId, id -> new MissionProgress(id, 0, false, false));
    }

    public void putMission(MissionProgress progress) {
        missions.put(progress.missionId(), progress);
    }

    public Set<String> unlockedBadges() {
        return Collections.unmodifiableSet(unlockedBadges);
    }

    public boolean hasBadge(String badgeId) {
        return badgeId != null && unlockedBadges.contains(badgeId);
    }

    public boolean unlockBadge(String badgeId) {
        if (badgeId == null || badgeId.isBlank()) return false;
        boolean added = unlockedBadges.add(badgeId);
        if (added) markDirty();
        return added;
    }
}
