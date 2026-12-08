package id.gukgukcraft.ggfish.ui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** Builder ringkas ItemStack GUI berbasis Adventure MiniMessage (tanpa italic default). */
public final class GuiItemBuilder {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final ItemStack stack;
    private Component name;
    private final List<Component> lore = new ArrayList<>();
    private boolean glint;

    private GuiItemBuilder(ItemStack base) {
        this.stack = base.clone();
    }

    public static GuiItemBuilder of(Material material) {
        return new GuiItemBuilder(new ItemStack(material));
    }

    public static GuiItemBuilder of(ItemStack template) {
        return new GuiItemBuilder(template);
    }

    public GuiItemBuilder name(String miniMessage) {
        this.name = clean(MM.deserialize(miniMessage));
        return this;
    }

    public GuiItemBuilder line(String miniMessage) {
        this.lore.add(clean(MM.deserialize(miniMessage)));
        return this;
    }

    public GuiItemBuilder blankLine() {
        this.lore.add(Component.empty());
        return this;
    }

    public GuiItemBuilder glint(boolean glint) {
        this.glint = glint;
        return this;
    }

    /** Mengatur angka indikator stack pada pojok icon GUI (aman Java &amp; Bedrock: 1–64). */
    public GuiItemBuilder amount(int amount) {
        this.stack.setAmount(Math.max(1, Math.min(64, amount)));
        return this;
    }

    public ItemStack build() {
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            if (name != null) meta.displayName(name);
            if (!lore.isEmpty()) meta.lore(lore);
            if (glint) meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ENCHANTS);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static Component clean(Component c) {
        return c.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }
}
