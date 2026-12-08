package id.gukgukcraft.ggfish.hook.region;

import org.bukkit.Location;

import java.util.Set;

/** Abstraksi pembacaan region eksternal (WorldGuard) di suatu koordinat. */
public interface RegionProvider {

    String providerName();

    boolean isAvailable();

    /** Mengembalikan ID region dalam huruf kecil (lowercase). */
    Set<String> getRegionsAt(Location location);

    static RegionProvider none() {
        return new RegionProvider() {
            @Override
            public String providerName() { return "None"; }

            @Override
            public boolean isAvailable() { return false; }

            @Override
            public Set<String> getRegionsAt(Location location) { return Set.of(); }
        };
    }
}
