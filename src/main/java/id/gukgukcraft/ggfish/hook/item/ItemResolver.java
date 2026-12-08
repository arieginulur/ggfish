package id.gukgukcraft.ggfish.hook.item;

import id.gukgukcraft.ggfish.config.model.ItemRef;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolver seragam untuk {@link ItemRef}. Jika provider tidak terpasang atau item ID
 * belum tersedia, selalu otomatis fallback ke material vanilla wajib.
 */
public final class ItemResolver {

    private final Map<String, ItemProvider> providers = new ConcurrentHashMap<>();

    public void register(ItemProvider provider) {
        providers.put(provider.prefix().toLowerCase(java.util.Locale.ROOT), provider);
    }

    public ItemStack resolve(ItemRef ref) {
        if (ref.hasProviderRef()) {
            ItemProvider provider = providers.get(ref.prefix());
            if (provider != null) {
                Optional<ItemStack> custom = provider.buildItem(ref.providerId());
                if (custom.isPresent()) {
                    return custom.get();
                }
            }
        }
        return new ItemStack(ref.fallback());
    }

    public boolean hasProvider(String prefix) {
        return providers.containsKey(prefix.toLowerCase(java.util.Locale.ROOT));
    }

    /** Mencoba membangun item custom secara langsung tanpa fallback vanilla (mis. deteksi model 3D opsional). */
    public Optional<ItemStack> resolveCustomOnly(String prefix, String providerId) {
        if (prefix == null || providerId == null) return Optional.empty();
        ItemProvider provider = providers.get(prefix.toLowerCase(java.util.Locale.ROOT));
        return provider != null ? provider.buildItem(providerId) : Optional.empty();
    }
}
