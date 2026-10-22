package dev.sirbepy.mc.minibosses.relic;

import dev.sirbepy.mc.minibosses.engine.FightEntities;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.List;

/**
 * What a relic's burst may do to the monsters around its wearer: which of them it may touch, and the
 * shove that throws them off. Shared by the actives that clear space around the caster.
 */
public final class RelicBlast {

    // The PDC key every Guardian fight class stamps on its boss (MinibossesPlugin's namespace).
    private static final NamespacedKey GUARDIAN_KEY = new NamespacedKey("minibosses", "guardian");

    private RelicBlast() {
    }

    /**
     * The hostile mobs within {@code radius} of {@code origin} (round, not boxy) that a relic may affect:
     * never a Guardian, a fight entity or a vanilla boss, and never a player.
     */
    public static List<LivingEntity> hostilesAround(Location origin, double radius) {
        return origin.getWorld().getNearbyEntities(origin, radius, radius, radius).stream()
                .filter(entity -> entity.getLocation().distanceSquared(origin) <= radius * radius)
                .filter(entity -> entity instanceof Enemy && entity instanceof LivingEntity)
                .map(entity -> (LivingEntity) entity)
                .filter(mob -> !isBoss(mob))
                .toList();
    }

    /** Guardians, their fight entities and vanilla bosses: a relic earned from a boss must not interrupt that same boss's wind-ups or drag it off its arena. */
    public static boolean isBoss(Entity mob) {
        return mob instanceof Boss
                || mob.getPersistentDataContainer().has(GUARDIAN_KEY, PersistentDataType.STRING)
                || mob.getScoreboardTags().contains(FightEntities.TAG);
    }

    /** Throws {@code mob} away from {@code origin} along the ground, with a little lift. */
    public static void shove(LivingEntity mob, Location origin, double strength, double lift) {
        Vector away = mob.getLocation().toVector().subtract(origin.toVector()).setY(0);
        // A mob exactly on the caster has no "away"; any direction beats none.
        Vector push = away.lengthSquared() < 1.0E-6 ? new Vector(1, 0, 0) : away.normalize();
        mob.setVelocity(push.multiply(strength).setY(lift));
    }
}
