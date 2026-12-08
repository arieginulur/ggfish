package id.gukgukcraft.ggfish.engine.loot;

import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.config.model.Enums.DepthLayer;
import id.gukgukcraft.ggfish.config.model.Enums.Weather;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Bait;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.HookLure;
import id.gukgukcraft.ggfish.config.model.WaterType;
import id.gukgukcraft.ggfish.config.model.WeightTier;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;
import id.gukgukcraft.ggfish.engine.zone.WaterEnvironment;
import id.gukgukcraft.ggfish.mechanics.rig.RigBalanceEvaluator;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Weighted loot roller untuk GGFish:
 * memfilter berdasarkan zona, tipe air, kedalaman, Hook/Lure weight range, serta
 * menerapkan bobot Bait/Lure tags, cuaca, peak-hours, dan kurva Weight Tiers realistis.
 */
public final class LootEngine {

    public record Context(
        ZoneDefinition zone,
        WaterType inferredWaterType,
        WaterEnvironment water,
        DepthLayer effectiveDepth,
        Weather weather,
        RigBalanceEvaluator.Assessment rig,
        double forecastWeightBonus,
        int minuteOfDay,
        Set<String> activeEventFishIds,
        double extraLuckBonus
    ) {}

    private record Candidate(FishDefinition fish, double weight) {}

    private final ConfigManager configManager;

    public LootEngine(ConfigManager configManager) {
        this.configManager = configManager;
    }

    public Optional<RolledFish> roll(Context ctx) {
        // Perairan di luar zona Frontier yang terdaftar (dan bukan Hunt Vortex aktif) -> tidak ada ikan (dead water).
        if (ctx.zone() == null && ctx.activeEventFishIds().isEmpty()) {
            return Optional.empty();
        }
        // Pass 1: Strict (Zone + WaterType + DepthLayer + Hook weight range + Gear requirements)
        List<Candidate> pool = buildPool(ctx, true, true);
        // Pass 2: Longgarkan depth-layer di dalam zona yang sama (tanpa pernah mengambil ikan dari zona lain!)
        if (pool.isEmpty()) {
            pool = buildPool(ctx, false, true);
        }
        if (pool.isEmpty()) return Optional.empty();

        double totalWeight = 0.0;
        for (Candidate c : pool) totalWeight += c.weight();

        double roll = ThreadLocalRandom.current().nextDouble() * totalWeight;
        FishDefinition chosen = pool.get(pool.size() - 1).fish();
        double acc = 0.0;
        for (Candidate c : pool) {
            acc += c.weight();
            if (roll <= acc) {
                chosen = c.fish();
                break;
            }
        }

        return Optional.of(rollWeightAndStats(chosen, ctx));
    }

    private List<Candidate> buildPool(Context ctx, boolean strictDepthLayer, boolean strictZone) {
        List<Candidate> candidates = new ArrayList<>();
        HookLure hook = ctx.rig().hookLure();
        Bait bait = ctx.rig().bait();
        WaterType waterType = ctx.zone() != null
            ? ctx.zone().waterType()
            : (ctx.inferredWaterType() != null ? ctx.inferredWaterType() : WaterType.FRESHWATER);
        String zoneId = ctx.zone() != null ? ctx.zone().id() : null;

        for (FishDefinition fish : configManager.registry().fish().values()) {
            if (fish.eventOnly() && !ctx.activeEventFishIds().contains(fish.id())) {
                continue;
            }

            FishDefinition.Conditions cond = fish.conditions();
            if (strictZone && zoneId != null && !cond.zones().isEmpty() && !cond.zones().contains(zoneId)) {
                continue;
            }
            if (!cond.waterTypes().isEmpty() && !cond.waterTypes().contains(waterType)) {
                continue;
            }
            if (ctx.water().inWater() && ctx.water().depth() < cond.minDepth()) {
                continue;
            }
            boolean depthMatches = cond.depthLayers().isEmpty() || cond.depthLayers().contains(ctx.effectiveDepth());
            if (strictDepthLayer && !depthMatches) {
                continue;
            }
            if (hook != null && !overlapsWeightRange(fish, hook)) {
                continue;
            }
            if (gearMismatchReason(fish, ctx.rig()).isPresent()) {
                continue;
            }

            double weight = fish.lootWeight();
            if (depthMatches && !cond.depthLayers().isEmpty()) {
                weight *= 1.45;
            }

            // Modifikasi bobot berdasarkan Bait / Lure attraction tags
            if (hook != null && hook.isLure() && !hook.targetTags().isEmpty()) {
                weight *= intersects(hook.targetTags(), fish.tags()) ? 1.75 : 0.50;
            } else if (bait != null && !bait.attractedTags().isEmpty()) {
                weight *= intersects(bait.attractedTags(), fish.tags()) ? 1.65 : 0.45;
            }

            // Bonus cuaca & peak-hours
            if (!cond.preferredWeathers().isEmpty() && cond.preferredWeathers().contains(ctx.weather())) {
                weight *= 1.25;
            }
            if (!cond.peakHours().isEmpty() && isInPeakHours(cond.peakHours(), ctx.minuteOfDay())) {
                weight *= 1.25;
            }

            if (weight > 0.0) {
                candidates.add(new Candidate(fish, weight));
            }
        }
        return candidates;
    }

    /** Deteksi otomatis Freshwater vs Saltwater dari biome (penting untuk map default Minecraft). */
    public static WaterType inferWaterType(Location location) {
        if (location == null || location.getWorld() == null) return WaterType.FRESHWATER;
        String biome = location.getBlock().getBiome().key().asString().toLowerCase(Locale.ROOT);
        if (biome.contains("ocean") || biome.contains("beach") || biome.contains("stony_shore")) {
            return WaterType.SALTWATER;
        }
        return WaterType.FRESHWATER;
    }

    private RolledFish rollWeightAndStats(FishDefinition fish, Context ctx) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        // Distribusi triangular alami (dominan Common, ekor langka Trophy ~5-10% / Unique ~0.5-1.5%)
        double baseU = (rng.nextDouble() + rng.nextDouble()) * 0.5;
        double effectiveLuck = ctx.rig().totalLuck() + Math.max(0.0, ctx.extraLuckBonus());
        double luckBoost = clamp(effectiveLuck / 135.0, 0.0, 0.25);
        double peakShift = clamp((ctx.forecastWeightBonus() - 1.0) * 0.18, 0.0, 0.10);
        double u = clamp(Math.pow(baseU, 1.0 / (1.0 + luckBoost + peakShift)), 0.0, 1.0);

        HookLure hook = ctx.rig().hookLure();
        double minW = fish.minWeightKg();
        double maxW = fish.maxWeightKg();
        if (hook != null) {
            double clampedMin = Math.max(minW, hook.minFishWeightKg());
            double clampedMax = Math.min(maxW, hook.maxFishWeightKg());
            if (clampedMin < clampedMax) {
                minW = clampedMin;
                maxW = clampedMax;
            }
        }

        double weightKg = round2(minW + u * (maxW - minW));
        WeightTier tier = WeightTier.fromCurve(fish.curvePosition(weightKg));
        double lengthVariance = 0.94 + rng.nextDouble() * 0.12;
        double lengthCm = round1(weightKg * fish.lengthCmPerKg() * lengthVariance);
        double baseValue = round2(weightKg * fish.basePricePerKg() * tier.priceMultiplier());
        String originZone = ctx.zone() != null ? ctx.zone().id() : "open_water";

        return new RolledFish(fish, weightKg, lengthCm, tier, originZone, baseValue, ctx.effectiveDepth());
    }

    public static Weather detectWeather(World world) {
        if (world == null) return Weather.CLEAR;
        if (world.isThundering()) return Weather.STORM;
        if (world.hasStorm()) return Weather.RAIN;
        return Weather.CLEAR;
    }

    public static int currentWorldMinuteOfDay(World world) {
        if (world == null) return 720;
        // 0 ticks = 06:00, 24000 ticks = 24 jam (1440 menit)
        long ticks = (world.getTime() + 6000L) % 24000L;
        return (int) ((ticks * 1440L) / 24000L);
    }

    private static boolean overlapsWeightRange(FishDefinition fish, HookLure hook) {
        return fish.maxWeightKg() >= hook.minFishWeightKg()
            && fish.minWeightKg() <= hook.maxFishWeightKg();
    }

    private static boolean intersects(Set<String> a, Set<String> b) {
        for (String s : a) {
            if (b.contains(s)) return true;
        }
        return false;
    }

    /**
     * Memeriksa syarat gear/umpan khusus pada ikan Apex / Event ({@code required-hooks}, {@code required-baits}, {@code min-rod-load-kg}).
     * Mengembalikan alasan singkat bila Rig belum memenuhi syarat, atau {@link Optional#empty()} jika lolos.
     */
    public static Optional<String> gearMismatchReason(FishDefinition fish, RigBalanceEvaluator.Assessment rig) {
        if (fish == null || rig == null) return Optional.empty();
        FishDefinition.Conditions cond = fish.conditions();
        if (!cond.hasGearRequirements()) return Optional.empty();

        if (cond.minRodLoadKg() > 0.0) {
            double rodMax = rig.rod() != null ? rig.rod().maxWeightKg() : 0.0;
            if (rodMax < cond.minRodLoadKg()) {
                return Optional.of("Rod minimal " + String.format("%.0fkg", cond.minRodLoadKg()));
            }
        }
        HookLure hook = rig.hookLure();
        if (!cond.requiredHooks().isEmpty()) {
            if (hook == null || !cond.requiredHooks().contains(hook.id().toLowerCase(Locale.ROOT))) {
                return Optional.of("Butuh Hook/Lure: " + String.join(" / ", cond.requiredHooks()));
            }
        }
        // Required baits berlaku untuk Standard Hook (Lure yang masuk requiredHooks tidak butuh Bait)
        if (!cond.requiredBaits().isEmpty() && (hook == null || hook.requiresBait())) {
            Bait bait = rig.bait();
            if (bait == null || !cond.requiredBaits().contains(bait.id().toLowerCase(Locale.ROOT))) {
                return Optional.of("Butuh Umpan: " + String.join(" / ", cond.requiredBaits()));
            }
        }
        return Optional.empty();
    }

    private static boolean isInPeakHours(List<FishDefinition.TimeWindow> windows, int minuteOfDay) {
        for (FishDefinition.TimeWindow w : windows) {
            if (w.contains(minuteOfDay)) return true;
        }
        return false;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
