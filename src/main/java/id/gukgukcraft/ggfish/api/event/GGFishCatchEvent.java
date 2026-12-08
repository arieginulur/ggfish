package id.gukgukcraft.ggfish.api.event;

import id.gukgukcraft.ggfish.api.FishCatchRecord;
import id.gukgukcraft.ggfish.mechanics.rig.RigBalanceEvaluator;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Dipicu saat pemain menuntaskan minigame dan berhasil menangkap ikan (baik KEEP maupun RELEASE).
 * Cocok untuk integrasi Job Fisherman XP dan Quest NPC ("Tangkap ikan X").
 */
public final class GGFishCatchEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final FishCatchRecord catchRecord;
    private final RigBalanceEvaluator.Assessment rig;
    private final long xpAwarded;
    private final boolean released;

    public GGFishCatchEvent(
        Player player,
        FishCatchRecord catchRecord,
        RigBalanceEvaluator.Assessment rig,
        long xpAwarded,
        boolean released
    ) {
        super(player);
        this.catchRecord = catchRecord;
        this.rig = rig;
        this.xpAwarded = xpAwarded;
        this.released = released;
    }

    public FishCatchRecord getCatchRecord() {
        return catchRecord;
    }

    public RigBalanceEvaluator.Assessment getRig() {
        return rig;
    }

    public long getXpAwarded() {
        return xpAwarded;
    }

    public boolean isReleased() {
        return released;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
