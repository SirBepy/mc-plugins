package dev.sirbepy.mc.minibosses.sovereign;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** The Void Step's look and sound: the void swallows the wearer where they stood, a trail of motes runs to where they arrive, and the void opens again there. */
public final class VoidStepVisuals implements VoidStep.Visuals {

    private static final double TRAIL_SPACING = 0.5;
    private static final double BODY_HEIGHT = 1.0;
    private static final int BURST_PARTICLES = 40;

    @Override
    public void play(Player caster, Location from, Location to) {
        World world = to.getWorld();
        world.playSound(from, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.8f);
        world.playSound(to, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.2f);
        world.spawnParticle(Particle.PORTAL, from.getX(), from.getY() + BODY_HEIGHT, from.getZ(), BURST_PARTICLES, 0.4, 0.8, 0.4, 0.3);
        world.spawnParticle(Particle.REVERSE_PORTAL, to.getX(), to.getY() + BODY_HEIGHT, to.getZ(), BURST_PARTICLES, 0.4, 0.8, 0.4, 0.1);
        double length = from.distance(to);
        for (double along = 0; along <= length; along += TRAIL_SPACING) {
            double t = length < 1.0e-6 ? 0 : along / length;
            world.spawnParticle(Particle.END_ROD, from.getX() + (to.getX() - from.getX()) * t,
                    from.getY() + BODY_HEIGHT + (to.getY() - from.getY()) * t, from.getZ() + (to.getZ() - from.getZ()) * t,
                    1, 0.05, 0.1, 0.05, 0.0);
        }
    }
}
