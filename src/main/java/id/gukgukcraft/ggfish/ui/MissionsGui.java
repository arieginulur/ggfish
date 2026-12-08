package id.gukgukcraft.ggfish.ui;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.ContentRegistry;
import id.gukgukcraft.ggfish.config.model.BadgeDefinition;
import id.gukgukcraft.ggfish.config.model.MissionDefinition;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.ProgressionModels.MissionProgress;
import id.gukgukcraft.ggfish.hook.economy.EconomyProvider;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import id.gukgukcraft.ggfish.ui.CustomGuiSupport.SuiteTab;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** GUI Zone Missions (54-slot 1:1 dengan {@code missions.png}, 1-tap Claim Reward &amp; Pagination untuk Java &amp; Bedrock). */
public final class MissionsGui extends MenuHolder {

    private static final int[] MISSION_SLOTS = {
        10, 11, 12, 13, 14, 15, 16,
        19, 20, 21, 22, 23, 24, 25,
        28, 29, 30, 31, 32, 33, 34
    };

    private final GGFish plugin;
    private final PlayerProfile profile;
    private final boolean customOverlay;
    private int page = 0;

    public MissionsGui(GGFish plugin, Player player, PlayerProfile profile) {
        super(6, CustomGuiSupport.resolveTitle(plugin, player, SuiteTab.MISSIONS));
        this.plugin = plugin;
        this.profile = profile;
        this.customOverlay = CustomGuiSupport.hasOverlay(plugin, player, SuiteTab.MISSIONS);
    }

    @Override
    protected void render(Player player) {
        ContentRegistry reg = plugin.getConfigManager().registry();
        EconomyProvider econ = plugin.getHookManager().economy();
        ItemResolver r = plugin.getHookManager().items();

        // Row 0, Slots 4..8: Unified 5 Suite Tabs
        CustomGuiSupport.renderTopTabs(this, plugin, player, profile, SuiteTab.MISSIONS);

        // Urutkan: Siap Klaim -> Sedang Berjalan -> Selesai Diklaim
        List<MissionDefinition> ordered = new ArrayList<>(reg.missions().values());
        ordered.sort(Comparator.comparingInt(m -> {
            MissionProgress p = profile.missionProgress(m.id());
            if (p.isCompleted() && !p.isClaimed()) return 0;
            if (!p.isClaimed()) return 1;
            return 2;
        }));

        int totalPages = Math.max(1, (int) Math.ceil((double) ordered.size() / MISSION_SLOTS.length));
        if (page >= totalPages) page = totalPages - 1;

        int start = page * MISSION_SLOTS.length;
        int end = Math.min(ordered.size(), start + MISSION_SLOTS.length);
        for (int i = start; i < end; i++) {
            MissionDefinition mission = ordered.get(i);
            MissionProgress prog = profile.missionProgress(mission.id());
            int target = Math.max(1, mission.objective().amount());
            int cur = Math.min(target, prog.progress());
            boolean readyToClaim = prog.isCompleted() && !prog.isClaimed();

            var iconRef = prog.isClaimed()
                ? UiIcons.CHECK
                : (readyToClaim ? UiIcons.CLAIM : UiIcons.MISSIONS);

            GuiItemBuilder card = GuiItemBuilder.of(UiIcons.resolve(r, iconRef))
                .name(mission.displayName() + (prog.isClaimed()
                    ? " <green>(Selesai)</green>"
                    : (readyToClaim ? " <gold><bold>(KLAIM!)</bold></gold>" : "")));

            if (mission.zoneId() != null && !mission.zoneId().isBlank()) {
                String zoneLabel = reg.zone(mission.zoneId()).map(ZoneDefinition::displayName)
                    .orElse("<white>" + mission.zoneId() + "</white>");
                card.line("<gray>Zona: </gray>" + zoneLabel);
            }
            for (String line : mission.description()) {
                card.line(line);
            }
            card.blankLine()
                .line("<gray>Progres: </gray>" + progressBar(cur, target) + " <white>" + cur + " / " + target + "</white>")
                .blankLine()
                .line("<yellow>Hadiah:</yellow>");
            if (mission.rewards().fishingXp() > 0) {
                card.line(" <gray>• <yellow>+" + mission.rewards().fishingXp() + " Fishing XP</yellow></gray>");
            }
            if (mission.rewards().money() > 0) {
                card.line(" <gray>• <gold>+" + econ.format(mission.rewards().money()) + "</gold></gray>");
            }
            if (mission.rewards().unlockBadgeId() != null) {
                String badgeText = reg.badge(mission.rewards().unlockBadgeId())
                    .map(BadgeDefinition::displayText)
                    .orElse(mission.rewards().unlockBadgeId());
                card.line(" <gray>• Badge: </gray>" + badgeText);
            }
            card.blankLine()
                .line(prog.isClaimed()
                    ? "<dark_gray>Hadiah sudah diklaim</dark_gray>"
                    : (readyToClaim ? "<green><bold>▶ Klik untuk klaim hadiah!</bold></green>" : "<gray>Belum selesai</gray>"))
                .glint(readyToClaim);

            setButton(MISSION_SLOTS[i - start], card.build(), e -> {
                if (!readyToClaim) {
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                    return;
                }
                if (plugin.getProgressionService().claimMissionReward(player, profile, mission)) {
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.3f);
                    open(player);
                }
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

    private static String progressBar(int cur, int target) {
        int segs = 10;
        int filled = (int) Math.round(((double) cur / Math.max(1, target)) * segs);
        StringBuilder sb = new StringBuilder("<dark_gray>[</dark_gray><green>");
        for (int i = 0; i < segs; i++) {
            if (i == filled) sb.append("</green><dark_gray>");
            sb.append("█");
        }
        if (filled >= segs) sb.append("</green><dark_gray>");
        sb.append("]</dark_gray>");
        return sb.toString();
    }
}
