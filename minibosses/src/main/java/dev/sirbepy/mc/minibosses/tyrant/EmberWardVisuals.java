package dev.sirbepy.mc.minibosses.tyrant;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/** The Ember Ward's look and sound: a ring of flame that grows from the caster out to the ward's radius, with a halo of embers around them. */
public final class EmberWardVisuals implements EmberWard.Visuals {

    private static final int RING_STEPS = 6;
    private static final int POINTS_PER_BLOCK = 2;
    private static final int HALO_FLAMES = 18;

    private final JavaPlugin plugin;

    public EmberWardVisuals(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void play(Player caster, double radius) {
        Location center = caster.getLocation().add(0, 0.2, 0);
        World world = center.getWorld();
        world.playSound(center, Sound.ITEM_FIRECHARGE_USE, 1.2f, 0.7f);
        world.playSound(center, Sound.ENTITY_BLAZE_SHOOT, 0.8f, 0.8f);
        world.spawnParticle(Particle.FLAME, center.getX(), center.getY() + 0.9, center.getZ(), HALO_FLAMES, 0.6, 0.8, 0.6, 0.02);
        // One ring per tick rather than one burst, so the ward reads as travelling outward.
        new BukkitRunnable() {
            private int step = 1;

            @Override
            public void run() {
                double ringRadius = radius * step / RING_STEPS;
                int points = (int) Math.max(8, Math.round(2 * Math.PI * ringRadius * POINTS_PER_BLOCK));
                for (int p = 0; p < points; p++) {
                    double angle = Math.PI * 2 * p / points;
                    world.spawnParticle(Particle.FLAME,
                            center.getX() + Math.cos(angle) * ringRadius, center.getY(),
                            center.getZ() + Math.sin(angle) * ringRadius, 1, 0, 0, 0, 0);
                }
                if (++step > RING_STEPS) {
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }
}
