package id.gukgukcraft.ggfish.hook.placeholder;

import id.gukgukcraft.ggfish.GGFish;

import java.util.Optional;

/**
 * Bridge isolasi classloader agar {@code HookManager} tidak memuat kelas
 * {@link GGFishPlaceholderExpansion} (subclass PlaceholderAPI) ketika PlaceholderAPI tidak terpasang.
 */
public final class PlaceholderBridge {

    private PlaceholderBridge() {}

    public static Optional<Runnable> register(GGFish plugin) {
        GGFishPlaceholderExpansion expansion = new GGFishPlaceholderExpansion(plugin);
        if (expansion.register()) {
            return Optional.of(expansion::unregister);
        }
        return Optional.empty();
    }
}
