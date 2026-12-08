package id.gukgukcraft.ggfish.mechanics.rig;

import id.gukgukcraft.ggfish.config.ContentRegistry;
import id.gukgukcraft.ggfish.config.model.Enums.RigBalance;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Bait;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.HookLure;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Line;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Reel;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Rod;
import id.gukgukcraft.ggfish.database.model.OwnedReel;
import id.gukgukcraft.ggfish.database.model.OwnedRod;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.RigLoadout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Mengevaluasi kelengkapan dan keseimbangan (Balanced / Mismatched / Risky) suatu {@link RigLoadout}.
 * Reel lintas-level selalu diizinkan, namun memengaruhi indikator keseimbangan dan faktor keausan.
 */
public final class RigBalanceEvaluator {

    public record Assessment(
        boolean castReady,
        RigBalance balance,
        Rod rod,
        OwnedRod ownedRod,
        Reel reel,
        OwnedReel ownedReel,
        Line line,
        HookLure hookLure,
        Bait bait,
        List<String> issues,
        List<String> warnings
    ) {
        public double effectiveMaxWeightKg() {
            if (rod == null) return 0.0;
            if (line == null) return rod.maxWeightKg();
            return Math.min(rod.maxWeightKg(), line.maxLoadKg());
        }

        public double totalLuck() {
            double luck = rod != null ? rod.baseLuck() : 0.0;
            if (hookLure != null) luck += hookLure.luck();
            return luck;
        }

        public double totalLureSpeed() {
            double speed = hookLure != null ? hookLure.lureSpeed() : 1.0;
            if (hookLure != null && hookLure.requiresBait() && bait != null) {
                speed *= bait.lureSpeedBonus();
            }
            return speed;
        }
    }

    private RigBalanceEvaluator() {}

    public static Assessment evaluate(PlayerProfile profile, RigLoadout rig, ContentRegistry registry, double lowDurabilityWarnPct) {
        List<String> issues = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        Rod rod = registry.rod(rig.rodId()).orElse(null);
        OwnedRod ownedRod = rod != null ? profile.rod(rod.id()).orElse(null) : null;
        if (rod == null || ownedRod == null) {
            issues.add("Belum ada Rod terpasang.");
        } else if (ownedRod.isBroken()) {
            issues.add("Rod rusak (0% durability) — perbaiki di NPC Tackle & Repair.");
        } else if (pct(ownedRod.durability(), rod.maxDurability()) < lowDurabilityWarnPct) {
            warnings.add("Durability Rod rendah (<" + (int) lowDurabilityWarnPct + "%).");
        }

        Reel reel = registry.reel(rig.reelId()).orElse(null);
        OwnedReel ownedReel = reel != null ? profile.reel(reel.id()).orElse(null) : null;
        if (reel == null || ownedReel == null) {
            issues.add("Belum ada Reel terpasang.");
        } else if (ownedReel.isBroken()) {
            issues.add("Reel rusak (0% durability) — perbaiki di NPC Tackle & Repair.");
        } else if (pct(ownedReel.durability(), reel.maxDurability()) < lowDurabilityWarnPct) {
            warnings.add("Durability Reel rendah (<" + (int) lowDurabilityWarnPct + "%).");
        }

        Line line = registry.line(rig.lineId()).orElse(null);
        if (line == null) {
            issues.add("Belum ada Line (senar) terpasang.");
        } else if (rig.lineDurability() <= 0.0) {
            issues.add("Line habis/putus (0% durability).");
        } else if (pct(rig.lineDurability(), line.maxDurability()) < lowDurabilityWarnPct) {
            warnings.add("Durability Line rendah (<" + (int) lowDurabilityWarnPct + "%), risiko putus!");
        }

        HookLure hookLure = registry.hookLure(rig.hookOrLureId()).orElse(null);
        if (hookLure == null) {
            issues.add("Belum ada Hook / Lure terpasang.");
        } else if (hookLure.hasDurability() && rig.hookOrLureDurability() <= 0.0) {
            issues.add("Lure rusak (0% durability).");
        } else if (hookLure.hasDurability() && pct(rig.hookOrLureDurability(), hookLure.maxDurability()) < lowDurabilityWarnPct) {
            warnings.add("Durability Lure rendah (<" + (int) lowDurabilityWarnPct + "%).");
        }

        Bait bait = registry.bait(rig.baitId()).orElse(null);
        if (hookLure != null && hookLure.requiresBait()) {
            if (bait == null || rig.baitAmount() <= 0) {
                issues.add("Standard Hook memerlukan Bait (umpan kosong).");
            }
        }

        // Evaluasi keseimbangan Rod vs Line vs Reel
        RigBalance balance = RigBalance.BALANCED;
        if (rod != null && line != null) {
            if (line.maxLoadKg() > rod.maxWeightKg() * 1.25) {
                balance = RigBalance.RISKY;
                warnings.add("Line terlalu berat untuk Rod — risiko wear tinggi!");
            } else if (line.maxLoadKg() < rod.recommendedLineMinKg() * 0.75) {
                balance = RigBalance.RISKY;
                warnings.add("Line terlalu tipis untuk Rod — risiko Line Snap tinggi!");
            } else if (line.maxLoadKg() < rod.recommendedLineMinKg() || line.maxLoadKg() > rod.recommendedLineMaxKg()) {
                balance = RigBalance.MISMATCHED;
                warnings.add("Line di luar rentang rekomendasi Rod ("
                    + formatKg(rod.recommendedLineMinKg()) + "–" + formatKg(rod.recommendedLineMaxKg()) + ").");
            }
        }

        if (rod != null && reel != null) {
            if (reel.maxDragKg() > rod.maxWeightKg() * 1.50) {
                balance = RigBalance.RISKY;
                warnings.add("Drag Reel jauh melebihi kapasitas Rod (build ekstrem).");
            } else if (reel.maxDragKg() > rod.maxWeightKg() * 1.15 && balance == RigBalance.BALANCED) {
                balance = RigBalance.MISMATCHED;
                warnings.add("Drag Reel agak kuat untuk Rod ini (wear sedikit lebih cepat).");
            }
        }

        return new Assessment(
            issues.isEmpty(),
            balance,
            rod,
            ownedRod,
            reel,
            ownedReel,
            line,
            hookLure,
            bait,
            Collections.unmodifiableList(issues),
            Collections.unmodifiableList(warnings)
        );
    }

    public static double pct(double current, double max) {
        if (max <= 0.0) return 0.0;
        return Math.max(0.0, Math.min(100.0, (current / max) * 100.0));
    }

    public static String formatKg(double kg) {
        return kg == Math.floor(kg) ? String.format("%.0fkg", kg) : String.format("%.1fkg", kg);
    }
}
