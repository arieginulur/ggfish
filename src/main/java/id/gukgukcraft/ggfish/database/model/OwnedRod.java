package id.gukgukcraft.ggfish.database.model;

/** Rod permanen di Rod Locker pemain ({@code gf_player_rods}). */
public final class OwnedRod {

    private final String rodId;
    private volatile double durability;
    private volatile int totalCaught;

    public OwnedRod(String rodId, double durability, int totalCaught) {
        this.rodId = rodId;
        this.durability = Math.max(0.0, durability);
        this.totalCaught = Math.max(0, totalCaught);
    }

    public String rodId() { return rodId; }
    public double durability() { return durability; }
    public int totalCaught() { return totalCaught; }

    public boolean isBroken() { return durability <= 0.0; }

    public void setDurability(double durability) {
        this.durability = Math.max(0.0, durability);
    }

    public void applyWear(double wear) {
        this.durability = Math.max(0.0, this.durability - Math.max(0.0, wear));
    }

    public void incrementCaught() {
        this.totalCaught++;
    }
}
