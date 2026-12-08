package id.gukgukcraft.ggfish.ui;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.ContentRegistry;
import id.gukgukcraft.ggfish.config.model.BadgeDefinition;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import id.gukgukcraft.ggfish.mechanics.progression.LeaderboardService;
import id.gukgukcraft.ggfish.ui.CustomGuiSupport.SuiteTab;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * GUI Profile statistik pemancing &amp; pemilih Achievement Badge (54-slot 1:1 dengan {@code profile.png}).
 */
public final class ProfileBadgesGui extends MenuHolder {

    private static final int[] BADGE_SLOTS = {
        12, 13, 14, 15, 16, 17,
        21, 22, 23, 24, 25, 26,
        30, 31, 32, 33, 34, 35,
        39, 40, 41, 42, 43, 44
    };

    private final GGFish plugin;
    private final PlayerProfile profile;
    private final boolean customOverlay;
    private int page = 0;

    public ProfileBadgesGui(GGFish plugin, Player player, PlayerProfile profile) {
        super(6, CustomGuiSupport.resolveTitle(plugin, player, SuiteTab.PROFILE));
        this.plugin = plugin;
        this.profile = profile;
        this.customOverlay = CustomGuiSupport.hasOverlay(plugin, player, SuiteTab.PROFILE);
    }

    @Override
    protected void render(Player player) {
        ContentRegistry reg = plugin.getConfigManager().registry();
        ItemResolver r = plugin.getHookManager().items();
        long xpNext = plugin.getLevelService().xpToNextLevel(profile);

        // Row 0, Slots 4..8: Unified 5 Suite Tabs
        CustomGuiSupport.renderTopTabs(this, plugin, player, profile, SuiteTab.PROFILE);

        // Slot 19 (Left gold ANGLER pedestal): Stats Card + Live Leaderboard Rank
        String activeBadgeText = profile.activeBadgeId() == null
            ? "<dark_gray>Belum dipasang</dark_gray>"
            : reg.badge(profile.activeBadgeId()).map(BadgeDefinition::displayText).orElse(profile.activeBadgeId());

        int rankLevel = plugin.getLeaderboardService().rankOf(LeaderboardService.Category.LEVEL, player.getUniqueId());
        int rankCaught = plugin.getLeaderboardService().rankOf(LeaderboardService.Category.CAUGHT, player.getUniqueId());
        String rankLabel = (rankLevel > 0 ? "<gold>#" + rankLevel + "</gold> Level" : "<dark_gray>—</dark_gray> Level")
            + " <dark_gray>·</dark_gray> "
            + (rankCaught > 0 ? "<aqua>#" + rankCaught + "</aqua> Caught" : "<dark_gray>—</dark_gray> Caught");

        setButton(19, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.PROFILE))
            .name("<aqua><bold>Profil Pemancing — " + player.getName() + "</bold></aqua>")
            .line("<gray>Fishing Level : <green>Lv " + profile.fishingLevel() + "</green></gray>")
            .line("<gray>Fishing XP    : <yellow>" + profile.fishingXp()
                + (xpNext > 0 ? " / " + xpNext : " (MAX)") + "</yellow></gray>")
            .line("<gray>Total Tangkap : <white>" + profile.totalCaught() + " ekor</white></gray>")
            .line("<gray>Total Berat   : <white>" + String.format("%.2f kg", profile.totalWeightCaught()) + "</white></gray>")
            .line("<gray>Peringkat     : </gray>" + rankLabel)
            .line("<gray>Badges Terbuka: <gold>" + profile.unlockedBadges().size() + " / " + reg.badges().size() + "</gold></gray>")
            .line("<gray>Badge Aktif   : </gray>" + activeBadgeText)
            .blankLine()
            .line("<yellow>▶ Klik untuk lihat Leaderboard (/fish top)</yellow>")
            .glint(profile.activeBadgeId() != null)
            .build(),
            e -> {
                player.closeInventory();
                player.performCommand("fish top");
            });

        // Right 6x4 Badge Grid (Slots 12..44) with pagination
        List<BadgeDefinition> badges = new ArrayList<>(reg.badges().values());
        int totalPages = Math.max(1, (int) Math.ceil((double) badges.size() / BADGE_SLOTS.length));
        if (page >= totalPages) page = totalPages - 1;

        int start = page * BADGE_SLOTS.length;
        int end = Math.min(badges.size(), start + BADGE_SLOTS.length);
        for (int i = start; i < end; i++) {
            BadgeDefinition badge = badges.get(i);
            boolean unlocked = profile.hasBadge(badge.id());
            boolean active = badge.id().equals(profile.activeBadgeId());

            GuiItemBuilder card = unlocked
                ? GuiItemBuilder.of(r.resolve(badge.icon()))
                    .name(badge.displayText() + (active ? " <green>(Dipakai)</green>" : ""))
                    .line("<gray>" + badge.description() + "</gray>")
                    .blankLine()
                    .line(active ? "<yellow>Klik untuk melepas Badge</yellow>" : "<green>Klik untuk memasang Badge ini</green>")
                    .glint(active)
                : GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.LOCK))
                    .name("<dark_gray><bold>Badge Terkunci</bold></dark_gray>")
                    .line("<gray>" + badge.description() + "</gray>")
                    .blankLine()
                    .line("<dark_gray>Selesaikan Zone Mission untuk membuka.</dark_gray>");

            setButton(BADGE_SLOTS[i - start], card.build(), e -> {
                if (!unlocked) {
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                    return;
                }
                profile.setActiveBadgeId(active ? null : badge.id());
                plugin.getPlayerDataCache().saveProfileAsync(profile);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.9f, 1.25f);
                open(player);
            });
        }

        // Row 5, Slots 45..47: Wide HUB MENU button
        CustomGuiSupport.renderHubMenuButton(this, plugin, player, profile, customOverlay, 45, 46, 47);

        if (page > 0) {
            setButton(48, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.ARROW_PREV))
                .name("<aqua>◀ Halaman Sebelumnya</aqua>").build(),
                e -> { page--; open(player); });
        }
        if (page + 1 < totalPages) {
            setButton(53, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.ARROW_NEXT))
                .name("<aqua>Halaman Berikutnya ▶</aqua>").build(),
                e -> { page++; open(player); });
        }

        if (!customOverlay) {
            fillBackground(Material.BLACK_STAINED_GLASS_PANE);
        }
    }
}
