package id.gukgukcraft.ggfish.engine.visual;

import id.gukgukcraft.ggfish.config.model.Enums.DepthLayer;
import id.gukgukcraft.ggfish.engine.minigame.FishingSession;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Menggerakkan fisika bobber ({@link FishHook} velocity), partikel air, dan audio cues
 * secara ringan (native Purpur 1.21.11).
 */
public final class BobberAnimator {

    private BobberAnimator() {}

    public static void playSplashdown(Player player, FishHook hook, DepthLayer depthLayer) {
        Location loc = hook.getLocation();
        World world = loc.getWorld();
        if (world == null) return;

        world.spawnParticle(Particle.SPLASH, loc.clone().add(0, 0.1, 0), 10, 0.25, 0.1, 0.25, 0.05);
        world.spawnParticle(Particle.FISHING, loc.clone().add(0, 0.1, 0), 8, 0.2, 0.05, 0.2, 0.03);
        if (depthLayer != DepthLayer.SHALLOW) {
            world.spawnParticle(Particle.BUBBLE_POP, loc.clone().add(0, 0.05, 0), 6, 0.2, 0.1, 0.2, 0.02);
        }
        FishingSoundEngine.playSplashdown(player, loc);
    }

    /**
     * Jejak riak air lurus mendekati bobber (gaya ikan berenang vanilla Minecraft)
     * selama ~2.2 detik sebelum gigitan.
     */
    public static void playPreBiteRipple(Player player, FishHook hook, double angle, int ticksRemaining, int totalApproachTicks) {
        Location loc = hook.getLocation();
        World world = loc.getWorld();
        if (world == null) return;

        double progress = 1.0 - Math.max(0.0, Math.min(1.0, (double) ticksRemaining / Math.max(1, totalApproachTicks)));
        double dist = 3.6 * (1.0 - progress); // bergerak mulus dari 3.6 blok -> 0.0 blok
        double wobble = Math.sin(progress * Math.PI * 5.0) * 0.14 * (1.0 - progress);
        double dx = Math.cos(angle) * dist - Math.sin(angle) * wobble;
        double dz = Math.sin(angle) * dist + Math.cos(angle) * wobble;

        Location trail = loc.clone().add(dx, 0.05, dz);
        world.spawnParticle(Particle.FISHING, trail, 4, 0.07, 0.02, 0.07, 0.02);
        world.spawnParticle(Particle.SPLASH, trail, 2, 0.05, 0.02, 0.05, 0.01);
        if (ticksRemaining % 4 == 0) {
            world.spawnParticle(Particle.BUBBLE_POP, trail, 2, 0.06, 0.02, 0.06, 0.01);
        }
        if (ticksRemaining == totalApproachTicks - 4 || ticksRemaining == totalApproachTicks / 2) {
            FishingSoundEngine.playApproachSwim(player, trail);
        }
    }

    public static void playLureRetrievePull(Player player, FishHook hook) {
        Location hookLoc = hook.getLocation();
        World world = hookLoc.getWorld();
        if (world == null) return;

        Vector toward = player.getLocation().toVector().subtract(hookLoc.toVector());
        toward.setY(0);
        if (toward.lengthSquared() > 0.01) {
            toward.normalize().multiply(0.32).setY(0.08);
            hook.setVelocity(toward);
        }
        world.spawnParticle(Particle.SPLASH, hookLoc.clone().add(0, 0.1, 0), 6, 0.15, 0.05, 0.15, 0.03);
        player.playSound(hookLoc, Sound.ENTITY_FISH_SWIM, 0.55f, 1.3f);
    }

    public static void playNibble(Player player, FishHook hook) {
        Location loc = hook.getLocation();
        World world = loc.getWorld();
        if (world == null) return;

        hook.setVelocity(new Vector(0, -0.14, 0));
        world.spawnParticle(Particle.FISHING, loc.clone().add(0, 0.1, 0), 7, 0.2, 0.05, 0.2, 0.04);
        FishingSoundEngine.playNibble(player, loc);
    }

    public static void playStrike(Player player, FishHook hook) {
        Location loc = hook.getLocation();
        World world = loc.getWorld();
        if (world == null) return;

        hook.setVelocity(new Vector(0, -0.38, 0));
        world.spawnParticle(Particle.SPLASH, loc.clone().add(0, 0.15, 0), 22, 0.35, 0.15, 0.35, 0.12);
        world.spawnParticle(Particle.FISHING, loc.clone().add(0, 0.1, 0), 14, 0.3, 0.1, 0.3, 0.08);
        FishingSoundEngine.playStrike(player, loc);
    }

    public static void playPerfectHookSet(org.bukkit.plugin.Plugin plugin, Player player, FishHook hook) {
        Location loc = hook.getLocation();
        World world = loc.getWorld();
        if (world != null) {
            world.spawnParticle(Particle.CRIT, loc.clone().add(0, 0.3, 0), 12, 0.25, 0.2, 0.25, 0.08);
        }
        FishingSoundEngine.playPerfectHookSet(plugin, player);
    }

    public static void tickFightPhysics(Player player, FishingSession session) {
        FishHook hook = session.hook();
        if (hook == null || !hook.isValid()) return;
        Location hookLoc = hook.getLocation();
        World world = hookLoc.getWorld();
        if (world == null) return;

        // Vektor dari pemain ke bobber (bidang horizontal)
        Vector away = hookLoc.toVector().subtract(player.getLocation().toVector());
        away.setY(0);
        double currentDist = away.length();
        if (currentDist < 0.05) {
            away = player.getLocation().getDirection().setY(0);
        }
        if (away.lengthSquared() < 0.001) {
            away = new Vector(1, 0, 0);
        } else {
            away.normalize();
        }
        // Vektor menyamping (kanan relatif terhadap pandangan pemain)
        Vector right = new Vector(-away.getZ(), 0, away.getX());

        Vector vel = new Vector(0, 0, 0);
        switch (session.fightPhase()) {
            case TIRED -> {
                if (session.isReeling()) {
                    vel.add(away.clone().multiply(-0.12));
                }
            }
            case RUN -> {
                vel.add(right.clone().multiply(session.swimDirection() * 0.22));
                if (currentDist < 16.0) {
                    vel.add(away.clone().multiply(0.11));
                }
                if (session.tickCount() % 2 == 0) {
                    world.spawnParticle(Particle.SPLASH, hookLoc.clone().add(0, 0.1, 0), 5, 0.2, 0.05, 0.2, 0.05);
                }
            }
            case THRASH, LAST_STAND -> {
                double jitter = (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.30;
                vel.add(right.clone().multiply(session.swimDirection() * 0.26 + jitter));
                vel.setY(session.tickCount() % 4 == 0 ? 0.14 : -0.10);
                world.spawnParticle(Particle.SPLASH, hookLoc.clone().add(0, 0.15, 0), 10, 0.3, 0.15, 0.3, 0.1);
            }
        }

        // Jaga agar bobber tidak terlalu jauh (> 22 blok) atau terlalu dekat sebelum menang
        if (currentDist > 20.0) {
            vel.add(away.clone().multiply(-0.20));
        }
        hook.setVelocity(vel);

        // Audio berlapis (Reel Ratchet dinamis, Thrash/Run splash, Overload tick)
        FishingSoundEngine.tickFightAudio(player, session, hookLoc);

        // Partikel percikan saat Tension di zona Overload
        if (session.tension() >= session.overloadThreshold() && session.tickCount() % 4 == 0) {
            world.spawnParticle(Particle.CRIT, hookLoc.clone().add(0, 0.25, 0), 4, 0.15, 0.1, 0.15, 0.05);
        }
    }

    public static void playLineSnap(Player player, Location hookLoc) {
        FishingSoundEngine.playLineSnap(player, hookLoc);
        if (hookLoc != null && hookLoc.getWorld() != null) {
            hookLoc.getWorld().spawnParticle(Particle.SMOKE, hookLoc.clone().add(0, 0.2, 0), 10, 0.2, 0.15, 0.2, 0.03);
        }
    }

    public static void playFishEscaped(Player player, Location hookLoc) {
        FishingSoundEngine.playFishEscaped(player, hookLoc);
        if (hookLoc != null && hookLoc.getWorld() != null) {
            hookLoc.getWorld().spawnParticle(Particle.BUBBLE_POP, hookLoc.clone().add(0, 0.15, 0), 8, 0.25, 0.1, 0.25, 0.04);
        }
    }
}
