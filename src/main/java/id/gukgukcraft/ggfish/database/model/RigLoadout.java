package id.gukgukcraft.ggfish.database.model;

/** Satu preset rakitan Alat Pancing pada slot 1–4 ({@code gf_player_rigs}). */
public final class RigLoadout {

    private final int slot;
    private volatile String rodId;
    private volatile String reelId;
    private volatile String lineId;
    private volatile double lineDurability;
    private volatile String hookOrLureId;
    private volatile double hookOrLureDurability;
    private volatile String baitId;
    private volatile int baitAmount;

    public RigLoadout(
        int slot,
        String rodId,
        String reelId,
        String lineId,
        double lineDurability,
        String hookOrLureId,
        double hookOrLureDurability,
        String baitId,
        int baitAmount
    ) {
        this.slot = slot;
        this.rodId = rodId;
        this.reelId = reelId;
        this.lineId = lineId;
        this.lineDurability = Math.max(0.0, lineDurability);
        this.hookOrLureId = hookOrLureId;
        this.hookOrLureDurability = Math.max(0.0, hookOrLureDurability);
        this.baitId = baitId;
        this.baitAmount = Math.max(0, baitAmount);
    }

    public static RigLoadout empty(int slot) {
        return new RigLoadout(slot, null, null, null, 100.0, null, 100.0, null, 0);
    }

    public int slot() { return slot; }
    public String rodId() { return rodId; }
    public String reelId() { return reelId; }
    public String lineId() { return lineId; }
    public double lineDurability() { return lineDurability; }
    public String hookOrLureId() { return hookOrLureId; }
    public double hookOrLureDurability() { return hookOrLureDurability; }
    public String baitId() { return baitId; }
    public int baitAmount() { return baitAmount; }

    public void setRodId(String rodId) { this.rodId = rodId; }
    public void setReelId(String reelId) { this.reelId = reelId; }

    public void setLine(String lineId, double durability) {
        this.lineId = lineId;
        this.lineDurability = Math.max(0.0, durability);
    }

    public void setLineDurability(double lineDurability) {
        this.lineDurability = Math.max(0.0, lineDurability);
    }

    public void setHookOrLure(String hookOrLureId, double durability) {
        this.hookOrLureId = hookOrLureId;
        this.hookOrLureDurability = Math.max(0.0, durability);
    }

    public void setHookOrLureDurability(double hookOrLureDurability) {
        this.hookOrLureDurability = Math.max(0.0, hookOrLureDurability);
    }

    public void setBait(String baitId, int amount) {
        this.baitId = baitId;
        this.baitAmount = Math.max(0, amount);
    }

    public void clearBait() {
        this.baitId = null;
        this.baitAmount = 0;
    }

    /** Line Snap: hapus Line dan Hook/Lure di ujungnya; Rod &amp; Reel tetap aman. */
    public void applyLineSnap() {
        this.lineId = null;
        this.lineDurability = 0.0;
        this.hookOrLureId = null;
        this.hookOrLureDurability = 0.0;
    }
}
