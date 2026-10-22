package dev.sirbepy.mc.minibosses.tyrant;

import dev.sirbepy.mc.minibosses.relic.RelicActive;
import dev.sirbepy.mc.minibosses.relic.RelicBlast;
import dev.sirbepy.mc.minibosses.relic.RelicRanks;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * The Ashen Core's active: the wearer is wrapped in a short shield of heat. They are put out and made
 * immune to fire for a while, take a fifth less damage from everything (two fifths at rank III), and a
 * burst of fire shoves nearby hostile mobs away and sets them alight. Players are never shoved or
 * burned, and nothing in the world is ignited or changed: the fire is on the mobs and in the particles.
 *
 * <p>It is a panic button on a long cooldown, and the cooldown shortens with the rank. Fire-immune
 * mobs shrug the burn off, and a Guardian, its minions and vanilla bosses are left alone, exactly as
 * with the Heart of the Wild's pulse.
 */
public final class EmberWard implements RelicActive {

    public static final String NAME = "Ember Ward";

    /** Particles and sound for a ward; a seam so tests can run without a client-visible world. */
    public interface Visuals {
        void play(Player caster, double radius);
    }

    // Indexed by rank - 1.
    private static final int[] RADIUS = {4, 5, 6};
    private static final int[] FIRE_RESISTANCE_SECONDS = {8, 10, 12};
    /** Resistance I takes a fifth off all damage, II two fifths. */
    private static final int[] RESISTANCE_AMPLIFIER = {0, 0, 1};
    private static final int[] RESISTANCE_SECONDS = {4, 5, 6};
    private static final int[] BURN_SECONDS = {4, 5, 6};
    private static final int[] COOLDOWN_SECONDS = {60, 50, 40};
    private static final double KNOCKBACK_STRENGTH = 1.0;
    private static final double KNOCKBACK_LIFT = 0.35;

    private final Visuals visuals;

    public EmberWard(Visuals visuals) {
        this.visuals = visuals;
    }

    @Override
    public String guardianId() {
        return TyrantFight.GUARDIAN_ID;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public int cooldownSeconds(int rank) {
        return COOLDOWN_SECONDS[index(rank)];
    }

    @Override
    public void fire(Player player, int rank) {
        int i = index(rank);
        double radius = RADIUS[i];
        player.setFireTicks(0);
        player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, FIRE_RESISTANCE_SECONDS[i] * 20, 0,
                false, true, true));
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, RESISTANCE_SECONDS[i] * 20,
                RESISTANCE_AMPLIFIER[i], false, true, true));
        Location origin = player.getLocation();
        for (LivingEntity mob : RelicBlast.hostilesAround(origin, radius)) {
            RelicBlast.shove(mob, origin, KNOCKBACK_STRENGTH, KNOCKBACK_LIFT);
            mob.setFireTicks(Math.max(mob.getFireTicks(), BURN_SECONDS[i] * 20));
        }
        visuals.play(player, radius);
    }

    private static int index(int rank) {
        return Math.max(RelicRanks.MIN_RANK, Math.min(RelicRanks.MAX_RANK, rank)) - 1;
    }
}
