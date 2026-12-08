package id.gukgukcraft.ggfish.config.model;

import id.gukgukcraft.ggfish.config.model.Enums.HookType;

import java.util.Set;

/** Immutable record untuk seluruh komponen Rig (tackle/*.yml). */
public final class TackleDefinitions {

    private TackleDefinitions() {}

    public record Rod(
        String id,
        String displayName,
        ItemRef item,
        int requiredLevel,
        double price,
        WaterType zoneAffinity,
        double maxWeightKg,
        double recommendedLineMinKg,
        double recommendedLineMaxKg,
        double control,
        double baseLuck,
        double maxDurability,
        double repairCostPerPoint
    ) {}

    public record Reel(
        String id,
        String displayName,
        ItemRef item,
        int requiredLevel,
        double price,
        double reelSpeed,
        double resilience,
        double maxDragKg,
        double maxDurability,
        double repairCostPerPoint
    ) {}

    public record Line(
        String id,
        String displayName,
        ItemRef item,
        int requiredLevel,
        double price,
        double maxDurability,
        double wearPerCatch,
        double maxLoadKg,
        double tensionTolerance
    ) {}

    /**
     * Standard Hook (wajib Bait, tanpa durability) atau Lure (tanpa Bait, punya durability).
     */
    public record HookLure(
        String id,
        HookType type,
        String displayName,
        ItemRef item,
        String bobberDisplayRef,
        int requiredLevel,
        double price,
        double maxDurability,
        double wearPerCatch,
        double minFishWeightKg,
        double maxFishWeightKg,
        double lureSpeed,
        double luck,
        Set<String> targetTags
    ) {
        public boolean isLure() { return type == HookType.LURE; }
        public boolean requiresBait() { return type == HookType.STANDARD_HOOK; }
        public boolean hasDurability() { return isLure() && maxDurability > 0; }
    }

    public record Bait(
        String id,
        String displayName,
        ItemRef item,
        int requiredLevel,
        double price,
        double lureSpeedBonus,
        Set<String> attractedTags
    ) {}
}
