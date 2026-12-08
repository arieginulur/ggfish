package id.gukgukcraft.ggfish.ui;

import id.gukgukcraft.ggfish.config.model.ItemRef;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/** Konstanta {@link ItemRef} untuk seluruh 30 ikon UI ItemsAdder (dengan fallback vanilla wajib). */
public final class UiIcons {

    public static final ItemRef WORKBENCH = ref("ui_workbench", Material.FISHING_ROD);
    public static final ItemRef FISHNET = ref("ui_fishnet", Material.COD_BUCKET);
    public static final ItemRef BAITBAG = ref("ui_baitbag", Material.BUNDLE);
    public static final ItemRef FORECAST = ref("ui_forecast", Material.CLOCK);
    public static final ItemRef BESTIARY = ref("ui_bestiary", Material.BOOK);
    public static final ItemRef MISSIONS = ref("ui_missions", Material.FILLED_MAP);
    public static final ItemRef PROFILE = ref("ui_profile", Material.NAME_TAG);
    public static final ItemRef SETTINGS = ref("ui_settings", Material.COMPARATOR);

    public static final ItemRef FORECAST_LOW = ref("ui_forecast_low", Material.RED_STAINED_GLASS_PANE);
    public static final ItemRef FORECAST_MED = ref("ui_forecast_med", Material.YELLOW_STAINED_GLASS_PANE);
    public static final ItemRef FORECAST_HIGH = ref("ui_forecast_high", Material.LIME_STAINED_GLASS_PANE);
    public static final ItemRef FORECAST_PEAK = ref("ui_forecast_peak", Material.GOLD_BLOCK);

    public static final ItemRef BALANCE_OK = ref("ui_balance_ok", Material.LIME_DYE);
    public static final ItemRef BALANCE_WARN = ref("ui_balance_warn", Material.YELLOW_DYE);
    public static final ItemRef BALANCE_RISK = ref("ui_balance_risk", Material.RED_DYE);

    public static final ItemRef ARROW_PREV = ref("ui_arrow_prev", Material.ARROW);
    public static final ItemRef ARROW_NEXT = ref("ui_arrow_next", Material.SPECTRAL_ARROW);
    public static final ItemRef SORT = ref("ui_sort", Material.HOPPER);
    public static final ItemRef RELEASE = ref("ui_release", Material.WATER_BUCKET);
    public static final ItemRef TRANSPARENT = ref("ui_transparent", Material.LIGHT_GRAY_STAINED_GLASS_PANE);
    public static final ItemRef TROPHY_PLAQUE = ref("trophy_plaque", Material.OAK_SIGN);

    // Phase 4 Polish — Custom Icons menggantikan vanilla placeholders
    public static final ItemRef FISH_UNKNOWN = ref("ui_fish_unknown", Material.GRAY_DYE);
    public static final ItemRef LOCK = ref("ui_lock", Material.IRON_BARS);
    public static final ItemRef UNEQUIP = ref("ui_unequip", Material.CHEST);
    public static final ItemRef TOGGLE_ON = ref("ui_toggle_on", Material.LIME_DYE);
    public static final ItemRef TOGGLE_OFF = ref("ui_toggle_off", Material.RED_DYE);
    public static final ItemRef CLOSE = ref("ui_close", Material.BARRIER);
    public static final ItemRef CLAIM = ref("ui_claim", Material.GOLD_INGOT);
    public static final ItemRef CHECK = ref("ui_check", Material.EMERALD);
    public static final ItemRef DEMAND = ref("ui_demand", Material.BELL);
    public static final ItemRef LINE_TANGLED = ref("ui_line_tangled", Material.COBWEB);

    private UiIcons() {}

    public static ItemStack resolve(ItemResolver resolver, ItemRef ref) {
        return resolver.resolve(ref);
    }

    /** Untuk tombol yang terlukis di Custom GUI texture: pakai ikon transparan jika Custom Overlay aktif, fallback jika tidak. */
    public static ItemStack paintedOr(ItemResolver resolver, boolean customOverlay, Material fallback) {
        if (customOverlay) {
            return resolver.resolve(TRANSPARENT);
        }
        return new ItemStack(fallback);
    }

    /** Overload dengan {@link ItemRef} fallback ketika overlay tidak aktif (mis. Bedrock). */
    public static ItemStack paintedOr(ItemResolver resolver, boolean customOverlay, ItemRef fallback) {
        if (customOverlay) {
            return resolver.resolve(TRANSPARENT);
        }
        return resolver.resolve(fallback);
    }

    private static ItemRef ref(String id, Material fallback) {
        return new ItemRef("itemsadder:ggfish:" + id, fallback);
    }
}
