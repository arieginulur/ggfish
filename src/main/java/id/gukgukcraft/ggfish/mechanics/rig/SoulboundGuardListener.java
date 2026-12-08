package id.gukgukcraft.ggfish.mechanics.rig;

import id.gukgukcraft.ggfish.api.event.GGFishCastEvent;
import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.database.PlayerDataCache;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Allay;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Axolotl;
import org.bukkit.entity.Cat;
import org.bukkit.entity.Dolphin;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fox;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Ocelot;
import org.bukkit.entity.Player;
import org.bukkit.entity.PolarBear;
import org.bukkit.entity.Wolf;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockCookEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.FurnaceSmeltEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Proteksi anti-exploit &amp; soulbound total ("Fort Knox") untuk {@code EQUIPPED_ROD} dan {@code HOLD_FISH}:
 * <ul>
 *     <li>Blokir drop (Q pada Rod dibatalkan; Q pada Hold Fish = auto-return ke Fish Net)</li>
 *     <li>Blokir masuk seluruh storage/container (Chest, Barrel, Shulker Box, Ender Chest, Hopper, Bundle, Decorated Pot, Shelf 1.21.11+)</li>
 *     <li>Blokir Enchanting Table, Anvil, Grindstone, Crafting Table, Smithing Table, &amp; Trade</li>
 *     <li>Blokir ItemFrame, GlowItemFrame, ArmorStand, Allay, Campfire, Composter, &amp; Consume</li>
 *     <li>Safety scan saat menutup container + blokir vanilla item damage + lindungi Rod saat mati/respawn</li>
 * </ul>
 */
public final class SoulboundGuardListener implements Listener {

    private final Plugin plugin;
    private final RigItemService rigItems;
    private final PlayerDataCache playerCache;
    private final ConfigManager configManager;
    private final Map<UUID, Integer> pendingRodRestore = new ConcurrentHashMap<>();

    public SoulboundGuardListener(
        Plugin plugin,
        RigItemService rigItems,
        PlayerDataCache playerCache,
        ConfigManager configManager
    ) {
        this.plugin = plugin;
        this.rigItems = rigItems;
        this.playerCache = playerCache;
        this.configManager = configManager;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        ItemStack stack = event.getItemDrop().getItemStack();
        Player player = event.getPlayer();

        if (rigItems.isEquippedRod(stack)) {
            event.setCancelled(true);
            configManager.messages().send(player, "rig.cannot-drop-rod");
            return;
        }

        if (rigItems.isHoldFish(stack)) {
            // Hapus entity drop secara langsung tanpa cancel agar Paper tidak mengembalikan item ke tangan pemain!
            event.getItemDrop().remove();
            removeHoldFish(player);
            plugin.getServer().getScheduler().runTask(plugin, () -> removeHoldFish(player));
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 1.25f);
            configManager.messages().send(player, "fishnet.hold-returned");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        ItemStack hotbar = null;
        if (event.getClick() == ClickType.NUMBER_KEY && event.getHotbarButton() >= 0) {
            hotbar = player.getInventory().getItem(event.getHotbarButton());
        } else if (event.getClick() == ClickType.SWAP_OFFHAND) {
            hotbar = player.getInventory().getItemInOffHand();
        }

        // Tangani tekan [Q] / Ctrl+[Q] di dalam Inventory atau buang kursor keluar Inventory!
        if (event.getClick() == ClickType.DROP || event.getClick() == ClickType.CONTROL_DROP) {
            if (rigItems.isEquippedRod(current)) {
                event.setCancelled(true);
                configManager.messages().send(player, "rig.cannot-drop-rod");
                return;
            }
            if (rigItems.isHoldFish(current)) {
                event.setCancelled(true);
                event.setCurrentItem(null);
                removeHoldFish(player);
                player.updateInventory();
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 1.25f);
                configManager.messages().send(player, "fishnet.hold-returned");
                return;
            }
        }
        if (event.getSlotType() == InventoryType.SlotType.OUTSIDE) {
            if (rigItems.isEquippedRod(cursor)) {
                event.setCancelled(true);
                configManager.messages().send(player, "rig.cannot-drop-rod");
                return;
            }
            if (rigItems.isHoldFish(cursor)) {
                event.setCancelled(true);
                event.setCursor(null);
                removeHoldFish(player);
                player.updateInventory();
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 1.25f);
                configManager.messages().send(player, "fishnet.hold-returned");
                return;
            }
        }

        boolean involvesSoulbound = rigItems.isSoulbound(current)
            || rigItems.isSoulbound(cursor)
            || rigItems.isSoulbound(hotbar);

        // Blokir memasak/memodifikasi/menukar Ikan Fisik di Furnace, Smoker, Blast Furnace, Anvil, Enchanting, Grindstone, Crafter 1.21+, Villager Merchant, & Slimefun4 Multiblocks/Machines
        if (!involvesSoulbound && preventPhysicalVanillaUse()) {
            boolean involvesPhysical = rigItems.isPhysicalFish(current)
                || rigItems.isPhysicalFish(cursor)
                || rigItems.isPhysicalFish(hotbar);
            Inventory topInv = event.getView().getTopInventory();
            if (involvesPhysical && isBlockedPhysicalInventory(topInv)) {
                Inventory clicked = event.getClickedInventory();
                if ((clicked != null && clicked.equals(topInv))
                    || event.isShiftClick()
                    || event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY
                    || event.getClick() == ClickType.NUMBER_KEY
                    || event.getClick() == ClickType.SWAP_OFFHAND) {
                    event.setCancelled(true);
                }
            }
            return;
        }
        if (!involvesSoulbound) return;

        // Cegah kepemilikan alat pancing / ikan milik orang lain
        if (isForeignSoulbound(current, player) || isForeignSoulbound(cursor, player) || isForeignSoulbound(hotbar, player)) {
            event.setCancelled(true);
            purgeForeignSoulbound(player);
            return;
        }

        // Blokir interaksi dengan Bundle
        if (isBundle(current) || isBundle(cursor) || isBundle(hotbar)) {
            event.setCancelled(true);
            return;
        }

        Inventory top = event.getView().getTopInventory();
        InventoryType topType = top.getType();
        boolean isOwnInventoryOnly = topType == InventoryType.CRAFTING || topType == InventoryType.CREATIVE;

        if (!isOwnInventoryOnly) {
            // Chest, Barrel, Shulker Box, Ender Chest, Anvil, Enchanting, Grindstone, Merchant, Hopper, Smithing, dll.
            Inventory clicked = event.getClickedInventory();
            if (clicked != null && clicked.equals(top)) {
                event.setCancelled(true);
                return;
            }
            if (event.isShiftClick()
                || event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY
                || event.getAction() == InventoryAction.COLLECT_TO_CURSOR
                || event.getClick() == ClickType.NUMBER_KEY
                || event.getClick() == ClickType.SWAP_OFFHAND) {
                event.setCancelled(true);
                return;
            }
            return;
        }

        // Di inventory sendiri: blokir slot crafting 2x2 & result
        if (event.getSlotType() == InventoryType.SlotType.CRAFTING
            || event.getSlotType() == InventoryType.SlotType.RESULT) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        boolean soulbound = rigItems.isSoulbound(event.getOldCursor()) || rigItems.isSoulbound(event.getCursor());
        boolean physical = !soulbound && preventPhysicalVanillaUse()
            && (rigItems.isPhysicalFish(event.getOldCursor()) || rigItems.isPhysicalFish(event.getCursor()));
        if (!soulbound && !physical) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (physical && !isBlockedPhysicalInventory(top)) {
            return;
        }
        int topSize = top.getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    /** Safety net: pastikan tidak ada item soulbound tertinggal di Chest/Barrel/Shulker/EnderChest saat ditutup. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        Inventory top = event.getView().getTopInventory();
        InventoryType type = top.getType();
        if (type == InventoryType.CRAFTING || type == InventoryType.CREATIVE || type == InventoryType.PLAYER) {
            return;
        }
        if (top.getHolder() instanceof id.gukgukcraft.ggfish.ui.MenuHolder) {
            return;
        }
        for (int i = 0; i < top.getSize(); i++) {
            ItemStack item = top.getItem(i);
            if (!rigItems.isSoulbound(item)) continue;
            top.setItem(i, null);
            if (rigItems.isEquippedRod(item) && !isForeignSoulbound(item, player) && !rigItems.hasEquippedRod(player)) {
                int empty = player.getInventory().firstEmpty();
                if (empty >= 0) {
                    player.getInventory().setItem(empty, item);
                }
            }
        }
        rigItems.deduplicateEquippedRods(player);
    }

    /** Blokir Hopper / Dropper / Minecart Hopper memindahkan item soulbound, atau mendorong Ikan Fisik ke Furnace/Crafter/Dispenser/Dropper. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryMove(InventoryMoveItemEvent event) {
        ItemStack item = event.getItem();
        if (rigItems.isSoulbound(item)) {
            event.setCancelled(true);
            return;
        }
        if (preventPhysicalVanillaUse() && rigItems.isPhysicalFish(item)
            && isBlockedPhysicalInventory(event.getDestination())) {
            event.setCancelled(true);
        }
    }

    /** Blokir Hopper / Minecart Hopper menyedot item Soulbound dari tanah (anti-exploit). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHopperPickup(InventoryPickupItemEvent event) {
        ItemStack stack = event.getItem().getItemStack();
        if (!rigItems.isSoulbound(stack)) return;
        event.setCancelled(true);
        if (rigItems.isHoldFish(stack)) {
            event.getItem().remove();
        }
    }

    /** Blokir Dispenser / Dropper memuntahkan atau memproses item Soulbound &amp; Ikan Fisik (termasuk Multiblock Slimefun4). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockDispense(BlockDispenseEvent event) {
        ItemStack item = event.getItem();
        if (rigItems.isSoulbound(item) || (preventPhysicalVanillaUse() && rigItems.isPhysicalFish(item))) {
            event.setCancelled(true);
        }
    }

    /** Blokir Campfire / Soul Campfire memasak item Soulbound atau Ikan Fisik (defense-in-depth). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockCook(BlockCookEvent event) {
        ItemStack src = event.getSource();
        if (rigItems.isSoulbound(src) || (preventPhysicalVanillaUse() && rigItems.isPhysicalFish(src))) {
            event.setCancelled(true);
        }
    }

    /** Cegah item Soulbound atau Ikan Fisik di tanah bergabung menjadi 1 stack (defense-in-depth anti-dupe). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemMerge(ItemMergeEvent event) {
        ItemStack a = event.getEntity().getItemStack();
        ItemStack b = event.getTarget().getItemStack();
        if (rigItems.isSoulbound(a) || rigItems.isSoulbound(b)
            || rigItems.isPhysicalFish(a) || rigItems.isPhysicalFish(b)) {
            event.setCancelled(true);
        }
    }

    /** Defense-in-depth: blokir menempelkan/menukar item Soulbound ke ArmorStand. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArmorStandManipulate(PlayerArmorStandManipulateEvent event) {
        if (rigItems.isSoulbound(event.getPlayerItem()) || rigItems.isSoulbound(event.getArmorStandItem())) {
            event.setCancelled(true);
        }
    }

    /** Blokir 1.21+ Crafter merah otomatis memproses item soulbound atau Ikan Fisik. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafterCraft(CrafterCraftEvent event) {
        if (event.getBlock().getState() instanceof org.bukkit.block.Crafter crafter
            && containsProtectedWorkstationItem(crafter.getInventory())) {
            event.setCancelled(true);
        }
    }

    /** Cegah mob/pemain lain memungut item Soulbound yang entah bagaimana terjatuh di tanah. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        ItemStack item = event.getItem().getItemStack();
        if (!rigItems.isSoulbound(item)) return;
        if (rigItems.isHoldFish(item)) {
            event.setCancelled(true);
            event.getItem().remove();
            return;
        }
        if (!(event.getEntity() instanceof Player picker) || isForeignSoulbound(item, picker)) {
            event.setCancelled(true);
            event.getItem().remove();
        }
    }

    /** Auto-return Hold Fish ke Fish Net saat pemain melempar pancing (sesuai lore Hold Fish). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCastAutoReturnHoldFish(GGFishCastEvent event) {
        removeHoldFish(event.getPlayer());
    }

    // ------------------------------------------------------------------ Defense-in-depth: Anvil, Grindstone, Enchant, Craft, Smithing

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        if (containsProtectedWorkstationItem(event.getInventory())) {
            event.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareGrindstone(PrepareGrindstoneEvent event) {
        if (containsProtectedWorkstationItem(event.getInventory())) {
            event.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        if (containsProtectedWorkstationItem(event.getInventory())) {
            event.getInventory().setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (containsProtectedWorkstationItem(event.getInventory())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareSmithing(PrepareSmithingEvent event) {
        if (containsProtectedWorkstationItem(event.getInventory())) {
            event.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPrepareEnchant(PrepareItemEnchantEvent event) {
        if (isProtectedWorkstationItem(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent event) {
        if (isProtectedWorkstationItem(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFurnaceSmelt(FurnaceSmeltEvent event) {
        if (preventPhysicalVanillaUse() && rigItems.isPhysicalFish(event.getSource())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFurnaceBurn(FurnaceBurnEvent event) {
        ItemStack fuel = event.getFuel();
        if (rigItems.isSoulbound(fuel)
            || rigItems.isTrophyDecor(fuel)
            || (preventPhysicalVanillaUse() && rigItems.isPhysicalFish(fuel))) {
            event.setCancelled(true);
        }
    }

    /** Blokir penyimpanan non-GUI (Soulbound) &amp; memasak/kompos (Ikan Fisik). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteractBlockStorage(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = event.getClickedBlock();
        if (block == null) return;
        ItemStack held = event.getItem();
        Material mat = block.getType();

        if (rigItems.isSoulbound(held)) {
            if (mat == Material.DECORATED_POT
                || mat == Material.CAMPFIRE
                || mat == Material.SOUL_CAMPFIRE
                || mat == Material.COMPOSTER
                || mat == Material.CHISELED_BOOKSHELF
                || mat == Material.LECTERN
                || mat == Material.JUKEBOX
                || mat == Material.FLOWER_POT
                || mat == Material.RESPAWN_ANCHOR
                || mat == Material.CAULDRON
                || mat == Material.WATER_CAULDRON
                || mat == Material.LAVA_CAULDRON
                || mat == Material.POWDER_SNOW_CAULDRON
                || mat == Material.TRIAL_SPAWNER
                || mat == Material.VAULT
                || mat.name().endsWith("_SHELF")) {
                event.setCancelled(true);
            }
            return;
        }
        if (preventPhysicalVanillaUse() && rigItems.isPhysicalFish(held)) {
            if (mat == Material.CAMPFIRE || mat == Material.SOUL_CAMPFIRE || mat == Material.COMPOSTER) {
                event.setCancelled(true);
            }
        }
    }

    /** Cegah durability vanilla Minecraft merusak Alat Pancing custom GGFish. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVanillaItemDamage(PlayerItemDamageEvent event) {
        if (rigItems.isSoulbound(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        handleEntityInteract(event.getPlayer(), event.getRightClicked(), event.getHand(), () -> event.setCancelled(true));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteractAtEntity(PlayerInteractAtEntityEvent event) {
        handleEntityInteract(event.getPlayer(), event.getRightClicked(), event.getHand(), () -> event.setCancelled(true));
    }

    private void handleEntityInteract(Player player, Entity target, EquipmentSlot hand, Runnable cancel) {
        ItemStack held = hand == EquipmentSlot.OFF_HAND
            ? player.getInventory().getItemInOffHand()
            : player.getInventory().getItemInMainHand();

        if (rigItems.isSoulbound(held)) {
            if (target instanceof ItemFrame || target instanceof ArmorStand || target instanceof Allay) {
                cancel.run();
            }
            return;
        }
        // Cegah tidak sengaja memberi makan Ikan Fisik mahal ke kucing/serigala/lumba-lumba/axolotl!
        if (preventPhysicalVanillaUse() && rigItems.isPhysicalFish(held)) {
            if (target instanceof Cat || target instanceof Ocelot || target instanceof Wolf
                || target instanceof Dolphin || target instanceof Axolotl
                || target instanceof PolarBear || target instanceof Fox) {
                cancel.run();
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (rigItems.isSoulbound(event.getItem())
            || (preventPhysicalVanillaUse() && rigItems.isPhysicalFish(event.getItem()))) {
            event.setCancelled(true);
        }
    }

    /** Prioritas LOWEST agar EQUIPPED_ROD &amp; HOLD_FISH dicabut dari drops SEBELUM plugin Grave/DeathChest/Slimefun menyalinnya! */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        int restoredSlot = -1;

        Iterator<ItemStack> it = event.getDrops().iterator();
        while (it.hasNext()) {
            ItemStack drop = it.next();
            if (rigItems.isHoldFish(drop)) {
                it.remove();
            } else if (rigItems.isEquippedRod(drop)) {
                restoredSlot = Math.max(1, rigItems.getRigSlot(drop));
                it.remove();
            }
        }

        if (event.getKeepInventory()) {
            removeHoldFish(player);
        } else if (restoredSlot > 0) {
            pendingRodRestore.put(player.getUniqueId(), restoredSlot);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Integer slot = pendingRodRestore.remove(player.getUniqueId());

        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            // Selalu bersihkan Hold Fish & duplikat Rod (aman untuk plugin VIP KeepInventory yang mengubah flag di priority NORMAL)
            removeHoldFish(player);
            rigItems.deduplicateEquippedRods(player);
            if (slot != null && !rigItems.hasEquippedRod(player)) {
                playerCache.get(player.getUniqueId()).ifPresent(profile -> rigItems.equipRod(player, profile, slot));
            }
        }, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        removeHoldFish(event.getPlayer());
        purgeForeignSoulbound(event.getPlayer());
        rigItems.deduplicateEquippedRods(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        removeHoldFish(event.getPlayer());
        pendingRodRestore.remove(event.getPlayer().getUniqueId());
    }

    private boolean preventPhysicalVanillaUse() {
        return configManager.settings().fishStorage().preventVanillaUse();
    }

    private static boolean isBlockedPhysicalInventory(Inventory inv) {
        if (inv == null) return false;
        if (isBlockedPhysicalWorkstation(inv.getType())) return true;
        // Blokir GUI mesin/multiblock Slimefun4 (tanpa import pihak ketiga, patuh AGENTS.md Rule #6)
        Object holder = inv.getHolder();
        if (holder != null) {
            String holderName = holder.getClass().getName().toLowerCase(java.util.Locale.ROOT);
            if (holderName.contains("slimefun") || holderName.contains("mrcookieslime")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBlockedPhysicalWorkstation(InventoryType t) {
        return t == InventoryType.FURNACE
            || t == InventoryType.SMOKER
            || t == InventoryType.BLAST_FURNACE
            || t == InventoryType.ANVIL
            || t == InventoryType.GRINDSTONE
            || t == InventoryType.ENCHANTING
            || t == InventoryType.SMITHING
            || t == InventoryType.CRAFTER
            || t == InventoryType.MERCHANT
            || t == InventoryType.DISPENSER
            || t == InventoryType.DROPPER
            || t == InventoryType.BREWING
            || t == InventoryType.CARTOGRAPHY
            || t == InventoryType.LOOM
            || t == InventoryType.STONECUTTER
            || t == InventoryType.BEACON;
    }

    private boolean isProtectedWorkstationItem(ItemStack item) {
        return rigItems.isSoulbound(item)
            || rigItems.isTrophyDecor(item)
            || (preventPhysicalVanillaUse() && rigItems.isPhysicalFish(item));
    }

    private boolean containsProtectedWorkstationItem(Inventory inv) {
        if (inv == null) return false;
        for (int i = 0; i < inv.getSize(); i++) {
            if (isProtectedWorkstationItem(inv.getItem(i))) return true;
        }
        return false;
    }

    private void removeHoldFish(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (rigItems.isHoldFish(inv.getItem(i))) {
                inv.setItem(i, null);
            }
        }
    }

    private boolean isForeignSoulbound(ItemStack item, Player player) {
        if (!rigItems.isSoulbound(item)) return false;
        return rigItems.getOwnerUuid(item)
            .map(owner -> !owner.equals(player.getUniqueId()))
            .orElse(false);
    }

    private void purgeForeignSoulbound(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (isForeignSoulbound(inv.getItem(i), player)) {
                inv.setItem(i, null);
            }
        }
    }

    private static boolean isBundle(ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        Material type = item.getType();
        return type == Material.BUNDLE || type.name().endsWith("_BUNDLE");
    }
}
