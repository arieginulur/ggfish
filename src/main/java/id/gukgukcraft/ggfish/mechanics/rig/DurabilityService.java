package id.gukgukcraft.ggfish.mechanics.rig;

import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.config.MainSettings;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.RigLoadout;
import id.gukgukcraft.ggfish.engine.loot.RolledFish;
import id.gukgukcraft.ggfish.mechanics.storage.BaitBagService;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Menerapkan keausan (durability wear) per tangkapan pada Rod, Reel, Line, Lure,
 * serta konsumsi 1 Bait (khusus Standard Hook) sesuai rumus di {@code 02-GAME-DESIGN.md}.
 */
public final class DurabilityService {

    public record WearReport(
        double rodReelWear,
        boolean lineSnappedByWear,
        boolean lureBrokeByWear,
        List<String> warnings
    ) {}

    private final ConfigManager configManager;
    private final RigItemService rigItems;
    private BaitBagService baitBagService;

    public DurabilityService(ConfigManager configManager, RigItemService rigItems) {
        this.configManager = configManager;
        this.rigItems = rigItems;
    }

    public void setBaitBagService(BaitBagService baitBagService) {
        this.baitBagService = baitBagService;
    }

    public WearReport applyCatchWear(
        Player player,
        PlayerProfile profile,
        RigLoadout rig,
        RigBalanceEvaluator.Assessment assessment,
        RolledFish fish
    ) {
        MainSettings.Rig rigCfg = configManager.settings().rig();
        List<String> warnings = new ArrayList<>();

        double rodMaxWeight = assessment.rod() != null ? Math.max(0.1, assessment.rod().maxWeightKg()) : 5.0;
        double loadFactor = Math.min(3.0, 0.6 + 0.8 * (fish.weightKg() / rodMaxWeight));
        double tierFactor = rigCfg.tierWearFactors().getOrDefault(fish.weightTier(), 1.0);
        double mismatchFactor = rigCfg.mismatchWearFactors().getOrDefault(assessment.balance(), 1.0);

        double wear = rigCfg.baseWear() * loadFactor * tierFactor * mismatchFactor;
        double warnPct = rigCfg.lowDurabilityWarnPct();

        // 1. Rod & Reel permanen (tidak pernah hancur, berhenti di 0%)
        if (assessment.ownedRod() != null && assessment.rod() != null) {
            assessment.ownedRod().applyWear(wear);
            assessment.ownedRod().incrementCaught();
            if (assessment.ownedRod().isBroken()) {
                warnings.add("Rod kamu rusak (0%)! Perbaiki di NPC Tackle & Repair.");
            } else if (RigBalanceEvaluator.pct(assessment.ownedRod().durability(), assessment.rod().maxDurability()) < warnPct) {
                warnings.add("Durability Rod rendah (<" + (int) warnPct + "%).");
            }
        }
        if (assessment.ownedReel() != null && assessment.reel() != null) {
            assessment.ownedReel().applyWear(wear);
            if (assessment.ownedReel().isBroken()) {
                warnings.add("Reel kamu rusak (0%)! Perbaiki di NPC Tackle & Repair.");
            } else if (RigBalanceEvaluator.pct(assessment.ownedReel().durability(), assessment.reel().maxDurability()) < warnPct) {
                warnings.add("Durability Reel rendah (<" + (int) warnPct + "%).");
            }
        }

        // 2. Line consumable
        boolean lineBroke = false;
        if (assessment.line() != null) {
            double nextLineDur = rig.lineDurability() - assessment.line().wearPerCatch();
            if (nextLineDur <= 0.0) {
                rig.applyLineSnap();
                lineBroke = true;
                warnings.add("Line habis (0% durability) dan putus beserta Hook/Lure!");
            } else {
                rig.setLineDurability(nextLineDur);
                if (RigBalanceEvaluator.pct(nextLineDur, assessment.line().maxDurability()) < warnPct) {
                    warnings.add("Durability Line tinggal "
                        + (int) RigBalanceEvaluator.pct(nextLineDur, assessment.line().maxDurability()) + "%!");
                }
            }
        }

        // 3. Lure durability atau konsumsi 1 Bait
        boolean lureBroke = false;
        if (!lineBroke && assessment.hookLure() != null) {
            if (assessment.hookLure().hasDurability()) {
                double nextLureDur = rig.hookOrLureDurability() - assessment.hookLure().wearPerCatch();
                if (nextLureDur <= 0.0) {
                    rig.setHookOrLure(null, 0.0);
                    lureBroke = true;
                    warnings.add("Lure kamu rusak habis (0% durability).");
                } else {
                    rig.setHookOrLureDurability(nextLureDur);
                    if (RigBalanceEvaluator.pct(nextLureDur, assessment.hookLure().maxDurability()) < warnPct) {
                        warnings.add("Durability Lure tinggal "
                            + (int) RigBalanceEvaluator.pct(nextLureDur, assessment.hookLure().maxDurability()) + "%!");
                    }
                }
            } else if (assessment.hookLure().requiresBait() && rig.baitAmount() > 0) {
                String activeBaitId = rig.baitId();
                int remaining = rig.baitAmount() - 1;
                if (remaining <= 0) {
                    rig.clearBait();
                    BaitBagService.RefillResult refill = baitBagService != null
                        ? baitBagService.tryAutoRefill(profile, rig, activeBaitId)
                        : BaitBagService.RefillResult.none();
                    if (refill.refilled()) {
                        warnings.add("Auto-Refill Bait: +" + refill.amountLoaded() + " dari Bait Bag!");
                    } else {
                        warnings.add("Bait pada Alat Pancing habis (stok Bait Bag kosong)!");
                    }
                } else {
                    rig.setBait(activeBaitId, remaining);
                }
            }
        }

        profile.recordCatchStats(fish.weightKg());
        if (player != null && player.isOnline()) {
            rigItems.refreshEquippedRod(player, profile);
        }

        return new WearReport(wear, lineBroke, lureBroke, Collections.unmodifiableList(warnings));
    }
}
