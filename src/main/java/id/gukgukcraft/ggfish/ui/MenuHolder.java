package id.gukgukcraft.ggfish.ui;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Base InventoryHolder untuk semua GUI GGFish (ramah 1-tap Java &amp; Bedrock). */
public abstract class MenuHolder implements InventoryHolder {

    protected final Inventory inventory;
    private final Map<Integer, Consumer<InventoryClickEvent>> actions = new HashMap<>();

    protected MenuHolder(int rows, Component title) {
        this.inventory = Bukkit.createInventory(this, Math.max(1, Math.min(6, rows)) * 9, title);
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public void open(Player player) {
        actions.clear();
        inventory.clear();
        render(player);
        // Jika GUI yang sama sudah terbuka, cukup refresh isi slot di tempat (tanpa reset kursor / flicker!)
        if (player.getOpenInventory().getTopInventory().getHolder() != this) {
            player.openInventory(inventory);
        }
    }

    protected abstract void render(Player player);

    protected void setItem(int slot, ItemStack item) {
        inventory.setItem(slot, item);
        actions.remove(slot);
    }

    protected void setButton(int slot, ItemStack item, Consumer<InventoryClickEvent> onClick) {
        inventory.setItem(slot, item);
        if (onClick != null) {
            actions.put(slot, onClick);
        }
    }

    protected void fillBackground(Material paneMaterial) {
        ItemStack filler = GuiItemBuilder.of(paneMaterial).name(" ").build();
        for (int i = 0; i < inventory.getSize(); i++) {
            if (inventory.getItem(i) == null) {
                inventory.setItem(i, filler);
            }
        }
    }

    public void handleClick(InventoryClickEvent event) {
        Consumer<InventoryClickEvent> handler = actions.get(event.getRawSlot());
        if (handler != null) {
            handler.accept(event);
        }
    }
}
