package id.gukgukcraft.ggfish.database.model;

/** Reel permanen di Rod Locker pemain ({@code gf_player_reels}). */
public final class OwnedReel {

    private final String reelId;
    private volatile double durability;

    public OwnedReel(String reelId, double durability) {
        this.reelId = reelId;
        this.durability = Math.max(0.0, durability);
    }

    public String reelId() { return reelId; }
    public double durability() { return durability; }
    public boolean isBroken() { return durability <= 0.0; }

    public void setDurability(double durability) {
        this.durability = Math.max(0.0, durability);
    }

    public void applyWear(double wear) {
        this.durability = Math.max(0.0, this.durability - Math.max(0.0, wear));
    }
}
