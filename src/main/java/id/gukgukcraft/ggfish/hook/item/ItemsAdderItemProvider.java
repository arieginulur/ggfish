package id.gukgukcraft.ggfish.hook.item;

import org.bukkit.inventory.ItemStack;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.Optional;

/**
 * Provider item utama untuk ItemsAdder ({@code itemsadder:<namespace:id>}).
 * Menggunakan cached reflection handle agar aman sebagai soft-depend di seluruh versi ItemsAdder 4.x.
 */
public final class ItemsAdderItemProvider implements ItemProvider {

    private final Method getInstanceMethod;
    private final Method getItemStackMethod;
    private final Logger logger;

    private ItemsAdderItemProvider(Method getInstanceMethod, Method getItemStackMethod, Logger logger) {
        this.getInstanceMethod = getInstanceMethod;
        this.getItemStackMethod = getItemStackMethod;
        this.logger = logger;
    }

    public static Optional<ItemsAdderItemProvider> create(Logger logger) {
        try {
            Class<?> customStackClass = Class.forName("dev.lone.itemsadder.api.CustomStack");
            Method getInstance = customStackClass.getMethod("getInstance", String.class);
            Method getItemStack = customStackClass.getMethod("getItemStack");
            return Optional.of(new ItemsAdderItemProvider(getInstance, getItemStack, logger));
        } catch (ClassNotFoundException ignored) {
            return Optional.empty();
        } catch (ReflectiveOperationException e) {
            logger.warn("ItemsAdder detected but failed to bind CustomStack API: {}", e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public String prefix() {
        return "itemsadder";
    }

    @Override
    public Optional<ItemStack> buildItem(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        try {
            Object customStack = getInstanceMethod.invoke(null, id);
            if (customStack == null) return Optional.empty();
            Object item = getItemStackMethod.invoke(customStack);
            if (item instanceof ItemStack stack) {
                return Optional.of(stack.clone());
            }
            return Optional.empty();
        } catch (ReflectiveOperationException e) {
            logger.debug("ItemsAdder lookup failed for '{}': {}", id, e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public boolean exists(String id) {
        if (id == null || id.isBlank()) return false;
        try {
            return getInstanceMethod.invoke(null, id) != null;
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }
}
