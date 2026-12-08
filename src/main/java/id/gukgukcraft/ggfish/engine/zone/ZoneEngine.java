package id.gukgukcraft.ggfish.engine.zone;

import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.config.model.Enums.GateMode;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;
import id.gukgukcraft.ggfish.hook.region.RegionProvider;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Mesin deteksi zona Frontier Map: WorldGuard, Built-in Cuboid, Radius POI, Biome,
 * kedalaman air, Open Water Check, Sky Light, dan deteksi tunggangan air (Boat/ChestBoat/Nautilus).
 */
public final class ZoneEngine {

    private static final int MAX_DEPTH_SCAN = 80;
    private static final int MIN_SKY_LIGHT = 12;

    private final ConfigManager configManager;
    private final RegionProvider regionProvider;

    public ZoneEngine(ConfigManager configManager, RegionProvider regionProvider) {
        this.configManager = configManager;
        this.regionProvider = regionProvider;
    }

    public Optional<ZoneDefinition> resolveZone(Location location) {
        if (location == null || location.getWorld() == null) return Optional.empty();

        String worldName = location.getWorld().getName();
        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();
        String biomeKey = location.getBlock().getBiome().key().asString().toLowerCase(Locale.ROOT);
        Set<String> wgRegions = regionProvider.isAvailable() ? regionProvider.getRegionsAt(location) : Set.of();

        ZoneDefinition best = null;
        boolean bestWasSpatial = false;

        for (ZoneDefinition candidate : configManager.registry().zones().values()) {
            ZoneDefinition.Matcher m = candidate.matcher();
            if (!m.world().equalsIgnoreCase(worldName)) continue;

            boolean spatialMatch = matchesSpatial(m, x, y, z, wgRegions);
            boolean biomeMatch = !m.biomes().isEmpty() && m.biomes().contains(biomeKey);

            // Jika zona hanya punya aturan WorldGuard tetapi WorldGuard tidak terpasang di dev server,
            // izinkan pencocokan lewat biome agar zona tetap bisa dites tanpa WG.
            boolean onlyWgMissing = !regionProvider.isAvailable()
                && !m.worldGuardRegions().isEmpty()
                && m.cuboids().isEmpty()
                && m.radiusPoints().isEmpty();

            boolean matched = spatialMatch || ((!m.hasSpatialRules() || onlyWgMissing) && biomeMatch);
            if (!matched) continue;

            if (best == null
                || candidate.priority() > best.priority()
                || (candidate.priority() == best.priority() && spatialMatch && !bestWasSpatial)) {
                best = candidate;
                bestWasSpatial = spatialMatch;
            }
        }
        return Optional.ofNullable(best);
    }

    private static boolean matchesSpatial(ZoneDefinition.Matcher m, int x, int y, int z, Set<String> wgRegions) {
        if (!wgRegions.isEmpty() && !m.worldGuardRegions().isEmpty()) {
            for (String region : m.worldGuardRegions()) {
                if (wgRegions.contains(region)) return true;
            }
        }
        for (ZoneDefinition.Cuboid cuboid : m.cuboids()) {
            if (cuboid.contains(x, y, z)) return true;
        }
        for (ZoneDefinition.RadiusPoint rp : m.radiusPoints()) {
            if (rp.contains(x, z)) return true;
        }
        return false;
    }

    public ZoneResult evaluate(Player player, Location targetLocation, int playerLevel) {
        Location checkLoc = targetLocation != null ? targetLocation : player.getLocation();
        ZoneDefinition zone = resolveZone(checkLoc).orElse(null);

        int openWaterRadius = zone != null ? zone.openWaterRadius() : 1;
        WaterEnvironment water = inspectWater(player, checkLoc, openWaterRadius);

        if (zone == null) {
            return new ZoneResult(null, water, false, false, false, false, false, false);
        }

        boolean underLevel = playerLevel < zone.recommendedLevel();
        boolean levelBlocked = underLevel && zone.gateMode() == GateMode.HARD;
        boolean missingBoat = zone.requireBoat() && !water.onAquaticMount();
        boolean failsOpenWater = water.inWater() && !water.openWater();
        boolean failsSkyLight = zone.requireSkyLight() && water.inWater() && !water.hasSkyLight();
        boolean failsMinDepth = water.inWater() && water.depth() < zone.minDepth();

        return new ZoneResult(
            zone, water, levelBlocked, underLevel, missingBoat,
            failsOpenWater, failsSkyLight, failsMinDepth
        );
    }

    public WaterEnvironment inspectWater(Player player, Location location, int openWaterRadius) {
        boolean onMount = isOnAquaticMount(player);
        if (location == null || location.getWorld() == null) {
            return WaterEnvironment.dry(onMount);
        }

        Block origin = location.getBlock();
        // Jika lokasi berada tepat 1 blok di atas permukaan air (mis. bobber mengapung), turun 1 blok
        if (!isWaterBlock(origin) && isWaterBlock(origin.getRelative(0, -1, 0))) {
            origin = origin.getRelative(0, -1, 0);
        }
        if (!isWaterBlock(origin)) {
            return WaterEnvironment.dry(onMount);
        }

        // Cari permukaan air teratas pada kolom ini
        Block surface = origin;
        World world = surface.getWorld();
        int maxY = world.getMaxHeight() - 1;
        while (surface.getY() < maxY && isWaterBlock(surface.getRelative(0, 1, 0))) {
            surface = surface.getRelative(0, 1, 0);
        }

        // Hitung kedalaman air ke bawah (termasuk kelp/seagrass)
        int depth = 0;
        int minY = world.getMinHeight();
        Block cursor = surface;
        while (depth < MAX_DEPTH_SCAN && cursor.getY() >= minY && isWaterBlock(cursor)) {
            depth++;
            cursor = cursor.getRelative(0, -1, 0);
        }

        // Validasi Open Water (2r+1) x (2r+1) pada level permukaan
        boolean openWater = true;
        int sx = surface.getX();
        int sy = surface.getY();
        int sz = surface.getZ();
        for (int dx = -openWaterRadius; dx <= openWaterRadius && openWater; dx++) {
            for (int dz = -openWaterRadius; dz <= openWaterRadius; dz++) {
                int bx = sx + dx;
                int bz = sz + dz;
                if (!world.isChunkLoaded(bx >> 4, bz >> 4) || !isWaterBlock(world.getBlockAt(bx, sy, bz))) {
                    openWater = false;
                    break;
                }
            }
        }

        Block above = surface.getRelative(0, 1, 0);
        boolean skyLight = above.getLightFromSky() >= MIN_SKY_LIGHT || surface.getLightFromSky() >= MIN_SKY_LIGHT;

        return new WaterEnvironment(true, depth, openWater, skyLight, onMount);
    }

    /** Mencari titik air di arah pandangan pemain (untuk preview ActionBar real-time). */
    public Location findPreviewWater(Player player) {
        Block target = player.getTargetBlockExact(14, FluidCollisionMode.ALWAYS);
        if (target != null && isWaterBlock(target)) {
            return target.getLocation();
        }
        Block below = player.getLocation().getBlock().getRelative(0, -1, 0);
        if (isWaterBlock(below)) {
            return below.getLocation();
        }
        Block below2 = below.getRelative(0, -1, 0);
        if (isWaterBlock(below2)) {
            return below2.getLocation();
        }
        return player.getLocation();
    }

    /** Mendeteksi tunggangan air: Boat, ChestBoat, BambooRaft, dan Nautilus (Purpur 1.21.11+). */
    public static boolean isOnAquaticMount(Player player) {
        if (player == null) return false;
        Entity vehicle = player.getVehicle();
        if (vehicle == null) return false;
        if (vehicle instanceof Boat) return true;
        String typeName = vehicle.getType().name();
        return typeName.contains("BOAT") || typeName.contains("RAFT") || typeName.contains("NAUTILUS");
    }

    public static boolean isWaterBlock(Block block) {
        if (block == null) return false;
        Material type = block.getType();
        if (type == Material.WATER
            || type == Material.KELP
            || type == Material.KELP_PLANT
            || type == Material.SEAGRASS
            || type == Material.TALL_SEAGRASS
            || type == Material.BUBBLE_COLUMN) {
            return true;
        }
        return block.getBlockData() instanceof Waterlogged wl && wl.isWaterlogged();
    }
}
