package dev.sirbepy.mc.minibosses.tyrant.attack;

import dev.sirbepy.mc.minibosses.engine.BossAttack;
import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.PhasePlan;
import dev.sirbepy.mc.minibosses.engine.PhasePlan.Entry;
import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Sound;

import java.util.ArrayList;
import java.util.List;

/**
 * The Ashen Tyrant's phase plans, one per tier: three phases (health 100 to 70 to 35 to 0 percent)
 * whose gaps differ by tier, and whose pools are meant to differ too. The attacks hold no per-fight
 * state, so one set of instances serves every plan.
 *
 * <p>Every attack is one class in this package implementing {@link BossAttack}, held in a constant
 * below and weighed into the pools of the phases it belongs to. The rig already carries a pose for each
 * of the Tyrant's other moves (barrage_windup and barrage_hit, stomp_windup and stomp_hit, summon,
 * overload) and an anchor for where each starts (palm, stomp_foot, furnace, eyes), so a new attack
 * adds its class, one constant, and its entries in {@link #smouldering}, {@link #blazing} and
 * {@link #overloaded}; the per-tier numbers go in {@link TyrantTuning}. A phase pool with a single
 * entry repeats that attack (see {@link PhasePlan#pick}), and the boss walks and engages between
 * attacks for as long as the phase's gap.
 */
public final class TyrantPlans {

    private static final CinderCleave CLEAVE = new CinderCleave();

    private TyrantPlans() {
    }

    public static PhasePlan forTier(Tier tier) {
        return new PhasePlan(List.of(
                new PhasePlan.Phase("smouldering", TyrantTuning.gapTicks(tier, 0), smouldering(tier)),
                new PhasePlan.Phase("blazing", TyrantTuning.gapTicks(tier, 1), blazing(tier),
                        TyrantPlans::stagger),
                new PhasePlan.Phase("overloaded", TyrantTuning.gapTicks(tier, 2), overloaded(tier),
                        TyrantPlans::stagger)));
    }

    /** 100 to 70 percent. */
    private static List<Entry> smouldering(Tier tier) {
        List<Entry> pool = new ArrayList<>();
        pool.add(new Entry(CLEAVE, 3));
        return pool;
    }

    /** 70 to 35 percent. */
    private static List<Entry> blazing(Tier tier) {
        List<Entry> pool = new ArrayList<>();
        pool.add(new Entry(CLEAVE, 3));
        return pool;
    }

    /** Below 35 percent. */
    private static List<Entry> overloaded(Tier tier) {
        List<Entry> pool = new ArrayList<>();
        pool.add(new Entry(CLEAVE, 3));
        return pool;
    }

    private static void stagger(FightContext ctx) {
        ctx.animator().play("stagger", 20);
        ctx.effects().sound(ctx.boss().getLocation(), Sound.ENTITY_GENERIC_EXTINGUISH_FIRE, 2.0f, 0.5f);
    }
}
