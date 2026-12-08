package id.gukgukcraft.ggfish.mechanics.storage;

import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;
import id.gukgukcraft.ggfish.database.model.CaughtFish;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import id.gukgukcraft.ggfish.mechanics.rig.GGFishKeys;
import id.gukgukcraft.ggfish.mechanics.rig.RigItemService;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Virtual Hold / Flex Mode ({@code HOLD_FISH} — maksimal 1 ekor pada satu waktu).
 * Dilindungi penuh oleh {@code SoulboundGuardListener}: tidak bisa masuk container, ItemFrame,
 * ArmorStand, trade, consume; tekan {@code Q} atau lempar pancing = auto-return ke Fish Net.
 */
public final class HoldFishService {

    public enum HoldResult {
        HELD,
        REPLACED_PREVIOUS,
        INVENTORY_FULL,
        UNKNOWN_SPECIES
    }

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final GGFishKeys keys;
    private final RigItemService rigItems;
    private final ConfigManager configManager;
    private final ItemResolver itemResolver;

    public HoldFishService(
        GGFishKeys keys,
        RigItemService rigItems,
        ConfigManager configManager,
        ItemResolver itemResolver
    ) {
        this.keys = keys;
        this.rigItems = rigItems;
        this.configManager = configManager;
        this.itemResolver = itemResolver;
    }

    public HoldResult holdFish(Player player, PlayerProfile profile, CaughtFish fish) {
        Optional<FishDefinition> defOpt = configManager.registry().fishById(fish.fishId());
        if (defOpt.isEmpty()) return HoldResult.UNKNOWN_SPECIES;

        ItemStack showcase = buildShowcaseItem(defOpt.get(), fish, player.getName());
        PlayerInventory inv = player.getInventory();

        int existingSlot = findHoldFishSlot(inv);
        if (existingSlot >= 0) {
            inv.setItem(existingSlot, showcase);
            return HoldResult.REPLACED_PREVIOUS;
        }

        int empty = inv.firstEmpty();
        if (empty == -1) {
            return HoldResult.INVENTORY_FULL;
        }
        inv.setItem(empty, showcase);
        return HoldResult.HELD;
    }

    public boolean clearHoldFish(Player player) {
        if (player == null) return false;
        PlayerInventory inv = player.getInventory();
        boolean removed = false;
        for (int i = 0; i < inv.getSize(); i++) {
            if (rigItems.isHoldFish(inv.getItem(i))) {
                inv.setItem(i, null);
                removed = true;
            }
        }
        return removed;
    }

    /** Menghapus Hold Fish di inventory pemain jika {@code catch_id} cocok (atomic cleanup). */
    public void clearIfMatches(Player player, long catchId) {
        if (player == null || !player.isOnline()) return;
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (!rigItems.isHoldFish(item) || !item.hasItemMeta()) continue;
            Long heldId = item.getItemMeta().getPersistentDataContainer().get(keys.catchId, PersistentDataType.LONG);
            if (heldId != null && heldId == catchId) {
                inv.setItem(i, null);
            }
        }
    }

    public int findHoldFishSlot(PlayerInventory inv) {
        for (int i = 0; i < 36; i++) {
            if (rigItems.isHoldFish(inv.getItem(i))) return i;
        }
        if (rigItems.isHoldFish(inv.getItemInOffHand())) return 40;
        return -1;
    }

    private ItemStack buildShowcaseItem(FishDefinition def, CaughtFish fish, String catcherName) {
        // Prioritas 1: Model 3D raksasa (mis. itemsadder:ggfish:model_megalodon_3d) untuk Flex Mode di tangan!
        ItemStack stack = itemResolver.resolveCustomOnly("itemsadder", "ggfish:model_" + def.id() + "_3d")
            .orElseGet(() -> itemResolver.resolve(def.item()));
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return stack;
        stack.setAmount(1);
        meta.setMaxStackSize(1);

        Messages msg = configManager.messages();
        String tierTag = switch (fish.weightTier()) {
            case YOUNG -> "<gray>[YOUNG]</gray>";
            case COMMON -> "<white>[COMMON]</white>";
            case TROPHY -> "<gold><bold>[TROPHY]</bold></gold>";
            case UNIQUE -> "<light_purple><bold>[UNIQUE]</bold></light_purple>";
        };
        String zoneLabel = configManager.registry().zone(fish.originZone())
            .map(ZoneDefinition::displayName)
            .orElse("<gray>" + fish.originZone() + "</gray>");

        ZoneId tz = configManager.settings().harbourDemand().timezone();
        String dateText = DATE_FMT.format(fish.caughtAt().atZone(tz));

        meta.displayName(RigItemService.noItalic(msg.parse(def.displayName() + " " + tierTag)));

        List<Component> lore = new ArrayList<>();
        lore.add(RigItemService.noItalic(msg.parse("<dark_gray>Soulbound Hold Fish (Flex Mode)</dark_gray>")));
        lore.add(Component.empty());
        lore.add(RigItemService.noItalic(msg.parse("<gray>Berat   : <white>" + fish.formattedWeight() + "</white></gray>")));
        lore.add(RigItemService.noItalic(msg.parse("<gray>Panjang : <white>" + fish.formattedLength() + "</white></gray>")));
        lore.add(RigItemService.noItalic(msg.parse("<gray>Lokasi  : </gray>" + zoneLabel)));
        lore.add(RigItemService.noItalic(msg.parse("<gray>Tanggal : <white>" + dateText + "</white></gray>")));
        lore.add(RigItemService.noItalic(msg.parse("<gray>Pemancing: <aqua>" + catcherName + "</aqua></gray>")));
        lore.add(Component.empty());
        lore.add(RigItemService.noItalic(msg.parse("<dark_aqua>Tekan [Q] atau lempar pancing untuk kembali ke Fish Net.</dark_aqua>")));

        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(keys.itemType, PersistentDataType.STRING, GGFishKeys.TYPE_HOLD_FISH);
        pdc.set(keys.ownerUuid, PersistentDataType.STRING, fish.playerUuid().toString());
        pdc.set(keys.catchId, PersistentDataType.LONG, fish.catchId());

        stack.setItemMeta(meta);
        return stack;
    }
}
