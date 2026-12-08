package id.gukgukcraft.ggfish.mechanics.rig;

import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.config.ContentRegistry;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.config.model.Enums.RigBalance;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Rod;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.RigLoadout;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Membangun, membaca PDC, meng-equip, dan meng-unequip item fisik {@code EQUIPPED_ROD} (Soulbound).
 * Selalu memeriksa ketersediaan slot kosong sebelum memberikan item ke inventory pemain.
 */
public final class RigItemService {

    public enum EquipResult {
        EQUIPPED,
        UPDATED_IN_PLACE,
        NO_ROD_IN_RIG,
        INVENTORY_FULL
    }

    private final GGFishKeys keys;
    private final ConfigManager configManager;
    private final ItemResolver itemResolver;

    public RigItemService(GGFishKeys keys, ConfigManager configManager, ItemResolver itemResolver) {
        this.keys = keys;
        this.configManager = configManager;
        this.itemResolver = itemResolver;
    }

    public GGFishKeys keys() {
        return keys;
    }

    // ------------------------------------------------------------------ PDC inspection

    public String getItemType(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(keys.itemType, PersistentDataType.STRING);
    }

    public boolean isEquippedRod(ItemStack item) {
        return GGFishKeys.TYPE_EQUIPPED_ROD.equals(getItemType(item));
    }

    public boolean isHoldFish(ItemStack item) {
        return GGFishKeys.TYPE_HOLD_FISH.equals(getItemType(item));
    }

    public boolean isPhysicalFish(ItemStack item) {
        return GGFishKeys.TYPE_PHYSICAL_FISH.equals(getItemType(item));
    }

    public boolean isTrophyDecor(ItemStack item) {
        return GGFishKeys.TYPE_TROPHY_DECOR.equals(getItemType(item));
    }

    public boolean isSoulbound(ItemStack item) {
        String type = getItemType(item);
        return GGFishKeys.TYPE_EQUIPPED_ROD.equals(type) || GGFishKeys.TYPE_HOLD_FISH.equals(type);
    }

    public boolean isOwner(ItemStack item, Player player) {
        if (player == null) return false;
        return getOwnerUuid(item).map(owner -> owner.equals(player.getUniqueId())).orElse(true);
    }

    public Optional<UUID> getOwnerUuid(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return Optional.empty();
        String raw = item.getItemMeta().getPersistentDataContainer().get(keys.ownerUuid, PersistentDataType.STRING);
        if (raw == null) return Optional.empty();
        try {
            return Optional.of(UUID.fromString(raw));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public int getRigSlot(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return -1;
        Integer slot = item.getItemMeta().getPersistentDataContainer().get(keys.rigSlot, PersistentDataType.INTEGER);
        return slot == null ? -1 : slot;
    }

    // ------------------------------------------------------------------ build & equip

    public Optional<ItemStack> buildEquippedRod(PlayerProfile profile, int slot) {
        ContentRegistry registry = configManager.registry();
        RigLoadout rig = profile.rig(slot);
        double warnPct = configManager.settings().rig().lowDurabilityWarnPct();
        RigBalanceEvaluator.Assessment a = RigBalanceEvaluator.evaluate(profile, rig, registry, warnPct);

        Rod rod = a.rod();
        if (rod == null || a.ownedRod() == null) return Optional.empty();

        ItemStack stack = itemResolver.resolve(rod.item());
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return Optional.empty();

        Messages msg = configManager.messages();
        meta.displayName(noItalic(msg.parse(rod.displayName() + " <dark_gray>[Rig #" + slot + "]</dark_gray>")));

        List<Component> lore = new ArrayList<>();
        lore.add(noItalic(msg.parse("<dark_gray>Soulbound Equipped Rig</dark_gray>")));
        lore.add(Component.empty());
        lore.add(noItalic(msg.parse(
            "<gray>Rod   :</gray> " + rod.displayName() + durTag(a.ownedRod().durability(), rod.maxDurability())
        )));
        lore.add(noItalic(msg.parse(
            "<gray>Reel  :</gray> " + (a.reel() != null && a.ownedReel() != null
                ? a.reel().displayName() + durTag(a.ownedReel().durability(), a.reel().maxDurability())
                : "<dark_gray>Kosong</dark_gray>")
        )));
        lore.add(noItalic(msg.parse(
            "<gray>Line  :</gray> " + (a.line() != null
                ? a.line().displayName() + durTag(rig.lineDurability(), a.line().maxDurability())
                : "<dark_gray>Kosong</dark_gray>")
        )));
        lore.add(noItalic(msg.parse(
            "<gray>Hook  :</gray> " + (a.hookLure() != null
                ? a.hookLure().displayName() + (a.hookLure().hasDurability()
                    ? durTag(rig.hookOrLureDurability(), a.hookLure().maxDurability()) : "")
                : "<dark_gray>Kosong</dark_gray>")
        )));
        if (a.hookLure() != null && a.hookLure().isLure()) {
            lore.add(noItalic(msg.parse("<gray>Bait  :</gray> <dark_gray>Tidak perlu (Lure)</dark_gray>")));
        } else {
            lore.add(noItalic(msg.parse(
                "<gray>Bait  :</gray> " + (a.bait() != null && rig.baitAmount() > 0
                    ? a.bait().displayName() + " <gray>x" + rig.baitAmount() + "</gray>"
                    : "<red>Habis</red>")
            )));
        }

        lore.add(Component.empty());
        lore.add(noItalic(msg.parse("<gray>Balance:</gray> " + balanceLabel(a.balance()))));
        lore.add(noItalic(msg.parse("<gray>Status :</gray> " + (a.castReady()
            ? "<green>Siap Lempar</green>"
            : "<red>Belum Lengkap</red>"))));
        lore.add(Component.empty());
        lore.add(noItalic(msg.parse("<dark_aqua>Ketik /fish untuk merakit di Workbench.</dark_aqua>")));

        meta.lore(lore);
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(keys.itemType, PersistentDataType.STRING, GGFishKeys.TYPE_EQUIPPED_ROD);
        pdc.set(keys.ownerUuid, PersistentDataType.STRING, profile.uuid().toString());
        pdc.set(keys.rigSlot, PersistentDataType.INTEGER, slot);

        stack.setItemMeta(meta);
        return Optional.of(stack);
    }

    public EquipResult equipRod(Player player, PlayerProfile profile, int slot) {
        Optional<ItemStack> builtOpt = buildEquippedRod(profile, slot);
        if (builtOpt.isEmpty()) {
            return EquipResult.NO_ROD_IN_RIG;
        }
        ItemStack rodItem = builtOpt.get();
        profile.setActiveRigSlot(slot);

        PlayerInventory inv = player.getInventory();
        deduplicateEquippedRods(player);
        int existingSlot = findEquippedRodSlot(inv);
        if (existingSlot >= 0) {
            inv.setItem(existingSlot, rodItem);
            return EquipResult.UPDATED_IN_PLACE;
        }

        int empty = inv.firstEmpty();
        if (empty == -1) {
            return EquipResult.INVENTORY_FULL;
        }
        inv.setItem(empty, rodItem);
        return EquipResult.EQUIPPED;
    }

    public boolean unequipRod(Player player) {
        PlayerInventory inv = player.getInventory();
        boolean removed = false;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (isEquippedRod(item)) {
                inv.setItem(i, null);
                removed = true;
            }
        }
        return removed;
    }

    /** Jika pemain sedang memiliki Equipped Rod di inventory, perbarui tampilan &amp; PDC-nya. */
    public void refreshEquippedRod(Player player, PlayerProfile profile) {
        deduplicateEquippedRods(player);
        PlayerInventory inv = player.getInventory();
        int existing = findEquippedRodSlot(inv);
        if (existing < 0) return;

        Optional<ItemStack> updated = buildEquippedRod(profile, profile.activeRigSlot());
        if (updated.isPresent()) {
            inv.setItem(existing, updated.get());
        } else {
            inv.setItem(existing, null);
        }
    }

    /**
     * Memastikan pemain tidak pernah memiliki lebih dari 1 {@code EQUIPPED_ROD} (mencegah duplikasi dari
     * Creative middle-click atau konflik plugin Grave/KeepInventory) sekaligus menghapus Rod milik pemain lain.
     */
    public void deduplicateEquippedRods(Player player) {
        if (player == null) return;
        PlayerInventory inv = player.getInventory();
        boolean keptFirst = false;
        for (int i = 0; i < 36; i++) {
            ItemStack item = inv.getItem(i);
            if (!isEquippedRod(item)) continue;
            if (!isOwner(item, player) || keptFirst) {
                inv.setItem(i, null);
            } else {
                keptFirst = true;
            }
        }
        ItemStack off = inv.getItemInOffHand();
        if (isEquippedRod(off) && (!isOwner(off, player) || keptFirst)) {
            inv.setItemInOffHand(null);
        }
    }

    public int findEquippedRodSlot(PlayerInventory inv) {
        for (int i = 0; i < 36; i++) {
            if (isEquippedRod(inv.getItem(i))) return i;
        }
        if (isEquippedRod(inv.getItemInOffHand())) return 40;
        return -1;
    }

    public boolean hasEquippedRod(Player player) {
        return findEquippedRodSlot(player.getInventory()) >= 0;
    }

    public static String balanceLabel(RigBalance balance) {
        return switch (balance) {
            case BALANCED -> "<green>Balanced</green>";
            case MISMATCHED -> "<yellow>Mismatched</yellow>";
            case RISKY -> "<red>Risky</red>";
        };
    }

    private static String durTag(double cur, double max) {
        int pct = (int) Math.round(RigBalanceEvaluator.pct(cur, max));
        String color = pct <= 0 ? "<red>" : (pct < 20 ? "<gold>" : "<green>");
        return " <dark_gray>(" + color + pct + "%</" + stripTag(color) + ">)</dark_gray>";
    }

    private static String stripTag(String tag) {
        return tag.substring(1, tag.length() - 1);
    }

    public static Component noItalic(Component c) {
        return c.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }
}
