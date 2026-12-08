package id.gukgukcraft.ggfish.mechanics.rig;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;

import java.util.Objects;

/**
 * Pusat konstanta {@link NamespacedKey} PersistentDataContainer (PDC) untuk seluruh item GukGukCraft-CustomFishing.
 * <p>
 * Namespace PDC dipatok tetap ke {@code "ggfish"} agar item, trophy, dan tag entitas tetap 100% kompatibel
 * meskipun nama plugin berubah menjadi {@code GukGukCraft-CustomFishing}.
 */
public final class GGFishKeys {

    public static final String PDC_NAMESPACE = "ggfish";

    public static final String TYPE_EQUIPPED_ROD = "EQUIPPED_ROD";
    public static final String TYPE_HOLD_FISH = "HOLD_FISH";
    public static final String TYPE_PHYSICAL_FISH = "PHYSICAL_FISH";
    public static final String TYPE_TACKLE = "TACKLE";
    public static final String TYPE_TROPHY_DECOR = "TROPHY_DECOR";

    public final NamespacedKey itemType;
    public final NamespacedKey ownerUuid;
    public final NamespacedKey rigSlot;
    public final NamespacedKey catchId;
    public final NamespacedKey tackleCategory;
    public final NamespacedKey tackleId;

    // PDC metadata khusus Ikan Fisik (PHYSICAL_FISH)
    public final NamespacedKey fishId;
    public final NamespacedKey weightKg;
    public final NamespacedKey lengthCm;
    public final NamespacedKey weightTier;
    public final NamespacedKey originZone;
    public final NamespacedKey baseValue;
    public final NamespacedKey caughtAt;
    public final NamespacedKey catcherName;
    public final NamespacedKey uniqueFishUid;

    public GGFishKeys(Plugin plugin) {
        this.itemType = key("item_type");
        this.ownerUuid = key("owner_uuid");
        this.rigSlot = key("rig_slot");
        this.catchId = key("catch_id");
        this.tackleCategory = key("tackle_category");
        this.tackleId = key("tackle_id");

        this.fishId = key("fish_id");
        this.weightKg = key("weight_kg");
        this.lengthCm = key("length_cm");
        this.weightTier = key("weight_tier");
        this.originZone = key("origin_zone");
        this.baseValue = key("base_value");
        this.caughtAt = key("caught_at");
        this.catcherName = key("catcher_name");
        this.uniqueFishUid = key("fish_uid");
    }

    public static NamespacedKey key(String name) {
        return Objects.requireNonNull(
            NamespacedKey.fromString(PDC_NAMESPACE + ":" + name),
            "Invalid GGFish PDC key: " + name
        );
    }
}
