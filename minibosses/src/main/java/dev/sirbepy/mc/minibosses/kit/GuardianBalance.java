package dev.sirbepy.mc.minibosses.kit;

import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;

/**
 * What every Guardian takes from a player's blow, shared by the three fights so the numbers live in one
 * place. Players found the Guardians too soft (2026-12-14, ImMijo): a lone fighter with a good bow
 * could stand outside the telegraphed attacks and shoot the boss down, so arrows and tridents count
 * for less than melee, and every blow counts for a little less than before (the equivalent of more health
 * without touching the per-tier health rows each fight's scaling and tests are built on).
 */
public final class GuardianBalance {

    /** Every player blow lands at this fraction: about 43% more effective health. */
    public static final double DAMAGE_TAKEN = 0.7;
    /** A projectile (arrow, trident, firework, anything shot) lands at this fraction on top of {@link #DAMAGE_TAKEN}. */
    public static final double RANGED_DAMAGE_TAKEN = 0.5;

    private GuardianBalance() {
    }

    /** The factor a hit on a Guardian is scaled by: ranged blows count less than melee. */
    public static double factorFor(boolean ranged) {
        return ranged ? DAMAGE_TAKEN * RANGED_DAMAGE_TAKEN : DAMAGE_TAKEN;
    }

    /** Scales a damage event aimed at a Guardian; only a player's blow or shot is touched, so fire, falls, minions and the boss's own effects keep their numbers. */
    public static void apply(EntityDamageEvent event) {
        if (event instanceof EntityDamageByEntityEvent byEntity && RigBodies.playerBehind(byEntity.getDamager()) != null) {
            event.setDamage(event.getDamage() * factorFor(byEntity.getDamager() instanceof Projectile));
        }
    }
}
