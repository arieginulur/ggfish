package id.gukgukcraft.ggfish.hook.placeholder;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.ContentRegistry;
import id.gukgukcraft.ggfish.config.model.BadgeDefinition;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.engine.forecast.ForecastService;
import id.gukgukcraft.ggfish.mechanics.progression.LeaderboardService;
import id.gukgukcraft.ggfish.mechanics.storage.FishNetTier;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Optional;

/**
 * PlaceholderAPI Expansion untuk GGFish ({@code %ggfish_*%}).
 * <p>
 * Digunakan untuk Badge di bawah nametag (TAB / UnlimitedNameTags), Scoreboard, &amp; Hologram.
 */
public final class GGFishPlaceholderExpansion extends PlaceholderExpansion {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final GGFish plugin;

    public GGFishPlaceholderExpansion(GGFish plugin) {
        this.plugin = plugin;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "ggfish";
    }

    @Override
    public @NotNull String getAuthor() {
        return "Ardgin";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public boolean canRegister() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer offlinePlayer, @NotNull String params) {
        String key = params.toLowerCase(Locale.ROOT);

        // Global / non-profile placeholders
        if (key.equals("event_active")) {
            return plugin.getEventManager() != null ? plugin.getEventManager().primaryActiveEventSummary() : "";
        }
        if (key.equals("clock")) {
            return plugin.getFishingClock() != null ? plugin.getFishingClock().formattedClockTime() : "00:00";
        }

        // Leaderboard Hologram placeholders:
        //   %ggfish_top_<level|caught|weight|bestiary|heaviest>_<rank>_<name|value|line>%
        if (key.startsWith("top_")) {
            return resolveLeaderboardTop(key);
        }

        if (offlinePlayer == null) return "";

        // Player's own leaderboard rank: %ggfish_rank_<level|caught|weight|bestiary|heaviest>%
        if (key.startsWith("rank_")) {
            return resolveLeaderboardRank(key, offlinePlayer);
        }
        Player online = offlinePlayer.getPlayer();

        if (key.equals("zone_current")) {
            if (online == null) return "Offline";
            Optional<ZoneDefinition> zone = plugin.getZoneEngine().resolveZone(online.getLocation());
            return zone.map(z -> PLAIN.serialize(MM.deserialize(z.displayName()))).orElse("Open Water");
        }

        if (key.equals("forecast_status")) {
            ZoneDefinition zone = online != null
                ? plugin.getZoneEngine().resolveZone(online.getLocation()).orElse(null)
                : null;
            ForecastService.SlotForecast slot = plugin.getForecastService().currentForecast(zone);
            return slot.level().label();
        }

        Optional<PlayerProfile> opt = plugin.getPlayerDataCache().get(offlinePlayer.getUniqueId());
        if (opt.isEmpty()) return "";
        PlayerProfile profile = opt.get();
        ContentRegistry reg = plugin.getConfigManager().registry();

        return switch (key) {
            case "badge" -> resolveActiveBadge(profile, reg, false);
            case "badge_raw" -> resolveActiveBadge(profile, reg, true);
            case "level" -> String.valueOf(profile.fishingLevel());
            case "xp" -> String.valueOf(profile.fishingXp());
            case "xp_next" -> String.valueOf(plugin.getLevelService().xpToNextLevel(profile));
            case "total_caught" -> String.valueOf(profile.totalCaught());
            case "bestiary_unlocked" -> {
                long unlockedReg = reg.fish().values().stream()
                    .filter(f -> !f.eventOnly() && profile.bestiaryEntry(f.id()).isPresent())
                    .count();
                yield String.valueOf(unlockedReg);
            }
            case "bestiary_total" -> {
                long totalReg = reg.fish().values().stream().filter(f -> !f.eventOnly()).count();
                yield String.valueOf(totalReg);
            }
            case "bestiary_pct" -> {
                long totalReg = reg.fish().values().stream().filter(f -> !f.eventOnly()).count();
                long unlockedReg = reg.fish().values().stream()
                    .filter(f -> !f.eventOnly() && profile.bestiaryEntry(f.id()).isPresent())
                    .count();
                double pct = totalReg > 0 ? (unlockedReg * 100.0) / totalReg : 0.0;
                yield String.format(Locale.US, "%.1f%%", pct);
            }
            case "bestiary_event_unlocked" -> {
                long unlockedEvt = reg.fish().values().stream()
                    .filter(f -> f.eventOnly() && profile.bestiaryEntry(f.id()).isPresent())
                    .count();
                yield String.valueOf(unlockedEvt);
            }
            case "physical_fish_count" -> {
                int count = (online != null && plugin.getPhysicalFishService() != null)
                    ? plugin.getPhysicalFishService().scanInventory(online.getInventory()).size()
                    : 0;
                yield String.valueOf(count);
            }
            case "fishnet_weight" -> {
                FishNetTier tier = FishNetTier.ofLevel(profile.fishNetLevel());
                yield String.format(Locale.US, "%.1f / %.1f kg", profile.fishNetTotalWeightKg(), tier.maxTotalWeightKg());
            }
            default -> null;
        };
    }

    private String resolveLeaderboardTop(String key) {
        if (plugin.getLeaderboardService() == null) return "-";
        // Format: top_<category>_<rank>_<field>
        String[] parts = key.split("_");
        if (parts.length != 4) return null;
        Optional<LeaderboardService.Category> catOpt = LeaderboardService.Category.parse(parts[1]);
        if (catOpt.isEmpty()) return null;
        int rank;
        try {
            rank = Integer.parseInt(parts[2]);
        } catch (NumberFormatException e) {
            return null;
        }
        String field = parts[3];
        Optional<LeaderboardService.Entry> entryOpt = plugin.getLeaderboardService().atRank(catOpt.get(), rank);
        return switch (field) {
            case "name" -> entryOpt.map(LeaderboardService.Entry::username).orElse("-");
            case "value" -> entryOpt.map(LeaderboardService.Entry::formattedValue).orElse("-");
            case "line" -> {
                String medalColor = switch (rank) {
                    case 1 -> "§6§l";
                    case 2 -> "§f§l";
                    case 3 -> "§c§l";
                    default -> "§7";
                };
                if (entryOpt.isEmpty()) {
                    yield "§8#" + rank + " §7---";
                }
                LeaderboardService.Entry e = entryOpt.get();
                yield medalColor + "#" + rank + " §f" + e.username() + " §8- §e" + e.formattedValue();
            }
            default -> null;
        };
    }

    private String resolveLeaderboardRank(String key, OfflinePlayer offlinePlayer) {
        if (plugin.getLeaderboardService() == null) return "-";
        String catRaw = key.substring("rank_".length());
        Optional<LeaderboardService.Category> catOpt = LeaderboardService.Category.parse(catRaw);
        if (catOpt.isEmpty()) return null;
        int rank = plugin.getLeaderboardService().rankOf(catOpt.get(), offlinePlayer.getUniqueId());
        return rank > 0 ? ("#" + rank) : "-";
    }

    private static String resolveActiveBadge(PlayerProfile profile, ContentRegistry reg, boolean rawMiniMessage) {
        String badgeId = profile.activeBadgeId();
        if (badgeId == null || badgeId.isBlank()) return "";
        Optional<BadgeDefinition> def = reg.badge(badgeId);
        if (def.isEmpty()) return "";
        if (rawMiniMessage) return def.get().displayText();
        return LEGACY.serialize(MM.deserialize(def.get().displayText()));
    }
}
