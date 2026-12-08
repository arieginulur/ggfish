package id.gukgukcraft.ggfish.ui;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.ContentRegistry;
import id.gukgukcraft.ggfish.config.model.Enums.DepthLayer;
import id.gukgukcraft.ggfish.config.model.EventDefinition;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.config.model.FishDefinition.TimeWindow;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Bait;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.HookLure;
import id.gukgukcraft.ggfish.config.model.WaterType;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.ProgressionModels.BestiaryEntry;
import id.gukgukcraft.ggfish.database.model.ProgressionModels.GlobalRecord;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import id.gukgukcraft.ggfish.ui.CustomGuiSupport.SuiteTab;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * GUI Bestiary &amp; Global Server Records (54-slot 1:1 dengan {@code bestiary.png}):
 * Sub-tab REG/EVT (0..3), Grid kiri 6×4 (24 spesies/halaman) lengkap dengan lokasi penangkapan,
 * serta Spotlight Rekor &amp; Trophy di kanan (25, 34).
 */
public final class BestiaryGui extends MenuHolder {

    private static final int[] GRID_SLOTS = {
        9, 10, 11, 12, 13, 14,
        18, 19, 20, 21, 22, 23,
        27, 28, 29, 30, 31, 32,
        36, 37, 38, 39, 40, 41
    };

    private final GGFish plugin;
    private final PlayerProfile profile;
    private final boolean customOverlay;
    private boolean eventTab;
    private int page;
    private String selectedFishId;

    public BestiaryGui(GGFish plugin, Player player, PlayerProfile profile) {
        super(6, CustomGuiSupport.resolveTitle(plugin, player, SuiteTab.BESTIARY));
        this.plugin = plugin;
        this.profile = profile;
        this.customOverlay = CustomGuiSupport.hasOverlay(plugin, player, SuiteTab.BESTIARY);
    }

    @Override
    protected void render(Player player) {
        ContentRegistry reg = plugin.getConfigManager().registry();
        ItemResolver r = plugin.getHookManager().items();

        // Row 0, Slots 4..8: Unified 5 Top Tabs
        CustomGuiSupport.renderTopTabs(this, plugin, player, profile, SuiteTab.BESTIARY);

        List<FishDefinition> list = reg.fish().values().stream()
            .filter(f -> f.eventOnly() == eventTab)
            .toList();

        // Row 0, Slots 0..1 (REG) & 2..3 (EVT) sub-tabs
        for (int s : new int[]{0, 1}) {
            setButton(s, GuiItemBuilder.of(UiIcons.paintedOr(r, customOverlay, Material.COD))
                .name((!eventTab ? "<green><bold>▶ REG (Reguler)</bold></green>" : "<gray>REG (Reguler)</gray>"))
                .line("<gray>Seluruh spesies natural Frontier Map.</gray>").build(),
                e -> { eventTab = false; page = 0; selectedFishId = null; player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f); open(player); });
        }
        for (int s : new int[]{2, 3}) {
            setButton(s, GuiItemBuilder.of(UiIcons.paintedOr(r, customOverlay, Material.NETHER_STAR))
                .name((eventTab ? "<light_purple><bold>▶ EVT (Event)</bold></light_purple>" : "<gray>EVT (Event)</gray>"))
                .line("<gray>Spesies terbatas World & Seasonal Event.</gray>").build(),
                e -> { eventTab = true; page = 0; selectedFishId = null; player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f); open(player); });
        }

        int totalPages = Math.max(1, (int) Math.ceil((double) list.size() / GRID_SLOTS.length));
        if (page >= totalPages) page = totalPages - 1;

        if (selectedFishId == null && !list.isEmpty()) {
            selectedFishId = list.stream()
                .filter(f -> profile.bestiaryEntry(f.id()).isPresent())
                .map(FishDefinition::id)
                .findFirst()
                .orElse(list.get(0).id());
        }

        // Left 6x4 Grid
        int start = page * GRID_SLOTS.length;
        int end = Math.min(list.size(), start + GRID_SLOTS.length);
        for (int i = start; i < end; i++) {
            FishDefinition def = list.get(i);
            Optional<BestiaryEntry> pbOpt = profile.bestiaryEntry(def.id());
            boolean isSelected = def.id().equals(selectedFishId);

            String lokasi = formatLocations(reg, def);
            String perairan = formatWaterTypes(def);
            String kedalaman = formatDepths(def);

            GuiItemBuilder card;
            if (pbOpt.isPresent()) {
                card = GuiItemBuilder.of(r.resolve(def.item()))
                    .name(def.displayName() + (isSelected ? " <green>◀ Dipilih</green>" : ""))
                    .line("<gray>Tertangkap  : <white>" + pbOpt.get().caughtCount() + "x</white></gray>")
                    .line("<gray>Personal Best: <green>" + String.format("%.2f kg", pbOpt.get().maxWeightKg()) + "</green></gray>")
                    .line("<gray>Tier Tertinggi: <gold>" + pbOpt.get().highestTier().name() + "</gold></gray>")
                    .blankLine()
                    .line("<gray>Lokasi    : </gray>" + lokasi)
                    .line("<gray>Perairan  : <aqua>" + perairan + "</aqua></gray>")
                    .line("<gray>Kedalaman : <white>" + kedalaman + "</white></gray>");
                String peak = formatPeakHours(def);
                if (peak != null) {
                    card.line("<gray>Jam Ramai : <yellow>" + peak + "</yellow></gray>");
                }
                if (def.conditions().hasGearRequirements()) {
                    card.line("<gray>Syarat Gear: <gold>" + formatGearRequirement(reg, def) + "</gold></gray>");
                }
                card.blankLine()
                    .line(isSelected
                        ? "<green>✔ Sedang ditampilkan di panel kanan →</green>"
                        : "<yellow>▶ Klik untuk tampilkan Rekor di panel kanan →</yellow>");
            } else {
                card = GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.FISH_UNKNOWN))
                    .name("<dark_gray><bold>???</bold></dark_gray>" + (isSelected ? " <gray>◀</gray>" : ""))
                    .line("<gray>Spesies belum ditemukan.</gray>")
                    .line("<gray>Petunjuk Lokasi: </gray>" + lokasi)
                    .line("<gray>Perairan       : <aqua>" + perairan + "</aqua></gray>")
                    .line("<dark_gray>Perkiraan Berat: " + String.format("%.1f–%.1f kg", def.minWeightKg(), def.maxWeightKg()) + "</dark_gray>")
                    .blankLine()
                    .line("<dark_gray>Tangkap spesies ini untuk membuka Rekor Server.</dark_gray>");
            }

            setButton(GRID_SLOTS[i - start], card.glint(isSelected).build(), e -> {
                if (isSelected) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 0.9f);
                    return;
                }
                selectedFishId = def.id();
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.3f);
                open(player);
            });
        }

        // Right Spotlight Panel: Slot 25 (Global Server Record & Habitat) & Slot 34 (Trophy Trade)
        FishDefinition spot = reg.fishById(selectedFishId).orElse(null);
        if (spot != null) {
            boolean spotDiscovered = profile.bestiaryEntry(spot.id()).isPresent();
            if (!spotDiscovered) {
                setItem(25, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.FISH_UNKNOWN))
                    .name("<dark_gray><bold>??? — Global Record Terkunci</bold></dark_gray>")
                    .line("<gray>Jenis ikan ini belum kamu temukan.</gray>")
                    .line("<gray>Petunjuk Lokasi: </gray>" + formatLocations(reg, spot))
                    .line("<gray>Perairan       : <aqua>" + formatWaterTypes(spot) + "</aqua></gray>")
                    .blankLine()
                    .line("<dark_gray>Tangkap spesies ini terlebih dahulu untuk</dark_gray>")
                    .line("<dark_gray>membuka identitas ikan & Rekor Server!</dark_gray>")
                    .build());

                setItem(34, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.LOCK))
                    .name("<dark_gray><bold>Trophy Terkunci</bold></dark_gray>")
                    .line("<gray>Temukan spesies ini terlebih dahulu</gray>")
                    .line("<gray>untuk melihat info Trophy Taxidermy.</gray>")
                    .build());
            } else {
                Optional<GlobalRecord> recOpt = plugin.getProgressionService().getGlobalRecord(spot.id());
                GuiItemBuilder recCard = GuiItemBuilder.of(r.resolve(spot.item()))
                    .name("<gold><bold>★ Global Record:</bold></gold> " + spot.displayName());
                if (recOpt.isPresent()) {
                    GlobalRecord rec = recOpt.get();
                    String recZone = reg.zone(rec.originZone()).map(ZoneDefinition::displayName)
                        .orElse("<white>" + (rec.originZone() == null || rec.originZone().isBlank() ? "Perairan Bebas" : rec.originZone()) + "</white>");
                    recCard.line("<gray>Pemegang: <white><bold>" + rec.holderName() + "</bold></white></gray>")
                        .line("<gray>Berat   : <yellow><bold>" + String.format("%.2f kg", rec.weightKg()) + "</bold></yellow></gray>")
                        .line("<gray>Panjang : <white>" + String.format("%.1f cm", rec.lengthCm()) + "</white></gray>")
                        .line("<gray>Kelas   : <gold>" + rec.weightTier().name() + "</gold></gray>")
                        .line("<gray>Lokasi Rekor: </gray>" + recZone);
                } else {
                    recCard.line("<dark_gray>Belum ada pemegang rekor di server ini.</dark_gray>");
                }
                recCard.blankLine()
                    .line("<gray>Habitat: </gray>" + formatLocations(reg, spot))
                    .line("<gray>Kedalaman: <white>" + formatDepths(spot) + "</white></gray>");
                setItem(25, recCard.glint(recOpt.isPresent()).build());

                if (spot.hasTrophyTrade()) {
                    setItem(34, GuiItemBuilder.of(r.resolve(spot.trophyTrade().reward()))
                        .name("<gold><bold>Trophy Taxidermy Eligible</bold></gold>")
                        .line("<gray>Minimal Kelas: <gold>" + spot.trophyTrade().minTier().name() + "</gold></gray>")
                        .line("<gray>Tukar ikan ini di <white>NPC Trophy</white> pelabuhan!</gray>")
                        .glint(true)
                        .build());
                } else {
                    setItem(34, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.TROPHY_PLAQUE))
                        .name("<gray>Tidak Memiliki Trophy Trade</gray>")
                        .build());
                }
            }
        }

        // Row 5 Pagination (45, 50), HUB MENU (46..49), & TROPHY INFO (51..53)
        if (page > 0) {
            setButton(45, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.ARROW_PREV))
                .name("<aqua>◀ Halaman Sebelumnya</aqua>").build(),
                e -> { page--; open(player); });
        }
        CustomGuiSupport.renderHubMenuButton(this, plugin, player, profile, customOverlay, 46, 47, 48, 49);
        if (page + 1 < totalPages) {
            setButton(50, GuiItemBuilder.of(UiIcons.resolve(r, UiIcons.ARROW_NEXT))
                .name("<aqua>Halaman Berikutnya ▶</aqua>").build(),
                e -> { page++; open(player); });
        }
        for (int s : new int[]{51, 52, 53}) {
            setItem(s, GuiItemBuilder.of(UiIcons.paintedOr(r, customOverlay, s == 52 ? UiIcons.TROPHY_PLAQUE : UiIcons.TRANSPARENT))
                .name("<gold><bold>Trophy Taxidermy Info</bold></gold>")
                .line("<gray>Tangkap ikan kelas <gold>TROPHY</gold> atau <light_purple>UNIQUE</light_purple></gray>")
                .line("<gray>lalu tukarkan di <white>NPC Trophy</white> pelabuhan</gray>")
                .line("<gray>untuk mendapatkan dekorasi plakat permanen!</gray>")
                .build());
        }

        if (!customOverlay) {
            fillBackground(Material.BLACK_STAINED_GLASS_PANE);
        }
    }

    // ------------------------------------------------------------------ Habitat / Location Formatters

    private static String formatLocations(ContentRegistry reg, FishDefinition def) {
        List<String> parts = new ArrayList<>();
        if (def.eventOnly()) {
            for (EventDefinition ev : reg.events().values()) {
                if (ev.unlockFishIds().contains(def.id())) {
                    parts.add(ev.displayName() + (ev.hasHuntVortex() ? " <gray>(Pusaran Laut)</gray>" : ""));
                }
            }
        }
        for (String zoneId : def.conditions().zones()) {
            String zName = reg.zone(zoneId).map(ZoneDefinition::displayName).orElse("<white>" + zoneId + "</white>");
            parts.add(zName);
        }
        if (parts.isEmpty()) {
            return def.eventOnly() ? "<light_purple>Event Khusus</light_purple>" : "<white>Semua Perairan</white>";
        }
        return String.join("<gray>, </gray>", parts);
    }

    private static String formatWaterTypes(FishDefinition def) {
        var wt = def.conditions().waterTypes();
        if (wt.isEmpty() || (wt.contains(WaterType.FRESHWATER) && wt.contains(WaterType.SALTWATER))) {
            return "Air Tawar & Laut";
        }
        return wt.contains(WaterType.SALTWATER) ? "Air Asin (Laut)" : "Air Tawar (Sungai/Danau)";
    }

    private static String formatDepths(FishDefinition def) {
        var layers = def.conditions().depthLayers();
        List<String> names = new ArrayList<>();
        if (layers.isEmpty()) {
            names.add("Semua Lapisan");
        } else {
            for (DepthLayer l : layers) {
                names.add(switch (l) {
                    case SHALLOW -> "Dangkal (1–2m)";
                    case MID -> "Menengah (3–6m)";
                    case DEEP -> "Dalam (7m+)";
                });
            }
        }
        String joined = String.join("/", names);
        return def.conditions().minDepth() > 1 ? joined + " (≥" + def.conditions().minDepth() + "m)" : joined;
    }

    private static String formatPeakHours(FishDefinition def) {
        List<TimeWindow> windows = def.conditions().peakHours();
        if (windows.isEmpty()) return null;
        List<String> out = new ArrayList<>();
        for (TimeWindow w : windows) {
            out.add(String.format("%02d:%02d–%02d:%02d",
                w.startMinute() / 60, w.startMinute() % 60,
                w.endMinute() / 60, w.endMinute() % 60));
        }
        return String.join(", ", out);
    }

    private static String formatGearRequirement(ContentRegistry reg, FishDefinition def) {
        List<String> reqs = new ArrayList<>();
        if (def.conditions().minRodLoadKg() > 0.0) {
            reqs.add("Rod ≥" + String.format("%.0fkg", def.conditions().minRodLoadKg()));
        }
        if (!def.conditions().requiredBaits().isEmpty()) {
            List<String> bNames = def.conditions().requiredBaits().stream()
                .map(id -> reg.bait(id).map(Bait::displayName).orElse(id))
                .toList();
            reqs.add("Bait: " + String.join("/", bNames));
        }
        if (!def.conditions().requiredHooks().isEmpty()) {
            List<String> hNames = def.conditions().requiredHooks().stream()
                .map(id -> reg.hookLure(id).map(HookLure::displayName).orElse(id))
                .toList();
            reqs.add("Hook/Lure: " + String.join("/", hNames));
        }
        return String.join(" | ", reqs);
    }
}
