package id.gukgukcraft.ggfish.engine.visual;

import id.gukgukcraft.ggfish.config.model.WeightTier;
import id.gukgukcraft.ggfish.engine.minigame.FishingSession;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Mesin efek suara berlapis (Multi-Layer Dynamic Pitch Audio) bergaya Fishing Planet.
 * Menggunakan native Minecraft 1.21+ sound palette sehingga 100% imersif, latensi 0ms,
 * dan bekerja mulus di Java maupun Bedrock tanpa membebani ukuran resourcepack.
 */
public final class FishingSoundEngine {

    private FishingSoundEngine() {}

    public static void playSplashdown(Player player, Location loc) {
        if (player == null || loc == null) return;
        player.playSound(loc, Sound.ENTITY_FISHING_BOBBER_SPLASH, 0.45f, 1.35f);
        player.playSound(loc, Sound.ENTITY_PLAYER_SPLASH, 0.22f, 1.45f);
    }

    public static void playApproachSwim(Player player, Location loc) {
        if (player == null || loc == null) return;
        player.playSound(loc, Sound.ENTITY_FISH_SWIM, 0.38f, 1.25f);
    }

    public static void playNibble(Player player, Location loc) {
        if (player == null || loc == null) return;
        player.playSound(loc, Sound.ENTITY_FISHING_BOBBER_SPLASH, 0.48f, 1.55f);
        player.playSound(loc, Sound.BLOCK_BUBBLE_COLUMN_BUBBLE_POP, 0.65f, 1.3f);
    }

    public static void playStrike(Player player, Location loc) {
        if (player == null || loc == null) return;
        player.playSound(loc, Sound.ENTITY_FISHING_BOBBER_SPLASH, 1.0f, 0.88f);
        player.playSound(loc, Sound.ENTITY_DOLPHIN_SPLASH, 0.55f, 1.15f);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.65f, 1.75f);
    }

    public static void playPerfectHookSet(Plugin plugin, Player player) {
        if (player == null) return;
        Location pLoc = player.getLocation();
        player.playSound(pLoc, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.85f, 1.5f);
        player.playSound(pLoc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.35f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.85f, 1.95f);
            }
        }, 3L);
    }

    /** Dipanggil tiap tick selama duel: reel ratchet dinamis, water thrash, dan peringatan overload. */
    public static void tickFightAudio(Player player, FishingSession session, Location hookLoc) {
        if (player == null || hookLoc == null) return;
        int tick = session.tickCount();
        double tension = session.tension();
        double overload = session.overloadThreshold();

        // 1. Suara mekanis Reel Ratchet / Drag saat pemain menggulung (pitch naik mulus mengikuti Tension!)
        if (session.isReeling() && tick % 3 == 0) {
            float pitch = (float) Math.max(0.9, Math.min(1.95, 0.92 + (tension / 100.0) * 0.95));
            player.playSound(player.getLocation(), Sound.BLOCK_LEVER_CLICK, 0.22f, pitch);
            if (tension >= 45.0 && tick % 6 == 0) {
                player.playSound(player.getLocation(), Sound.BLOCK_TRIPWIRE_CLICK_ON, 0.24f, Math.min(2.0f, pitch + 0.15f));
            }
        }

        // 2. Suara air sesuai fase ikan
        switch (session.fightPhase()) {
            case RUN -> {
                if (tick % 9 == 0) {
                    player.playSound(hookLoc, Sound.ENTITY_FISH_SWIM, 0.50f, 1.05f);
                }
            }
            case THRASH -> {
                if (tick % 6 == 0) {
                    player.playSound(hookLoc, Sound.ENTITY_PLAYER_SPLASH, 0.55f, 1.15f);
                    player.playSound(hookLoc, Sound.ENTITY_COD_FLOP, 0.55f, 0.85f);
                }
            }
            case LAST_STAND -> {
                if (tick % 5 == 0) {
                    player.playSound(hookLoc, Sound.ENTITY_DOLPHIN_SPLASH, 0.65f, 0.9f);
                }
                if (tick % 14 == 0) {
                    player.playSound(player.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, 0.45f, 1.25f);
                }
            }
            case TIRED -> {
                // Tenang agar pemain fokus menarik & mendengar suara reel
            }
        }

        // 3. Peringatan tegang 2-tingkat:
        //    - Zona Merah (< 96%): klik peringatan teratur (High Strain, belum putus)
        //    - Peak Critical (>= 96%): bunyi tegang cepat + derit senar hampir putus!
        if (session.isPeakOverload() && tick % 2 == 0) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.80f, 1.95f);
            player.playSound(player.getLocation(), Sound.BLOCK_TRIPWIRE_CLICK_ON, 0.60f, 1.90f);
            if (tick % 4 == 0) {
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.28f, 1.75f);
            }
        } else if (tension >= overload && tick % 4 == 0) {
            float pitch = (float) Math.min(1.75, 1.15 + ((tension - overload) / 30.0));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.50f, pitch);
            player.playSound(player.getLocation(), Sound.BLOCK_TRIPWIRE_CLICK_ON, 0.32f, pitch);
        }
    }

    public static void playLineSnap(Player player, Location hookLoc) {
        if (player == null) return;
        Location pLoc = player.getLocation();
        player.playSound(pLoc, Sound.ENTITY_ITEM_BREAK, 1.0f, 0.80f);
        player.playSound(pLoc, Sound.BLOCK_TRIPWIRE_DETACH, 1.0f, 1.45f);
        if (hookLoc != null) {
            player.playSound(hookLoc, Sound.ENTITY_PLAYER_SPLASH, 0.65f, 0.75f);
        }
    }

    public static void playFishEscaped(Player player, Location hookLoc) {
        if (player == null) return;
        player.playSound(player.getLocation(), Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 0.9f, 0.68f);
        if (hookLoc != null) {
            player.playSound(hookLoc, Sound.ENTITY_FISH_SWIM, 0.7f, 0.8f);
        }
    }

    public static void playTooEarly(Player player) {
        if (player == null) return;
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.65f, 0.8f);
    }

    /** Fanfare bertingkat sesuai WeightTier saat ikan berhasil ditangkap! */
    public static void playCatchFanfare(Plugin plugin, Player player, WeightTier tier) {
        if (player == null) return;
        Location loc = player.getLocation();
        switch (tier) {
            case YOUNG, COMMON -> {
                player.playSound(loc, Sound.ENTITY_PLAYER_SPLASH, 0.55f, 1.25f);
                player.playSound(loc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.25f);
            }
            case TROPHY -> {
                player.playSound(loc, Sound.ENTITY_DOLPHIN_SPLASH, 0.65f, 1.15f);
                playArpeggio(plugin, player, new float[]{1.0f, 1.26f, 1.50f}, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.9f);
            }
            case UNIQUE -> {
                player.playSound(loc, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.85f, 1.05f);
                playArpeggio(plugin, player, new float[]{1.0f, 1.26f, 1.50f, 2.0f}, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f);
            }
        }
    }

    private static void playArpeggio(Plugin plugin, Player player, float[] pitches, Sound sound, float vol) {
        for (int i = 0; i < pitches.length; i++) {
            float pitch = pitches[i];
            long delay = i * 3L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    player.playSound(player.getLocation(), sound, vol, pitch);
                }
            }, delay);
        }
    }
}
