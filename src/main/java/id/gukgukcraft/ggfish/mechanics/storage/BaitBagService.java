package id.gukgukcraft.ggfish.mechanics.storage;

import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.config.model.TackleDefinitions.Bait;
import id.gukgukcraft.ggfish.database.model.PlayerProfile;
import id.gukgukcraft.ggfish.database.model.RigLoadout;

import java.util.Optional;

/**
 * Mengelola Bait Bag virtual (5 tier) dan fitur Auto-Refill otomatis ke Alat Pancing saat bait habis.
 */
public final class BaitBagService {

    public static final int DEFAULT_RIG_STACK = 16;

    public record RefillResult(boolean refilled, int amountLoaded, String baitDisplayName) {
        public static RefillResult none() { return new RefillResult(false, 0, ""); }
    }

    private final ConfigManager configManager;

    public BaitBagService(ConfigManager configManager) {
        this.configManager = configManager;
    }

    /** Menambahkan umpan ke Bait Bag sesuai batas tier. Mengembalikan jumlah yang benar-benar masuk. */
    public int addBait(PlayerProfile profile, String baitId, int amount) {
        if (amount <= 0 || configManager.registry().bait(baitId).isEmpty()) return 0;

        BaitBagTier tier = BaitBagTier.ofLevel(profile.baitBagLevel());
        int current = profile.baitAmount(baitId);
        if (current == 0 && profile.baitBag().size() >= tier.maxBaitTypes()) {
            return 0; // Slot jenis umpan penuh
        }
        int space = Math.max(0, tier.maxPerBait() - current);
        int added = Math.min(space, amount);
        if (added > 0) {
            profile.setBaitAmount(baitId, current + added);
            profile.markDirty();
        }
        return added;
    }

    /** Memindahkan umpan dari Bait Bag ke Rig aktif (mengembalikan sisa bait lama ke Bait Bag jika muat). */
    public int equipBaitFromBag(PlayerProfile profile, RigLoadout rig, String baitId, int desiredAmount) {
        int available = profile.baitAmount(baitId);
        if (available <= 0) return 0;

        // Kembalikan bait lama di Rig ke Bait Bag jika berbeda jenis
        if (rig.baitId() != null && rig.baitAmount() > 0 && !rig.baitId().equals(baitId)) {
            addBait(profile, rig.baitId(), rig.baitAmount());
            rig.clearBait();
        }

        int existingOnRig = baitId.equals(rig.baitId()) ? rig.baitAmount() : 0;
        int need = Math.max(0, desiredAmount - existingOnRig);
        int take = Math.min(available, need);
        if (take <= 0) return 0;

        profile.setBaitAmount(baitId, available - take);
        rig.setBait(baitId, existingOnRig + take);
        profile.markDirty();
        return take;
    }

    /** Dipanggil otomatis oleh DurabilityService ketika Bait pada Rig mencapai 0. */
    public RefillResult tryAutoRefill(PlayerProfile profile, RigLoadout rig, String depletedBaitId) {
        if (depletedBaitId == null) return RefillResult.none();
        int stock = profile.baitAmount(depletedBaitId);
        if (stock <= 0) return RefillResult.none();

        int take = Math.min(DEFAULT_RIG_STACK, stock);
        profile.setBaitAmount(depletedBaitId, stock - take);
        rig.setBait(depletedBaitId, take);
        profile.markDirty();

        String display = Optional.ofNullable(configManager.registry().bait(depletedBaitId).orElse(null))
            .map(Bait::displayName)
            .orElse(depletedBaitId);
        return new RefillResult(true, take, display);
    }
}
