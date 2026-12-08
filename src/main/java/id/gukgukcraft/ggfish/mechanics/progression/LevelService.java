package id.gukgukcraft.ggfish.mechanics.progression;

import id.gukgukcraft.ggfish.api.event.GGFishLevelUpEvent;
import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.config.MainSettings;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/** Mengelola pemberian Fishing XP dan kenaikan level hingga Level Cap (default Lv 50). */
public final class LevelService {

    public record LevelUpResult(int oldLevel, int newLevel, long xpAdded, boolean leveledUp) {}

    private final ConfigManager configManager;

    public LevelService(ConfigManager configManager) {
        this.configManager = configManager;
    }

    public LevelUpResult awardXp(Player player, PlayerProfile profile, long xpAmount) {
        MainSettings.Progression prog = configManager.settings().progression();
        int oldLevel = profile.fishingLevel();
        int maxLevel = prog.maxLevel();

        if (oldLevel >= maxLevel || xpAmount <= 0L) {
            return new LevelUpResult(oldLevel, oldLevel, 0L, false);
        }

        long currentXp = profile.fishingXp() + xpAmount;
        int currentLevel = oldLevel;

        while (currentLevel < maxLevel) {
            long needed = prog.xpRequiredForLevel(currentLevel + 1);
            if (needed <= 0L || currentXp < needed) break;
            currentXp -= needed;
            currentLevel++;
        }

        if (currentLevel >= maxLevel) {
            currentLevel = maxLevel;
            currentXp = 0L;
        }

        profile.setFishingLevel(currentLevel);
        profile.setFishingXp(currentXp);

        boolean leveledUp = currentLevel > oldLevel;
        if (leveledUp && player != null && player.isOnline()) {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.15f);
            configManager.messages().send(player, "progression.level-up",
                Placeholder.unparsed("level", String.valueOf(currentLevel)));
            Bukkit.getPluginManager().callEvent(new GGFishLevelUpEvent(player, oldLevel, currentLevel, xpAmount));
        }

        return new LevelUpResult(oldLevel, currentLevel, xpAmount, leveledUp);
    }

    public LevelUpResult setLevel(Player player, PlayerProfile profile, int targetLevel) {
        MainSettings.Progression prog = configManager.settings().progression();
        int oldLevel = profile.fishingLevel();
        int clamped = Math.max(1, Math.min(prog.maxLevel(), targetLevel));
        profile.setFishingLevel(clamped);
        profile.setFishingXp(0L);
        boolean leveledUp = clamped > oldLevel;
        if (leveledUp && player != null && player.isOnline()) {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.15f);
            configManager.messages().send(player, "progression.level-up",
                Placeholder.unparsed("level", String.valueOf(clamped)));
            Bukkit.getPluginManager().callEvent(new GGFishLevelUpEvent(player, oldLevel, clamped, 0L));
        }
        return new LevelUpResult(oldLevel, clamped, 0L, leveledUp);
    }

    public long xpToNextLevel(PlayerProfile profile) {
        MainSettings.Progression prog = configManager.settings().progression();
        if (profile.fishingLevel() >= prog.maxLevel()) return 0L;
        return prog.xpRequiredForLevel(profile.fishingLevel() + 1);
    }
}
