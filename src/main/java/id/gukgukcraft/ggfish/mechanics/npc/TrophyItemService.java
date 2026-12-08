package id.gukgukcraft.ggfish.mechanics.npc;

import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.database.model.CaughtFish;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import id.gukgukcraft.ggfish.mechanics.rig.GGFishKeys;
import id.gukgukcraft.ggfish.mechanics.rig.RigItemService;
import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

/** Membangun item dekorasi permanen Trophy / Taxidermy (ItemsAdder furniture atau fallback vanilla). */
public final class TrophyItemService {

    private final GGFishKeys keys;
    private final NamespacedKey fishIdKey;
    private final NamespacedKey weightKey;
    private final NamespacedKey catcherNameKey;
    private final ConfigManager configManager;
    private final ItemResolver itemResolver;

    public TrophyItemService(Plugin plugin, GGFishKeys keys, ConfigManager configManager, ItemResolver itemResolver) {
        this.keys = keys;
        this.fishIdKey = GGFishKeys.key("fish_id");
        this.weightKey = GGFishKeys.key("weight");
        this.catcherNameKey = GGFishKeys.key("catcher_name");
        this.configManager = configManager;
        this.itemResolver = itemResolver;
    }

    public ItemStack buildTrophyItem(FishDefinition def, CaughtFish fish, String catcherName) {
        FishDefinition.TrophyTrade trade = def.trophyTrade();
        ItemStack stack = itemResolver.resolve(trade.reward());
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return stack;

        Messages msg = configManager.messages();
        String tierLabel = fish.weightTier().name();
        meta.displayName(RigItemService.noItalic(msg.parse(
            "<gold><bold>★ Trophy:</bold></gold> " + def.displayName() + " <yellow>(" + fish.formattedWeight() + ")</yellow>"
        )));

        List<Component> lore = new ArrayList<>();
        lore.add(RigItemService.noItalic(msg.parse("<dark_gray>GGFish Taxidermy Decor</dark_gray>")));
        lore.add(Component.empty());
        lore.add(RigItemService.noItalic(msg.parse("<gray>Spesies  : </gray>" + def.displayName())));
        lore.add(RigItemService.noItalic(msg.parse("<gray>Kelas    : <gold>" + tierLabel + "</gold></gray>")));
        lore.add(RigItemService.noItalic(msg.parse("<gray>Berat    : <white>" + fish.formattedWeight() + "</white></gray>")));
        lore.add(RigItemService.noItalic(msg.parse("<gray>Panjang  : <white>" + fish.formattedLength() + "</white></gray>")));
        lore.add(RigItemService.noItalic(msg.parse("<gray>Pemancing: <aqua>" + catcherName + "</aqua></gray>")));

        meta.lore(lore);
        meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(keys.itemType, PersistentDataType.STRING, GGFishKeys.TYPE_TROPHY_DECOR);
        pdc.set(fishIdKey, PersistentDataType.STRING, def.id());
        pdc.set(weightKey, PersistentDataType.DOUBLE, fish.weightKg());
        pdc.set(catcherNameKey, PersistentDataType.STRING, catcherName);

        stack.setItemMeta(meta);
        return stack;
    }
}
