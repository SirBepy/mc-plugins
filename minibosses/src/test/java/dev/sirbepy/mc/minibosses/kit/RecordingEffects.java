package dev.sirbepy.mc.minibosses.kit;

import dev.sirbepy.mc.minibosses.engine.FightEffects;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What a fight drew and played, with positions, for tests that must not reach MockBukkit's
 * unimplemented particle, damage and pathfinder calls. Damage lowers health directly and holding the
 * body only records who is held.
 */
public final class RecordingEffects implements FightEffects {

    public record Dust(double x, double y, double z, Color color) {
    }

    public record Mote(Particle particle, double x, double y, double z) {
    }

    public final List<Dust> dust = new ArrayList<>();
    public final List<Mote> particles = new ArrayList<>();
    public final List<Sound> sounds = new ArrayList<>();
    /** Bosses whose AI is held off right now. */
    public final Set<UUID> held = new HashSet<>();
    /** Bosses the engine asked to keep from despawning when nobody is near. */
    public final Set<UUID> kept = new HashSet<>();

    @Override
    public void dust(World world, double x, double y, double z, Color color, float size) {
        dust.add(new Dust(x, y, z, color));
    }

    @Override
    public void sound(Location at, Sound sound, float volume, float pitch) {
        sounds.add(sound);
    }

    @Override
    public void particle(World world, Particle particle, double x, double y, double z, int count, double spread) {
        particles.add(new Mote(particle, x, y, z));
    }

    @Override
    public void hurt(Player target, double amount, DamageSource source) {
        target.setHealth(Math.max(0.0, target.getHealth() - amount));
    }

    @Override
    public void hold(Mob boss, boolean isHeld) {
        if (isHeld) {
            held.add(boss.getUniqueId());
        } else {
            held.remove(boss.getUniqueId());
        }
    }

    @Override
    public void keepLoaded(LivingEntity boss) {
        kept.add(boss.getUniqueId());
    }

    public boolean drew(Particle particle) {
        return particles.stream().anyMatch(mote -> mote.particle() == particle);
    }

    public void clear() {
        dust.clear();
        particles.clear();
        sounds.clear();
    }
}
