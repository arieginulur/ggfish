package id.gukgukcraft.ggfish.config;

import id.gukgukcraft.ggfish.config.model.BadgeDefinition;
import id.gukgukcraft.ggfish.config.model.EventDefinition;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.config.model.HarbourDefinition;
import id.gukgukcraft.ggfish.config.model.MissionDefinition;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Bait;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.HookLure;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Line;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Reel;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Rod;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Snapshot immutable seluruh konten YAML. Saat {@code /ggfish reload}, snapshot baru dibuat
 * lalu di-swap secara atomik, sehingga pembaca tidak pernah melihat data setengah-jadi.
 */
public record ContentRegistry(
    Map<String, Rod> rods,
    Map<String, Reel> reels,
    Map<String, Line> lines,
    Map<String, HookLure> hooksLures,
    Map<String, Bait> baits,
    Map<String, FishDefinition> fish,
    Map<String, ZoneDefinition> zones,
    Map<String, HarbourDefinition> harbours,
    Map<String, MissionDefinition> missions,
    Map<String, BadgeDefinition> badges,
    Map<String, EventDefinition> events
) {

    public ContentRegistry {
        rods = freeze(rods);
        reels = freeze(reels);
        lines = freeze(lines);
        hooksLures = freeze(hooksLures);
        baits = freeze(baits);
        fish = freeze(fish);
        zones = freeze(zones);
        harbours = freeze(harbours);
        missions = freeze(missions);
        badges = freeze(badges);
        events = freeze(events);
    }

    public static ContentRegistry empty() {
        return new ContentRegistry(
            Map.of(), Map.of(), Map.of(), Map.of(), Map.of(),
            Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of()
        );
    }

    public Optional<Rod> rod(String id) { return Optional.ofNullable(id == null ? null : rods.get(id)); }
    public Optional<Reel> reel(String id) { return Optional.ofNullable(id == null ? null : reels.get(id)); }
    public Optional<Line> line(String id) { return Optional.ofNullable(id == null ? null : lines.get(id)); }
    public Optional<HookLure> hookLure(String id) { return Optional.ofNullable(id == null ? null : hooksLures.get(id)); }
    public Optional<Bait> bait(String id) { return Optional.ofNullable(id == null ? null : baits.get(id)); }
    public Optional<FishDefinition> fishById(String id) { return Optional.ofNullable(id == null ? null : fish.get(id)); }
    public Optional<ZoneDefinition> zone(String id) { return Optional.ofNullable(id == null ? null : zones.get(id)); }
    public Optional<HarbourDefinition> harbour(String id) { return Optional.ofNullable(id == null ? null : harbours.get(id)); }
    public Optional<MissionDefinition> mission(String id) { return Optional.ofNullable(id == null ? null : missions.get(id)); }
    public Optional<BadgeDefinition> badge(String id) { return Optional.ofNullable(id == null ? null : badges.get(id)); }
    public Optional<EventDefinition> event(String id) { return Optional.ofNullable(id == null ? null : events.get(id)); }

    public String summary() {
        return String.format("%d rods, %d reels, %d lines, %d hooks/lures, %d baits, %d fish, %d zones, %d missions, %d badges, %d events",
            rods.size(), reels.size(), lines.size(), hooksLures.size(), baits.size(), fish.size(), zones.size(), missions.size(), badges.size(), events.size());
    }

    private static <T> Map<String, T> freeze(Map<String, T> source) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(source));
    }
}
