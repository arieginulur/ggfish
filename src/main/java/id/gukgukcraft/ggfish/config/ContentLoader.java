package id.gukgukcraft.ggfish.config;

import dev.dejvokep.boostedyaml.YamlDocument;
import dev.dejvokep.boostedyaml.block.implementation.Section;
import dev.dejvokep.boostedyaml.settings.general.GeneralSettings;
import id.gukgukcraft.ggfish.config.model.BadgeDefinition;
import id.gukgukcraft.ggfish.config.model.EventDefinition;
import id.gukgukcraft.ggfish.config.model.Enums.DepthLayer;
import id.gukgukcraft.ggfish.config.model.Enums.FishNature;
import id.gukgukcraft.ggfish.config.model.Enums.GateMode;
import id.gukgukcraft.ggfish.config.model.Enums.HookType;
import id.gukgukcraft.ggfish.config.model.Enums.Weather;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.config.model.FishDefinition.TimeWindow;
import id.gukgukcraft.ggfish.config.model.HarbourDefinition;
import id.gukgukcraft.ggfish.config.model.ItemRef;
import id.gukgukcraft.ggfish.config.model.MissionDefinition;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Bait;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.HookLure;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Line;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Reel;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Rod;
import id.gukgukcraft.ggfish.config.model.WaterType;
import id.gukgukcraft.ggfish.config.model.WeightTier;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition.Cuboid;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition.RadiusPoint;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Memuat zones.yml, auto-scan tackle/**&#47;*.yml dan fish/**&#47;*.yml menjadi {@link ContentRegistry}.
 * Entri yang invalid di-log dan dilewati (tidak menggagalkan seluruh load).
 */
public final class ContentLoader {

    private static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9_]{1,64}");
    static final GeneralSettings GENERAL_SETTINGS = GeneralSettings.builder()
        .setKeyFormat(GeneralSettings.KeyFormat.STRING)
        .setUseDefaults(false)
        .build();

    private final Logger logger;
    private final File dataFolder;
    private int errorCount;
    private int warningCount;

    public ContentLoader(Logger logger, File dataFolder) {
        this.logger = logger;
        this.dataFolder = dataFolder;
    }

    public int errorCount() { return errorCount; }
    public int warningCount() { return warningCount; }

    public ContentRegistry load() {
        errorCount = 0;
        warningCount = 0;

        Map<String, Rod> rods = new LinkedHashMap<>();
        Map<String, Reel> reels = new LinkedHashMap<>();
        Map<String, Line> lines = new LinkedHashMap<>();
        Map<String, HookLure> hooksLures = new LinkedHashMap<>();
        Map<String, Bait> baits = new LinkedHashMap<>();
        Map<String, FishDefinition> fish = new LinkedHashMap<>();
        Map<String, ZoneDefinition> zones = new LinkedHashMap<>();
        Map<String, HarbourDefinition> harbours = new LinkedHashMap<>();
        Map<String, MissionDefinition> missions = new LinkedHashMap<>();
        Map<String, BadgeDefinition> badges = new LinkedHashMap<>();
        Map<String, EventDefinition> events = new LinkedHashMap<>();

        File zonesFile = new File(dataFolder, "zones.yml");
        Section zonesRoot = open(zonesFile);
        if (zonesRoot != null) {
            readEntries(zonesRoot, "zones", zonesFile, this::parseZone, zones);
        }

        File npcsFile = new File(dataFolder, "npcs.yml");
        Section npcsRoot = open(npcsFile);
        if (npcsRoot != null) {
            readHarbours(npcsRoot, npcsFile, harbours);
        }

        File missionsFile = new File(dataFolder, "missions.yml");
        Section missionsRoot = open(missionsFile);
        if (missionsRoot != null) {
            readEntries(missionsRoot, "missions", missionsFile, this::parseMission, missions);
        }

        File badgesFile = new File(dataFolder, "badges.yml");
        Section badgesRoot = open(badgesFile);
        if (badgesRoot != null) {
            readEntries(badgesRoot, "badges", badgesFile, this::parseBadge, badges);
        }

        File eventsFile = new File(dataFolder, "events.yml");
        Section eventsRoot = open(eventsFile);
        if (eventsRoot != null) {
            readEntries(eventsRoot, "events", eventsFile, this::parseEvent, events);
        }

        for (File file : listYaml(new File(dataFolder, "tackle"))) {
            Section root = open(file);
            if (root == null) continue;
            readEntries(root, "rods", file, this::parseRod, rods);
            readEntries(root, "reels", file, this::parseReel, reels);
            readEntries(root, "lines", file, this::parseLine, lines);
            readEntries(root, "hooks", file, (id, s) -> parseHookLure(id, s, HookType.STANDARD_HOOK), hooksLures);
            readEntries(root, "lures", file, (id, s) -> parseHookLure(id, s, HookType.LURE), hooksLures);
            readEntries(root, "baits", file, this::parseBait, baits);
        }

        for (File file : listYaml(new File(dataFolder, "fish"))) {
            Section root = open(file);
            if (root == null) continue;
            readEntries(root, "fish", file, this::parseFish, fish);
        }

        validateFishZones(fish, zones);
        return new ContentRegistry(rods, reels, lines, hooksLures, baits, fish, zones, harbours, missions, badges, events);
    }

    private EventDefinition parseEvent(String id, Section s) throws ConfigException {
        EventDefinition.EventType type = YamlReader.enumValue(
            s, "type", EventDefinition.EventType.class, EventDefinition.EventType.ACTIVITY_BOOST
        );
        return new EventDefinition(
            id,
            YamlReader.string(s, "display-name", id),
            type,
            YamlReader.bool(s, "major", false),
            Math.max(1, YamlReader.integer(s, "duration-minutes", 15)),
            Math.max(0, YamlReader.integer(s, "interval-minutes", 0)),
            YamlReader.string(s, "start-date", ""),
            YamlReader.string(s, "end-date", ""),
            new LinkedHashSet<>(YamlReader.stringList(s, "target-zones")),
            positiveOr(s, "bite-speed-bonus", 1.0),
            positiveOr(s, "weight-bonus", 1.0),
            new LinkedHashSet<>(YamlReader.stringList(s, "unlock-fish")),
            nonNegative(s, "hunt-radius", 0.0),
            Math.max(0, YamlReader.integer(s, "max-catches", 0)),
            YamlReader.stringList(s, "spawn-points")
        );
    }

    private MissionDefinition parseMission(String id, Section s) throws ConfigException {
        Section obj = requireSection(s, "objective");
        Section rew = requireSection(s, "rewards");

        MissionDefinition.ObjectiveType type = YamlReader.enumValue(
            obj, "type", MissionDefinition.ObjectiveType.class, MissionDefinition.ObjectiveType.CATCH_FISH
        );
        String fishId = YamlReader.string(obj, "fish-id", "");
        String minTierRaw = YamlReader.string(obj, "min-tier", "");
        WeightTier minTier = (minTierRaw == null || minTierRaw.isBlank())
            ? WeightTier.YOUNG
            : YamlReader.parseEnum(minTierRaw, WeightTier.class, "objective.min-tier");
        String reqZone = YamlReader.string(obj, "required-zone", "");
        int amount = Math.max(1, YamlReader.integer(obj, "amount", 1));

        String unlockBadge = YamlReader.string(rew, "unlock-badge", "");
        return new MissionDefinition(
            id,
            YamlReader.string(s, "zone", ""),
            YamlReader.string(s, "display-name", id),
            YamlReader.stringList(s, "description"),
            new MissionDefinition.Objective(
                type,
                fishId.isBlank() ? null : fishId.toLowerCase(Locale.ROOT),
                minTier,
                reqZone.isBlank() ? null : reqZone.toLowerCase(Locale.ROOT),
                amount
            ),
            new MissionDefinition.Rewards(
                Math.max(0L, (long) YamlReader.decimal(rew, "fishing-xp", 0.0)),
                nonNegative(rew, "money", 0.0),
                unlockBadge.isBlank() ? null : unlockBadge.toLowerCase(Locale.ROOT)
            )
        );
    }

    private BadgeDefinition parseBadge(String id, Section s) throws ConfigException {
        return new BadgeDefinition(
            id,
            YamlReader.string(s, "display-text", id),
            YamlReader.string(s, "description", ""),
            YamlReader.itemRef(s, "item-ref", "fallback")
        );
    }

    private void readHarbours(Section root, File file, Map<String, HarbourDefinition> target) {
        Section container = root.getSection("harbours");
        if (container == null) return;
        for (String id : container.getRoutesAsStrings(false)) {
            String where = relative(file) + " -> harbours." + id;
            Section entry = container.getSection(id);
            if (entry == null) {
                error(where, "entry must be a section");
                continue;
            }
            try {
                Set<String> poolZones = new LinkedHashSet<>();
                for (String z : YamlReader.stringList(entry, "demand-pool-zones")) {
                    poolZones.add(z.toLowerCase(Locale.ROOT));
                }
                int count = Math.max(1, YamlReader.integer(entry, "demand-species-count", 2));
                target.put(id.toUpperCase(Locale.ROOT), new HarbourDefinition(
                    id.toUpperCase(Locale.ROOT),
                    YamlReader.string(entry, "display-name", id),
                    count,
                    Collections.unmodifiableSet(poolZones)
                ));
            } catch (ConfigException | RuntimeException e) {
                error(where, e.getMessage());
            }
        }
    }

    // ------------------------------------------------------------------ generic

    @FunctionalInterface
    private interface EntryParser<T> {
        T parse(String id, Section section) throws ConfigException;
    }

    private <T> void readEntries(Section root, String route, File file, EntryParser<T> parser, Map<String, T> target) {
        Section container = root.getSection(route);
        if (container == null) return;

        for (String id : container.getRoutesAsStrings(false)) {
            String where = relative(file) + " -> " + route + "." + id;
            if (!ID_PATTERN.matcher(id).matches()) {
                error(where, "invalid id (use lowercase a-z, 0-9, _ ; max 64 chars)");
                continue;
            }
            if (target.containsKey(id)) {
                error(where, "duplicate id '" + id + "' (already defined earlier), skipped");
                continue;
            }
            Section entry = container.getSection(id);
            if (entry == null) {
                error(where, "entry must be a section");
                continue;
            }
            try {
                target.put(id, parser.parse(id, entry));
            } catch (ConfigException | RuntimeException e) {
                error(where, e.getMessage());
            }
        }
    }

    private Section open(File file) {
        if (!file.isFile()) return null;
        try {
            return YamlDocument.create(file, GENERAL_SETTINGS);
        } catch (IOException | RuntimeException e) {
            error(relative(file), "failed to parse YAML: " + e.getMessage());
            return null;
        }
    }

    private List<File> listYaml(File dir) {
        if (!dir.isDirectory()) return List.of();
        try (Stream<Path> stream = Files.walk(dir.toPath())) {
            return stream
                .filter(Files::isRegularFile)
                .filter(p -> {
                    String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                    return name.endsWith(".yml") || name.endsWith(".yaml");
                })
                .sorted()
                .map(Path::toFile)
                .toList();
        } catch (IOException e) {
            error(relative(dir), "failed to scan folder: " + e.getMessage());
            return List.of();
        }
    }

    private String relative(File file) {
        return dataFolder.toPath().relativize(file.toPath()).toString().replace('\\', '/');
    }

    private void error(String where, String message) {
        errorCount++;
        logger.error("[Config] {}: {}", where, message);
    }

    private void warn(String where, String message) {
        warningCount++;
        logger.warn("[Config] {}: {}", where, message);
    }

    // ------------------------------------------------------------------ tackle

    private Rod parseRod(String id, Section s) throws ConfigException {
        Section stats = requireSection(s, "stats");
        double maxWeight = positive(stats, "max-weight-kg");
        double lineMin = YamlReader.decimal(stats, "recommended-line-min-kg", maxWeight * 0.3);
        double lineMax = YamlReader.decimal(stats, "recommended-line-max-kg", maxWeight);
        if (lineMin > lineMax) {
            throw new ConfigException("recommended-line-min-kg must be <= recommended-line-max-kg");
        }
        return new Rod(
            id,
            YamlReader.string(s, "display-name", id),
            YamlReader.itemRef(s, "item-ref", "fallback"),
            Math.max(1, YamlReader.integer(s, "required-level", 1)),
            nonNegative(s, "price", 0.0),
            YamlReader.enumValue(s, "zone-affinity", WaterType.class, WaterType.ANY),
            maxWeight,
            lineMin,
            lineMax,
            YamlReader.decimal(stats, "control", 1.0),
            YamlReader.decimal(stats, "base-luck", 0.0),
            positiveOr(s, "max-durability", 100.0),
            nonNegative(s, "repair-cost-per-point", 1.0)
        );
    }

    private Reel parseReel(String id, Section s) throws ConfigException {
        Section stats = requireSection(s, "stats");
        return new Reel(
            id,
            YamlReader.string(s, "display-name", id),
            YamlReader.itemRef(s, "item-ref", "fallback"),
            Math.max(1, YamlReader.integer(s, "required-level", 1)),
            nonNegative(s, "price", 0.0),
            positiveOr(stats, "reel-speed", 1.0),
            positiveOr(stats, "resilience", 1.0),
            positive(stats, "max-drag-kg"),
            positiveOr(s, "max-durability", 100.0),
            nonNegative(s, "repair-cost-per-point", 1.0)
        );
    }

    private Line parseLine(String id, Section s) throws ConfigException {
        Section stats = requireSection(s, "stats");
        return new Line(
            id,
            YamlReader.string(s, "display-name", id),
            YamlReader.itemRef(s, "item-ref", "fallback"),
            Math.max(1, YamlReader.integer(s, "required-level", 1)),
            nonNegative(s, "price", 0.0),
            positiveOr(s, "max-durability", 100.0),
            nonNegative(s, "wear-per-catch", 1.5),
            positive(stats, "max-load-kg"),
            positiveOr(stats, "tension-tolerance", 1.0)
        );
    }

    private HookLure parseHookLure(String id, Section s, HookType sectionDefault) throws ConfigException {
        HookType type = YamlReader.enumValue(s, "type", HookType.class, sectionDefault);
        Section stats = requireSection(s, "stats");
        double minFish = nonNegative(stats, "min-fish-weight-kg", 0.0);
        double maxFish = positive(stats, "max-fish-weight-kg");
        if (minFish >= maxFish) {
            throw new ConfigException("min-fish-weight-kg must be < max-fish-weight-kg");
        }
        boolean lure = type == HookType.LURE;
        return new HookLure(
            id,
            type,
            YamlReader.string(s, "display-name", id),
            YamlReader.itemRef(s, "item-ref", "fallback"),
            YamlReader.string(s, "bobber-display-ref", null),
            Math.max(1, YamlReader.integer(s, "required-level", 1)),
            nonNegative(s, "price", 0.0),
            lure ? positiveOr(s, "max-durability", 100.0) : 0.0,
            lure ? nonNegative(s, "wear-per-catch", 2.0) : 0.0,
            minFish,
            maxFish,
            positiveOr(stats, "lure-speed", 1.0),
            YamlReader.decimal(stats, "luck", 0.0),
            YamlReader.upperSet(s, "target-tags")
        );
    }

    private Bait parseBait(String id, Section s) throws ConfigException {
        return new Bait(
            id,
            YamlReader.string(s, "display-name", id),
            YamlReader.itemRef(s, "item-ref", "fallback"),
            Math.max(1, YamlReader.integer(s, "required-level", 1)),
            nonNegative(s, "price", 0.0),
            positiveOr(s, "lure-speed-bonus", 1.0),
            YamlReader.upperSet(s, "attracted-tags")
        );
    }

    // ------------------------------------------------------------------ fish

    private FishDefinition parseFish(String id, Section s) throws ConfigException {
        double minWeight = positive(s, "min-weight-kg");
        double maxWeight = positive(s, "max-weight-kg");
        if (minWeight >= maxWeight) {
            throw new ConfigException("min-weight-kg must be < max-weight-kg");
        }
        int lootWeight = YamlReader.integer(s, "base-weight", 10);
        if (lootWeight <= 0) {
            throw new ConfigException("base-weight (loot probability) must be > 0");
        }

        Section mg = s.getSection("minigame");
        FishDefinition.MinigameProfile minigame = new FishDefinition.MinigameProfile(
            mg == null ? 1.0 : positiveOr(mg, "difficulty", 1.0),
            mg == null ? 1.0 : positiveOr(mg, "base-tension-pull", 1.0)
        );

        Section c = s.getSection("conditions");
        FishDefinition.Conditions conditions;
        if (c == null) {
            conditions = new FishDefinition.Conditions(
                Set.of(), Set.of(), Set.of(), 0, List.of(), Set.of(), Set.of(), Set.of(), 0.0
            );
        } else {
            List<TimeWindow> peaks = new ArrayList<>();
            for (String raw : YamlReader.stringList(c, "peak-hours")) {
                peaks.add(TimeWindow.parse(raw));
            }
            Set<String> zoneIds = new LinkedHashSet<>();
            for (String z : YamlReader.stringList(c, "zones")) zoneIds.add(z.toLowerCase(Locale.ROOT));
            Set<String> reqHooks = new LinkedHashSet<>();
            for (String h : YamlReader.stringList(c, "required-hooks")) reqHooks.add(h.toLowerCase(Locale.ROOT));
            Set<String> reqBaits = new LinkedHashSet<>();
            for (String b : YamlReader.stringList(c, "required-baits")) reqBaits.add(b.toLowerCase(Locale.ROOT));
            conditions = new FishDefinition.Conditions(
                Collections.unmodifiableSet(zoneIds),
                YamlReader.enumSet(c, "water-types", WaterType.class),
                YamlReader.enumSet(c, "depth-layers", DepthLayer.class),
                Math.max(0, YamlReader.integer(c, "min-depth", 0)),
                Collections.unmodifiableList(peaks),
                YamlReader.enumSet(c, "preferred-weathers", Weather.class),
                Collections.unmodifiableSet(reqHooks),
                Collections.unmodifiableSet(reqBaits),
                nonNegative(c, "min-rod-load-kg", 0.0)
            );
        }

        FishDefinition.TrophyTrade trophy = null;
        Section t = s.getSection("trophy-trade");
        if (t != null) {
            WeightTier minTier = YamlReader.enumValue(t, "min-tier", WeightTier.class, WeightTier.TROPHY);
            if (!minTier.isTrophyEligible()) {
                throw new ConfigException("trophy-trade.min-tier must be TROPHY or UNIQUE");
            }
            ItemRef reward = YamlReader.itemRef(t, "reward-item-ref", "reward-fallback");
            trophy = new FishDefinition.TrophyTrade(minTier, reward, nonNegative(t, "trade-fee", 0.0));
        }

        return new FishDefinition(
            id,
            YamlReader.string(s, "display-name", id),
            YamlReader.itemRef(s, "item-ref", "fallback"),
            YamlReader.bool(s, "event-only", false),
            YamlReader.upperSet(s, "tags"),
            lootWeight,
            minWeight,
            maxWeight,
            positiveOr(s, "length-cm-per-kg", 4.0),
            nonNegative(s, "base-price-per-kg", 0.0),
            nonNegative(s, "base-xp", 10.0),
            YamlReader.enumValue(s, "nature", FishNature.class, FishNature.STEADY),
            minigame,
            conditions,
            trophy
        );
    }

    private void validateFishZones(Map<String, FishDefinition> fish, Map<String, ZoneDefinition> zones) {
        for (FishDefinition def : fish.values()) {
            for (String zoneId : def.conditions().zones()) {
                if (!zones.containsKey(zoneId)) {
                    warn("fish." + def.id(), "references unknown zone '" + zoneId + "' (fish will never spawn there)");
                }
            }
            if (!def.eventOnly() && def.conditions().zones().isEmpty() && def.conditions().waterTypes().isEmpty()) {
                warn("fish." + def.id(), "has no zones/water-types condition (can spawn anywhere)");
            }
        }
    }

    // ------------------------------------------------------------------ zones

    private ZoneDefinition parseZone(String id, Section s) throws ConfigException {
        Section m = requireSection(s, "matcher");

        List<Cuboid> cuboids = new ArrayList<>();
        for (String raw : YamlReader.stringList(m, "cuboids")) cuboids.add(Cuboid.parse(raw));
        List<RadiusPoint> points = new ArrayList<>();
        for (String raw : YamlReader.stringList(m, "radius-points")) points.add(RadiusPoint.parse(raw));
        Set<String> regions = new LinkedHashSet<>();
        for (String r : YamlReader.stringList(m, "worldguard-regions")) regions.add(r.toLowerCase(Locale.ROOT));
        Set<String> biomes = new LinkedHashSet<>();
        for (String b : YamlReader.stringList(m, "biomes")) biomes.add(YamlReader.normalizeKey(b));

        ZoneDefinition.Matcher matcher = new ZoneDefinition.Matcher(
            YamlReader.requireString(m, "world"),
            Collections.unmodifiableSet(regions),
            Collections.unmodifiableList(cuboids),
            Collections.unmodifiableList(points),
            Collections.unmodifiableSet(biomes)
        );

        int minDepth = Math.max(0, YamlReader.integer(s, "min-depth", 1));
        int maxDepth = YamlReader.integer(s, "max-depth", 64);
        if (minDepth > maxDepth) {
            throw new ConfigException("min-depth must be <= max-depth");
        }
        int openWater = YamlReader.integer(s, "open-water-radius", 1);
        if (openWater < 0 || openWater > 4) {
            throw new ConfigException("open-water-radius must be between 0 and 4");
        }

        Section f = s.getSection("forecast");
        ZoneDefinition.Forecast forecast = new ZoneDefinition.Forecast(
            f == null ? 1.0 : positiveOr(f, "peak-weight-bonus", 1.0),
            f == null ? 1.0 : positiveOr(f, "peak-bite-speed-bonus", 1.0)
        );

        WaterType water = YamlReader.enumValue(s, "water-type", WaterType.class, WaterType.FRESHWATER);
        if (water == WaterType.ANY) {
            throw new ConfigException("water-type of a zone must be FRESHWATER or SALTWATER");
        }

        return new ZoneDefinition(
            id,
            YamlReader.string(s, "display-name", id),
            water,
            YamlReader.enumValue(s, "gate-mode", GateMode.class, GateMode.SOFT),
            Math.max(1, YamlReader.integer(s, "recommended-level", 1)),
            YamlReader.bool(s, "require-boat", false),
            openWater,
            YamlReader.bool(s, "require-sky-light", true),
            minDepth,
            maxDepth,
            YamlReader.integer(s, "priority", 0),
            matcher,
            forecast
        );
    }

    // ------------------------------------------------------------------ validators

    private static Section requireSection(Section s, String route) throws ConfigException {
        Section section = s.getSection(route);
        if (section == null) {
            throw new ConfigException("missing required section '" + route + "'");
        }
        return section;
    }

    private static double positive(Section s, String route) throws ConfigException {
        double v = YamlReader.requireDecimal(s, route);
        if (v <= 0) throw new ConfigException("'" + route + "' must be > 0");
        return v;
    }

    private static double positiveOr(Section s, String route, double def) throws ConfigException {
        double v = YamlReader.decimal(s, route, def);
        if (v <= 0) throw new ConfigException("'" + route + "' must be > 0");
        return v;
    }

    private static double nonNegative(Section s, String route, double def) throws ConfigException {
        double v = YamlReader.decimal(s, route, def);
        if (v < 0) throw new ConfigException("'" + route + "' must be >= 0");
        return v;
    }
}
