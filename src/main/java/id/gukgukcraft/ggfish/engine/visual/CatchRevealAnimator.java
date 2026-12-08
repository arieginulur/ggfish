package id.gukgukcraft.ggfish.engine.visual;

import id.gukgukcraft.ggfish.config.model.WeightTier;
import id.gukgukcraft.ggfish.engine.loot.RolledFish;
import id.gukgukcraft.ggfish.hook.item.ItemResolver;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Animasi Catch Reveal menggunakan {@link ItemDisplay} yang melompat membentuk busur parabola
 * dari titik bobber menuju pemain (~1.2 detik), otomatis memakai model ItemsAdder atau fallback vanilla.
 */
public final class CatchRevealAnimator {

    private static final int DURATION_TICKS = 24;

    private final Plugin plugin;
    private final ItemResolver itemResolver;
    private final Set<ItemDisplay> activeDisplays = ConcurrentHashMap.newKeySet();

    public CatchRevealAnimator(Plugin plugin, ItemResolver itemResolver) {
        this.plugin = plugin;
        this.itemResolver = itemResolver;
    }

    public void play(Player player, Location startLoc, RolledFish fish) {
        if (startLoc == null || startLoc.getWorld() == null || !player.isOnline()) return;

        World world = startLoc.getWorld();
        var model3dOpt = itemResolver.resolveCustomOnly("itemsadder", "ggfish:model_" + fish.definition().id() + "_3d");
        boolean is3d = model3dOpt.isPresent();
        ItemStack displayItem = is3d ? model3dOpt.get() : itemResolver.resolve(fish.definition().item());
        float baseScale = switch (fish.weightTier()) {
            case YOUNG -> 0.75f;
            case COMMON -> 1.0f;
            case TROPHY -> 1.3f;
            case UNIQUE -> 1.6f;
        };
        float scale = is3d ? baseScale * 1.45f : baseScale;

        ItemDisplay display = world.spawn(startLoc.clone().add(0, 0.25, 0), ItemDisplay.class, entity -> {
            entity.setItemStack(displayItem);
            if (is3d) {
                entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                entity.setBillboard(Display.Billboard.FIXED);
            } else {
                entity.setBillboard(Display.Billboard.CENTER);
            }
            entity.setTeleportDuration(2);
            entity.setPersistent(false);
            entity.setGravity(false);
            entity.setTransformation(new Transformation(
                new Vector3f(0f, 0f, 0f),
                new AxisAngle4f(),
                new Vector3f(scale, scale, scale),
                new AxisAngle4f()
            ));
        });
        activeDisplays.add(display);

        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 0.8f, 1.2f);
        if (fish.weightTier().isTrophyEligible()) {
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f,
                fish.weightTier() == WeightTier.UNIQUE ? 1.25f : 1.0f);
        }

        Location origin = startLoc.clone().add(0, 0.25, 0);
        new BukkitRunnable() {
            int tick = 0;

            @Override
            public void run() {
                tick++;
                if (tick > DURATION_TICKS || !display.isValid() || !player.isOnline()
                    || !player.getWorld().equals(world)) {
                    cleanup(display);
                    cancel();
                    return;
                }

                double t = (double) tick / DURATION_TICKS;
                Location target = player.getEyeLocation()
                    .add(player.getLocation().getDirection().multiply(1.4))
                    .add(0, -0.3, 0);

                double x = origin.getX() + (target.getX() - origin.getX()) * t;
                double z = origin.getZ() + (target.getZ() - origin.getZ()) * t;
                double arcHeight = 1.8 * 4.0 * t * (1.0 - t); // puncak parabola +1.8 blok
                double y = origin.getY() + (target.getY() - origin.getY()) * t + arcHeight;

                float yaw = is3d
                    ? (float) Math.toDegrees(Math.atan2(-(target.getX() - origin.getX()), target.getZ() - origin.getZ()))
                    : 0f;
                Location next = new Location(world, x, y, z, yaw, 0f);
                display.teleport(next);

                if (tick % 3 == 0) {
                    world.spawnParticle(Particle.SPLASH, next, 3, 0.1, 0.1, 0.1, 0.02);
                    if (fish.weightTier() == WeightTier.UNIQUE) {
                        world.spawnParticle(Particle.TOTEM_OF_UNDYING, next, 4, 0.15, 0.15, 0.15, 0.05);
                    } else if (fish.weightTier() == WeightTier.TROPHY) {
                        world.spawnParticle(Particle.END_ROD, next, 2, 0.1, 0.1, 0.1, 0.01);
                    }
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void cleanup(ItemDisplay display) {
        activeDisplays.remove(display);
        if (display.isValid()) {
            display.remove();
        }
    }

    public void cleanupAll() {
        for (ItemDisplay display : activeDisplays) {
            if (display.isValid()) {
                display.remove();
            }
        }
        activeDisplays.clear();
    }
}
