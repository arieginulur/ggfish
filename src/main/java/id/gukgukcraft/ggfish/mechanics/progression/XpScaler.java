package id.gukgukcraft.ggfish.mechanics.progression;

import id.gukgukcraft.ggfish.config.MainSettings;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Rod;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;
import id.gukgukcraft.ggfish.engine.loot.RolledFish;

/**
 * Menghitung Fishing XP dengan aturan:
 * <ul>
 *     <li>Weight Tier multiplier ({@code YOUNG 0.75x, COMMON 1.0x, TROPHY 1.6x, UNIQUE 2.5x})</li>
 *     <li>Tackle XP Scaling (Overpowered Gear ↓ 25–50%, Balanced 100%, Light Tackle ↑ +20–35%)</li>
 *     <li>Out-of-Zone XP Cap (anti XP-leeching di zona jauh di atas level)</li>
 *     <li>Sport Release Bonus (+35% XP)</li>
 * </ul>
 */
public final class XpScaler {

    public enum Rating {
        OVERPOWERED("<red>⬇ Overpowered Gear</red>"),
        BALANCED("<gray>Balanced</gray>"),
        SPORT_FISHING("<green>⬆ Light Tackle Bonus</green>");

        private final String displayTag;
        Rating(String displayTag) { this.displayTag = displayTag; }
        public String displayTag() { return displayTag; }
    }

    public record Result(
        long finalXp,
        double tackleMultiplier,
        Rating rating,
        boolean outOfZoneCapped,
        boolean releaseBonus
    ) {}

    private static final double RELEASE_XP_MULTIPLIER = 1.35;

    private XpScaler() {}

    public static Result calculate(
        RolledFish fish,
        Rod rod,
        ZoneDefinition zone,
        int playerLevel,
        boolean released,
        MainSettings.Progression settings
    ) {
        double base = fish.definition().baseXp() * fish.weightTier().xpMultiplier();

        double ratio = (rod != null && rod.maxWeightKg() > 0.0)
            ? fish.weightKg() / rod.maxWeightKg()
            : 0.5;

        double tackleMult;
        Rating rating;
        if (ratio < 0.15) {
            tackleMult = 0.25 + (ratio / 0.15) * 0.25;
            rating = Rating.OVERPOWERED;
        } else if (ratio >= 0.65) {
            double extra = Math.min(1.0, (ratio - 0.65) / 0.35);
            tackleMult = 1.20 + extra * 0.15;
            rating = Rating.SPORT_FISHING;
        } else {
            tackleMult = 1.0;
            rating = Rating.BALANCED;
        }

        boolean capped = false;
        if (settings.outOfZoneXpCapEnabled()
            && zone != null
            && (zone.recommendedLevel() - playerLevel) > settings.outOfZoneMaxLevelDiff()) {
            capped = true;
            if (tackleMult > 1.0) {
                tackleMult = 1.0;
                rating = Rating.BALANCED;
            }
        }

        double xp = base * tackleMult;
        if (capped) {
            double maxXpForLevel = Math.max(40.0, playerLevel * 12.0);
            xp = Math.min(xp, maxXpForLevel);
        }

        if (released) {
            xp *= RELEASE_XP_MULTIPLIER;
        }

        long finalXp = Math.max(1L, Math.round(xp));
        return new Result(finalXp, tackleMult, rating, capped, released);
    }
}
