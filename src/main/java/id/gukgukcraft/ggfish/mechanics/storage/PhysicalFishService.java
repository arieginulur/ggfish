package id.gukgukcraft.ggfish.mechanics.storage;

import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.config.Messages;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.config.model.WeightTier;
import id.gukgukcraft.ggfish.config.model.ZoneDefinition;
import id.gukgukcraft.ggfish.database.model.CaughtFish;
import id.gukgukcraft.ggfish.engine.loot.RolledFish;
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

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Mengelola item Ikan Fisik ({@code PHYSICAL_FISH}) untuk mode {@code fish-storage.mode: PHYSICAL}:
 * <ul>
 *     <li>Menyimpan seluruh atribut ikan (spesies, berat kg, panjang cm, tier, zona, nilai jual, penangkap) di PDC</li>
 *     <li>Non-stackable ({@code maxStackSize = 1} + unique UUID per ekor) agar mustahil di-dupe/ditumpuk</li>
 *     <li>Mendukung scan inventory &amp; penghapusan slot terverifikasi UUID untuk NPC Merchant, Trophy Trade, &amp; Deposit Fish Net</li>
 * </ul>
 */
public final class PhysicalFishService {

    public record PhysicalFishData(
        String fishId,
        double weightKg,
        double lengthCm,
        WeightTier weightTier,
        String originZone,
        double baseValue,
        Instant caughtAt,
        String catcherName,
        String uniqueUid
    ) {
        public String formattedWeight() {
            return String.format(Locale.US, "%.2f kg", weightKg);
        }

        public String formattedLength() {
            return String.format(Locale.US, "%.1f cm", lengthCm);
        }

        public CaughtFish toTransientCaughtFish(UUID ownerUuid) {
            return new CaughtFish(0L, ownerUuid, fishId, weightKg, lengthCm, weightTier, originZone, baseValue, caughtAt);
        }
    }

    public record SlottedPhysicalFish(int inventorySlot, ItemStack stack, PhysicalFishData data) {}

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final GGFishKeys keys;
    private final ConfigManager configManager;
    private final ItemResolver itemResolver;

    public PhysicalFishService(GGFishKeys keys, ConfigManager configManager, ItemResolver itemResolver) {
        this.keys = keys;
        this.configManager = configManager;
        this.itemResolver = itemResolver;
    }

    public boolean isPhysicalFish(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        String type = item.getItemMeta().getPersistentDataContainer().get(keys.itemType, PersistentDataType.STRING);
        return GGFishKeys.TYPE_PHYSICAL_FISH.equals(type);
    }

    public ItemStack buildItem(FishDefinition def, RolledFish rolled, String catcherName) {
        return buildItemInternal(
            def,
            rolled.weightKg(),
            rolled.lengthCm(),
            rolled.weightTier(),
            rolled.originZoneId(),
            rolled.baseValue(),
            Instant.now(),
            catcherName
        );
    }

    public ItemStack buildItem(FishDefinition def, CaughtFish caught, String catcherName) {
        return buildItemInternal(
            def,
            caught.weightKg(),
            caught.lengthCm(),
            caught.weightTier(),
            caught.originZone(),
            caught.baseValue(),
            caught.caughtAt() != null ? caught.caughtAt() : Instant.now(),
            catcherName
        );
    }

    private ItemStack buildItemInternal(
        FishDefinition def,
        double weightKg,
        double lengthCm,
        WeightTier tier,
        String originZone,
        double baseValue,
        Instant caughtAt,
        String catcherName
    ) {
        boolean use3d = configManager.settings().fishStorage().use3dModelWhenAvailable();
        ItemStack stack = use3d
            ? itemResolver.resolveCustomOnly("itemsadder", "ggfish:model_" + def.id() + "_3d")
                .orElseGet(() -> itemResolver.resolve(def.item()))
            : itemResolver.resolve(def.item());
        stack.setAmount(1);

        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return stack;

        meta.setMaxStackSize(1);

        Messages msg = configManager.messages();
        String tierTag = switch (tier) {
            case YOUNG -> "<gray>[YOUNG]</gray>";
            case COMMON -> "<white>[COMMON]</white>";
            case TROPHY -> "<gold><bold>[TROPHY]</bold></gold>";
            case UNIQUE -> "<light_purple><bold>[UNIQUE]</bold></light_purple>";
        };
        String safeZone = originZone == null || originZone.isBlank() ? "open_water" : originZone;
        String zoneLabel = configManager.registry().zone(safeZone)
            .map(ZoneDefinition::displayName)
            .orElse("<gray>" + safeZone + "</gray>");
        ZoneId tz = configManager.settings().harbourDemand().timezone();
        String dateText = DATE_FMT.format(caughtAt.atZone(tz));
        String safeCatcher = (catcherName == null || catcherName.isBlank()) ? "Unknown" : catcherName;

        meta.displayName(RigItemService.noItalic(msg.parse(def.displayName() + " " + tierTag)));

        List<Component> lore = new ArrayList<>();
        lore.add(RigItemService.noItalic(msg.parse("<dark_gray>Ikan Tangkapan GGFish (Fisik)</dark_gray>")));
        lore.add(Component.empty());
        lore.add(RigItemService.noItalic(msg.parse("<gray>Berat    : <white>" + String.format(Locale.US, "%.2f kg", weightKg) + "</white></gray>")));
        lore.add(RigItemService.noItalic(msg.parse("<gray>Panjang  : <white>" + String.format(Locale.US, "%.1f cm", lengthCm) + "</white></gray>")));
        lore.add(RigItemService.noItalic(msg.parse("<gray>Estimasi : <green>" + String.format(Locale.US, "%.1f", baseValue) + "</green></gray>")));
        lore.add(RigItemService.noItalic(msg.parse("<gray>Lokasi   : </gray>" + zoneLabel)));
        lore.add(RigItemService.noItalic(msg.parse("<gray>Tanggal  : <white>" + dateText + "</white></gray>")));
        lore.add(RigItemService.noItalic(msg.parse("<gray>Pemancing: <aqua>" + safeCatcher + "</aqua></gray>")));
        lore.add(Component.empty());
        lore.add(RigItemService.noItalic(msg.parse("<dark_aqua>Jual di NPC Fish Merchant atau simpan ke Fish Net (/fish net).</dark_aqua>")));

        meta.lore(lore);
        if (tier.isTrophyEligible()) {
            meta.setEnchantmentGlintOverride(true);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);

        String uid = UUID.randomUUID().toString();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(keys.itemType, PersistentDataType.STRING, GGFishKeys.TYPE_PHYSICAL_FISH);
        pdc.set(keys.fishId, PersistentDataType.STRING, def.id());
        pdc.set(keys.weightKg, PersistentDataType.DOUBLE, weightKg);
        pdc.set(keys.lengthCm, PersistentDataType.DOUBLE, lengthCm);
        pdc.set(keys.weightTier, PersistentDataType.STRING, tier.name());
        pdc.set(keys.originZone, PersistentDataType.STRING, safeZone);
        pdc.set(keys.baseValue, PersistentDataType.DOUBLE, baseValue);
        pdc.set(keys.caughtAt, PersistentDataType.LONG, caughtAt.toEpochMilli());
        pdc.set(keys.catcherName, PersistentDataType.STRING, safeCatcher);
        pdc.set(keys.uniqueFishUid, PersistentDataType.STRING, uid);

        stack.setItemMeta(meta);
        return stack;
    }

    public Optional<PhysicalFishData> read(ItemStack item) {
        if (!isPhysicalFish(item)) return Optional.empty();
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String fishId = pdc.get(keys.fishId, PersistentDataType.STRING);
        Double weight = pdc.get(keys.weightKg, PersistentDataType.DOUBLE);
        Double length = pdc.get(keys.lengthCm, PersistentDataType.DOUBLE);
        String tierRaw = pdc.get(keys.weightTier, PersistentDataType.STRING);
        String zone = pdc.get(keys.originZone, PersistentDataType.STRING);
        Double val = pdc.get(keys.baseValue, PersistentDataType.DOUBLE);
        Long ts = pdc.get(keys.caughtAt, PersistentDataType.LONG);
        String catcher = pdc.get(keys.catcherName, PersistentDataType.STRING);
        String uid = pdc.get(keys.uniqueFishUid, PersistentDataType.STRING);

        if (fishId == null || weight == null || val == null || uid == null) return Optional.empty();
        if (!Double.isFinite(weight) || !Double.isFinite(val)) return Optional.empty();
        double safeLength = (length != null && Double.isFinite(length)) ? Math.max(1.0, length) : 10.0;
        WeightTier tier;
        try {
            tier = tierRaw != null ? WeightTier.valueOf(tierRaw) : WeightTier.COMMON;
        } catch (IllegalArgumentException e) {
            tier = WeightTier.COMMON;
        }
        return Optional.of(new PhysicalFishData(
            fishId,
            Math.max(0.01, weight),
            safeLength,
            tier,
            zone != null ? zone : "open_water",
            Math.max(0.0, val),
            ts != null ? Instant.ofEpochMilli(ts) : Instant.now(),
            catcher != null ? catcher : "Unknown",
            uid
        ));
    }

    /** Memindai seluruh slot inventory pemain (0..35 + offhand 40) untuk menemukan Ikan Fisik. */
    public List<SlottedPhysicalFish> scanInventory(PlayerInventory inv) {
        List<SlottedPhysicalFish> out = new ArrayList<>();
        if (inv == null) return out;
        for (int i = 0; i < 36; i++) {
            final int slot = i;
            ItemStack item = inv.getItem(slot);
            read(item).ifPresent(d -> out.add(new SlottedPhysicalFish(slot, item, d)));
        }
        ItemStack off = inv.getItemInOffHand();
        read(off).ifPresent(d -> out.add(new SlottedPhysicalFish(40, off, d)));
        return out;
    }

    /**
     * Menghapus Ikan Fisik pada slot tertentu dengan verifikasi {@code uniqueUid} (anti-dupe).
     * Jika item berpindah slot sebelum klik selesai, cari ulang berdasarkan {@code uniqueUid}.
     */
    public boolean removeExact(PlayerInventory inv, int hintSlot, String expectedUid) {
        if (inv == null || expectedUid == null) return false;
        if (matchesUidAt(inv, hintSlot, expectedUid)) {
            clearSlot(inv, hintSlot);
            return true;
        }
        for (int i = 0; i < 36; i++) {
            if (matchesUidAt(inv, i, expectedUid)) {
                clearSlot(inv, i);
                return true;
            }
        }
        if (matchesUidAt(inv, 40, expectedUid)) {
            clearSlot(inv, 40);
            return true;
        }
        return false;
    }

    public boolean giveToEmptySlot(Player player, ItemStack fishItem) {
        if (player == null || fishItem == null) return false;
        PlayerInventory inv = player.getInventory();
        int empty = inv.firstEmpty();
        if (empty == -1) return false;
        inv.setItem(empty, fishItem);
        return true;
    }

    private boolean matchesUidAt(PlayerInventory inv, int slot, String expectedUid) {
        ItemStack item = slot == 40 ? inv.getItemInOffHand() : (slot >= 0 && slot < 36 ? inv.getItem(slot) : null);
        return read(item).map(d -> expectedUid.equals(d.uniqueUid())).orElse(false);
    }

    private static void clearSlot(PlayerInventory inv, int slot) {
        ItemStack item = slot == 40 ? inv.getItemInOffHand() : inv.getItem(slot);
        if (item == null) return;
        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
        } else if (slot == 40) {
            inv.setItemInOffHand(null);
        } else {
            inv.setItem(slot, null);
        }
    }
}
