package id.gukgukcraft.ggfish.hook.region;

import org.bukkit.Location;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Adapter WorldGuard 7.x berbasis cached reflection handle agar aman sebagai soft-depend.
 */
public final class WorldGuardRegionProvider implements RegionProvider {

    private final Object regionContainer;
    private final Method createQueryMethod;
    private final Method adaptLocationMethod;
    private final Method getApplicableRegionsMethod;
    private final Method getRegionsMethod;
    private final Method getIdMethod;
    private final Logger logger;

    private WorldGuardRegionProvider(
        Object regionContainer,
        Method createQueryMethod,
        Method adaptLocationMethod,
        Method getApplicableRegionsMethod,
        Method getRegionsMethod,
        Method getIdMethod,
        Logger logger
    ) {
        this.regionContainer = regionContainer;
        this.createQueryMethod = createQueryMethod;
        this.adaptLocationMethod = adaptLocationMethod;
        this.getApplicableRegionsMethod = getApplicableRegionsMethod;
        this.getRegionsMethod = getRegionsMethod;
        this.getIdMethod = getIdMethod;
        this.logger = logger;
    }

    public static Optional<WorldGuardRegionProvider> create(Logger logger) {
        try {
            Class<?> wgClass = Class.forName("com.sk89q.worldguard.WorldGuard");
            Object wg = wgClass.getMethod("getInstance").invoke(null);
            Object platform = wgClass.getMethod("getPlatform").invoke(wg);
            Object container = platform.getClass().getMethod("getRegionContainer").invoke(platform);
            Method createQuery = container.getClass().getMethod("createQuery");

            Class<?> bukkitAdapter = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter");
            Method adaptLoc = bukkitAdapter.getMethod("adapt", Location.class);

            Class<?> weLocation = Class.forName("com.sk89q.worldedit.util.Location");
            Class<?> regionQuery = Class.forName("com.sk89q.worldguard.protection.regions.RegionQuery");
            Method getApplicable = regionQuery.getMethod("getApplicableRegions", weLocation);

            Class<?> applicableSet = Class.forName("com.sk89q.worldguard.protection.ApplicableRegionSet");
            Method getRegions = applicableSet.getMethod("getRegions");

            Class<?> protectedRegion = Class.forName("com.sk89q.worldguard.protection.regions.ProtectedRegion");
            Method getId = protectedRegion.getMethod("getId");

            return Optional.of(new WorldGuardRegionProvider(
                container, createQuery, adaptLoc, getApplicable, getRegions, getId, logger
            ));
        } catch (ClassNotFoundException ignored) {
            return Optional.empty();
        } catch (ReflectiveOperationException e) {
            logger.warn("WorldGuard detected but failed to bind API: {}", e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public String providerName() {
        return "WorldGuard";
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public Set<String> getRegionsAt(Location location) {
        if (location == null || location.getWorld() == null) return Set.of();
        try {
            Object query = createQueryMethod.invoke(regionContainer);
            Object adapted = adaptLocationMethod.invoke(null, location);
            Object applicable = getApplicableRegionsMethod.invoke(query, adapted);
            Object regionSet = getRegionsMethod.invoke(applicable);
            if (!(regionSet instanceof Iterable<?> iterable)) return Set.of();

            Set<String> ids = new HashSet<>();
            for (Object region : iterable) {
                Object id = getIdMethod.invoke(region);
                if (id != null) {
                    ids.add(id.toString().toLowerCase(Locale.ROOT));
                }
            }
            return Collections.unmodifiableSet(ids);
        } catch (ReflectiveOperationException e) {
            logger.debug("WorldGuard region lookup failed: {}", e.getMessage());
            return Set.of();
        }
    }
}
