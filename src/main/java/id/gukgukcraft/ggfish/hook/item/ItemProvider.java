package id.gukgukcraft.ggfish.hook.item;

import org.bukkit.inventory.ItemStack;

import java.util.Optional;

/** Resolver item untuk plugin eksternal (ItemsAdder utama, Nexo, Oraxen, dll.). */
public interface ItemProvider {

    /** Prefix lowercase, mis. {@code itemsadder}, {@code nexo}, {@code oraxen}. */
    String prefix();

    Optional<ItemStack> buildItem(String id);

    boolean exists(String id);
}
