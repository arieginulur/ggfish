package id.gukgukcraft.ggfish.engine.event;

import id.gukgukcraft.ggfish.GGFish;
import id.gukgukcraft.ggfish.config.model.EventDefinition;
import id.gukgukcraft.ggfish.config.model.FishDefinition;
import id.gukgukcraft.ggfish.mechanics.rig.GGFishKeys;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Visualizer pusaran air raksasa (Hunt Vortex) untuk Rare Hunt Event seperti Megalodon Hunt:
 * <ul>
 *     <li>Partikel pusaran air spiral &amp; cincin batas radius di permukaan laut</li>
 *     <li>1 {@link ItemDisplay} siluet Megalodon berskala 2.4x yang berenang memutar di permukaan (0 lag AI mob!)</li>
 *     <li>Otomatis dibersihkan saat event selesai, ikan tertangkap, atau plugin dimatikan</li>
 * </ul>
 */
public final class HuntVortexVisualizer {

    private static final class VortexState {
        final String eventId;
        final Location center;
        final double radius;
        final ItemStack displayStack;
        final boolean is3dModel;
        ItemDisplay circlingDisplay;
        double angleRad;
        int tickStep;

        VortexState(String eventId, Location center, double radius, ItemStack displayStack, boolean is3dModel) {
            this.eventId = eventId;
            this.center = center.clone();
            this.radius = radius;
            this.displayStack = displayStack;
            this.is3dModel = is3dModel;
        }
    }

    private final GGFish plugin;
    private final NamespacedKey vortexTagKey;
    private final Map<String, VortexState> activeVortices = new ConcurrentHashMap<>();

    public HuntVortexVisualizer(GGFish plugin) {
        this.plugin = plugin;
        this.vortexTagKey = GGFishKeys.key("vortex_event_id");
    }

    public void startVortex(EventDefinition def, Location center) {
        stopVortex(def.id());
        if (center == null || center.getWorld() == null) return;

        purgeTaggedDisplaysNear(center, def.id(), def.huntRadius() + 16.0);
        ResolvedDisplay resolved = resolveEventDisplay(def);
        VortexState state = new VortexState(def.id(), center, def.huntRadius(), resolved.stack(), resolved.is3dModel());
        spawnCirclingDisplay(state);
        activeVortices.put(def.id(), state);
    }

    public void stopVortex(String eventId) {
        VortexState state = activeVortices.remove(eventId);
        if (state != null) {
            if (state.circlingDisplay != null && !state.circlingDisplay.isDead()) {
                state.circlingDisplay.remove();
            }
            purgeTaggedDisplaysNear(state.center, eventId, state.radius + 16.0);
        }
    }

    public void stopAll() {
        for (VortexState state : activeVortices.values()) {
            if (state.circlingDisplay != null && !state.circlingDisplay.isDead()) {
                state.circlingDisplay.remove();
            }
            purgeTaggedDisplaysNear(state.center, state.eventId, state.radius + 16.0);
        }
        activeVortices.clear();
    }

    /** Dipanggil setiap 4 tick (5x/detik) di Main Thread untuk animasi pusaran & siluet berputar mulus. */
    public void tick() {
        if (activeVortices.isEmpty()) return;

        for (VortexState state : activeVortices.values()) {
            World world = state.center.getWorld();
            if (world == null || !world.isChunkLoaded(state.center.getBlockX() >> 4, state.center.getBlockZ() >> 4)) {
                continue;
            }

            state.tickStep++;
            state.angleRad = (state.angleRad + 0.14) % (Math.PI * 2.0);
            double orbitR = Math.max(2.5, Math.min(8.5, state.radius * 0.42));

            // 1. Gerakkan ItemDisplay 3D Megalodon (atau siluet 2D) memutar mulus di permukaan air
            double sx = state.center.getX() + Math.cos(state.angleRad) * orbitR;
            double sz = state.center.getZ() + Math.sin(state.angleRad) * orbitR;
            double baseOffsetY = state.is3dModel ? -0.15 : 0.25;
            double bobY = state.center.getY() + baseOffsetY + Math.sin(state.angleRad * 2.0) * 0.22;
            // ItemDisplay 3D sudah membalik sumbu Z 180° dari item model -> yaw = deg(angleRad) agar berenang kepala duluan!
            float yaw = state.is3dModel
                ? (float) Math.toDegrees(state.angleRad)
                : (float) Math.toDegrees(state.angleRad + Math.PI / 2.0);

            if (state.circlingDisplay == null || state.circlingDisplay.isDead() || !state.circlingDisplay.isValid()) {
                spawnCirclingDisplay(state);
            }
            if (state.circlingDisplay != null && state.circlingDisplay.isValid()) {
                state.circlingDisplay.teleport(new Location(world, sx, bobY, sz, yaw, 0f));
            }

            // Jejak cipratan di belakang siluet Megalodon
            Location finWake = new Location(world, sx, state.center.getY() + 0.15, sz);
            world.spawnParticle(Particle.SPLASH, finWake, 10, 0.45, 0.12, 0.45, 0.08);
            world.spawnParticle(Particle.BUBBLE_POP, finWake, 5, 0.35, 0.08, 0.35, 0.03);

            // 2. Pusaran spiral di tengah & cincin luar batas huntRadius (agar pemain tahu persis area lempar!)
            for (int arm = 0; arm < 3; arm++) {
                double a = state.angleRad + arm * (Math.PI * 2.0 / 3.0);
                double innerR = 1.8 + ((state.tickStep + arm * 3) % 6) * 0.65;
                Location pInner = new Location(world,
                    state.center.getX() + Math.cos(a) * innerR,
                    state.center.getY() + 0.12,
                    state.center.getZ() + Math.sin(a) * innerR);
                world.spawnParticle(Particle.FISHING, pInner, 4, 0.25, 0.06, 0.25, 0.04);
                world.spawnParticle(Particle.SPLASH, pInner, 3, 0.2, 0.08, 0.2, 0.04);
            }

            // Cincin batas radius luar (12 titik berputar halus)
            if (state.tickStep % 2 == 0) {
                int ringPoints = 12;
                for (int i = 0; i < ringPoints; i++) {
                    double ra = state.angleRad * 0.5 + (i * Math.PI * 2.0 / ringPoints);
                    Location pRing = new Location(world,
                        state.center.getX() + Math.cos(ra) * state.radius,
                        state.center.getY() + 0.12,
                        state.center.getZ() + Math.sin(ra) * state.radius);
                    world.spawnParticle(Particle.SPLASH, pRing, 3, 0.25, 0.05, 0.25, 0.03);
                    if (i % 3 == 0) {
                        world.spawnParticle(Particle.CLOUD, pRing.clone().add(0, 0.15, 0), 1, 0.2, 0.05, 0.2, 0.01);
                    }
                }
            }

            // Kabut air pusat + suara ombak dalam periodik setiap ~3 detik
            if (state.tickStep % 15 == 0) {
                world.spawnParticle(Particle.CLOUD, state.center.clone().add(0, 0.4, 0), 4, 1.2, 0.25, 1.2, 0.02);
                world.playSound(state.center, Sound.ENTITY_DOLPHIN_SPLASH, 1.4f, 0.65f);
            }
        }
    }

    private void spawnCirclingDisplay(VortexState state) {
        World world = state.center.getWorld();
        if (world == null || !world.isChunkLoaded(state.center.getBlockX() >> 4, state.center.getBlockZ() >> 4)) {
            return;
        }
        purgeTaggedDisplaysNear(state.center, state.eventId, state.radius + 16.0);
        float scale = state.is3dModel ? 3.6f : 2.4f;
        ItemDisplay display = world.spawn(state.center.clone().add(0, 0.3, 0), ItemDisplay.class, d -> {
            d.setItemStack(state.displayStack);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setBillboard(Display.Billboard.FIXED);
            d.setPersistent(false);
            d.setInvulnerable(true);
            d.setViewRange(3.0f); // terlihat jauh dari perahu (80+ blok!)
            d.setTeleportDuration(4); // interpolasi mulus antar tick 4-tick
            d.getPersistentDataContainer().set(vortexTagKey, PersistentDataType.STRING, state.eventId);
            d.setTransformation(new Transformation(
                new Vector3f(0f, 0f, 0f),
                new AxisAngle4f(0f, 0f, 1f, 0f),
                new Vector3f(scale, scale, scale),
                new AxisAngle4f(0f, 0f, 1f, 0f)
            ));
        });
        state.circlingDisplay = display;
    }

    /** Membersihkan segala entity ItemDisplay sisa pusaran di chunk termuat agar tidak pernah ada hiu duplikat/hantu. */
    private void purgeTaggedDisplaysNear(Location center, String eventId, double radius) {
        if (center == null || center.getWorld() == null) return;
        World w = center.getWorld();
        if (!w.isChunkLoaded(center.getBlockX() >> 4, center.getBlockZ() >> 4)) return;
        for (Entity entity : w.getNearbyEntities(center, radius, 16.0, radius, e -> e instanceof ItemDisplay)) {
            String tag = entity.getPersistentDataContainer().get(vortexTagKey, PersistentDataType.STRING);
            if (eventId.equals(tag)) {
                entity.remove();
            }
        }
    }

    private record ResolvedDisplay(ItemStack stack, boolean is3dModel) {}

    private ResolvedDisplay resolveEventDisplay(EventDefinition def) {
        for (String fishId : def.unlockFishIds()) {
            // Prioritas 1: Model 3D khusus (mis. itemsadder:ggfish:model_megalodon_3d)
            var model3d = plugin.getHookManager().items().resolveCustomOnly("itemsadder", "ggfish:model_" + fishId + "_3d");
            if (model3d.isPresent()) {
                return new ResolvedDisplay(model3d.get(), true);
            }
            // Fallback: ikon 2D spesies
            FishDefinition fish = plugin.getConfigManager().registry().fishById(fishId).orElse(null);
            if (fish != null) {
                return new ResolvedDisplay(plugin.getHookManager().items().resolve(fish.item()), false);
            }
        }
        return new ResolvedDisplay(new ItemStack(Material.SALMON), false);
    }
}
