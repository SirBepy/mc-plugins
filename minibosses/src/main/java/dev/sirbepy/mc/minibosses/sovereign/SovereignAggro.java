package dev.sirbepy.mc.minibosses.sovereign;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.FightTicker;
import dev.sirbepy.mc.minibosses.kit.AttackKit;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

/**
 * Keeps the Sovereign turned on a fighter. An Enderman only picks a target when a player stares at it,
 * and the fight ignores staring, so without this it would stand idle until someone hit it. Every
 * {@link #RETARGET_TICKS} it takes the nearest fighter whenever its target is not a player still in the fight.
 */
final class SovereignAggro implements FightTicker {

    static final int RETARGET_TICKS = 20;

    private final FightContext ctx;
    private int age;

    SovereignAggro(FightContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public boolean tick() {
        if (++age % RETARGET_TICKS != 0 || !(ctx.boss() instanceof Mob mob)) {
            return false;
        }
        if (!(mob.getTarget() instanceof Player target && ctx.isEligible(target))) {
            AttackKit.nearestFighter(ctx).ifPresent(mob::setTarget);
        }
        return false;
    }
}
