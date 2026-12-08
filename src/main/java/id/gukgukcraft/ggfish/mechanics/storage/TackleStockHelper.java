package id.gukgukcraft.ggfish.mechanics.storage;

import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Rod;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;

/**
 * Single Source of Truth untuk aturan stok virtual Tackle (Line meteran &amp; Hook/Lure) ala Fishing Planet:
 * <ul>
 *     <li><b>Line (Spool Meteran):</b> 1 Spool = {@value #SPOOL_METERS}m, maks {@value #MAX_LINE_METERS}m per jenis.</li>
 *     <li><b>Kebutuhan per Rod:</b> Rod ringan (≤10kg) = 25m (4× pasang), Medium (≤35kg) = 35m (~3× pasang), Berat/Laut (&gt;35kg) = 50m (2× pasang).</li>
 *     <li><b>Hook / Lure:</b> Maks {@value #MAX_HOOK_LURE_STOCK} pcs per jenis (1 stack).</li>
 *     <li><b>Sell-Back Rod &amp; Reel:</b> Refund {@value #SELL_BACK_RATIO} (50%) di NPC Tackle Shop.</li>
 * </ul>
 */
public final class TackleStockHelper {

    public static final int SPOOL_METERS = 100;
    public static final int MAX_LINE_METERS = 500;
    public static final int MAX_HOOK_LURE_STOCK = 64;
    public static final double SELL_BACK_RATIO = 0.50;

    private TackleStockHelper() {}

    /** Panjang senar (meter) yang dibutuhkan untuk memasang Line baru ke Rod tertentu. */
    public static int requiredLineMeters(Rod rod) {
        if (rod == null) return 25;
        if (rod.maxWeightKg() <= 10.0) return 25;
        if (rod.maxWeightKg() <= 35.0) return 35;
        return 50;
    }

    /** Menambahkan meteran Line ke Line Locker (dibatasi {@value #MAX_LINE_METERS}m). Mengembalikan meter yang masuk. */
    public static int addLineMeters(PlayerProfile profile, String lineId, int meters) {
        if (lineId == null || meters <= 0) return 0;
        int current = profile.lineMeters(lineId);
        int space = Math.max(0, MAX_LINE_METERS - current);
        int added = Math.min(space, meters);
        if (added > 0) {
            profile.setLineMeters(lineId, current + added);
            profile.markDirty();
        }
        return added;
    }

    /** Mengurangi meteran Line dari Line Locker. Mengembalikan {@code true} jika stok cukup. */
    public static boolean consumeLineMeters(PlayerProfile profile, String lineId, int meters) {
        if (lineId == null || meters <= 0) return false;
        int current = profile.lineMeters(lineId);
        if (current < meters) return false;
        profile.setLineMeters(lineId, current - meters);
        profile.markDirty();
        return true;
    }

    /** Menambahkan stok Hook/Lure ke Locker (dibatasi {@value #MAX_HOOK_LURE_STOCK}). Mengembalikan jumlah yang masuk. */
    public static int addHookLure(PlayerProfile profile, String hookId, int amount) {
        if (hookId == null || amount <= 0) return 0;
        int current = profile.hookLureAmount(hookId);
        int space = Math.max(0, MAX_HOOK_LURE_STOCK - current);
        int added = Math.min(space, amount);
        if (added > 0) {
            profile.setHookLureAmount(hookId, current + added);
            profile.markDirty();
        }
        return added;
    }

    /** Mengurangi stok Hook/Lure dari Locker. Mengembalikan {@code true} jika stok cukup. */
    public static boolean consumeHookLure(PlayerProfile profile, String hookId, int amount) {
        if (hookId == null || amount <= 0) return false;
        int current = profile.hookLureAmount(hookId);
        if (current < amount) return false;
        profile.setHookLureAmount(hookId, current - amount);
        profile.markDirty();
        return true;
    }

    /** Nilai stack visual yang aman untuk Java &amp; Bedrock (clamped 1..64). */
    public static int visualStackAmount(int actualCount) {
        return Math.max(1, Math.min(64, actualCount));
    }

    /** Menghitung nilai jual kembali 50% untuk Rod/Reel pada kondisi 100%. */
    public static double sellBackPrice(double originalPrice) {
        return sellBackPrice(originalPrice, 1.0);
    }

    /**
     * Menghitung nilai jual kembali Rod/Reel berdasarkan kondisi durability (0.0..1.0):
     * 50% saat kondisi 100%, turun proporsional hingga 35% saat kondisi 0% agar tidak pernah
     * lebih murah menjual &amp; beli ulang dibanding melakukan Repair!
     */
    public static double sellBackPrice(double originalPrice, double durabilityRatio) {
        double clamped = Math.max(0.0, Math.min(1.0, durabilityRatio));
        double conditionFactor = 0.70 + 0.30 * clamped;
        return Math.max(0.0, Math.round(originalPrice * SELL_BACK_RATIO * conditionFactor * 100.0) / 100.0);
    }
}
