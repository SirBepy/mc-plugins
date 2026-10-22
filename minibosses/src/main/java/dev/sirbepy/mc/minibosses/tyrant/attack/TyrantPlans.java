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
 * whose pools, gaps and warning times differ by tier, so Heroic and Mythic add patterns and not only
 * health. The attacks hold no per-fight state, so one set of instances serves every plan.
 *
 * <p>Every attack is one class in this package implementing {@link BossAttack}, held in a constant
 * below and weighed into the pools of the phases it belongs to; the per-tier numbers are in
 * {@link TyrantTuning}. A phase pool with a single entry repeats that attack (see {@link PhasePlan#pick}),
 * and the boss walks and engages between attacks for as long as the phase's gap.
 */
public final class TyrantPlans {

    private static final CinderCleave CLEAVE = new CinderCleave();
    private static final FlameBarrage BARRAGE = new FlameBarrage();
    private static final InfernalPillars PILLARS = new InfernalPillars();
    private static final CleaveStompCombo COMBO = new CleaveStompCombo(CLEAVE, PILLARS);
    private static final AshenSummons SUMMONS = new AshenSummons();
    private static final FurnaceOverload OVERLOAD = new FurnaceOverload();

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

    /** 100 to 70 percent: the sword and the gauntlet, and from Heroic the first minions. */
    private static List<Entry> smouldering(Tier tier) {
        List<Entry> pool = new ArrayList<>();
        pool.add(new Entry(CLEAVE, TyrantTuning.CORE_WEIGHT));
        pool.add(new Entry(BARRAGE, TyrantTuning.CORE_WEIGHT));
        addSummons(pool, tier, 0);
        return pool;
    }

    /** 70 to 35 percent: pillars join in, and from Heroic the cleave can chain into a stomp. */
    private static List<Entry> blazing(Tier tier) {
        List<Entry> pool = new ArrayList<>();
        pool.add(new Entry(CLEAVE, TyrantTuning.CORE_WEIGHT));
        pool.add(new Entry(BARRAGE, TyrantTuning.CORE_WEIGHT));
        pool.add(new Entry(PILLARS, TyrantTuning.CORE_WEIGHT));
        if (tier != Tier.NORMAL) {
            pool.add(new Entry(COMBO, TyrantTuning.COMBO_WEIGHT_BLAZING));
        }
        addSummons(pool, tier, 1);
        return pool;
    }

    /**
     * Below 35 percent: the same pool with pillars and combos weighted up, minions at every tier, and the
     * shorter gaps of {@link TyrantTuning#gapTicks}. Furnace Overload is cast in this phase only.
     */
    private static List<Entry> overloaded(Tier tier) {
        List<Entry> pool = new ArrayList<>();
        pool.add(new Entry(CLEAVE, TyrantTuning.CORE_WEIGHT));
        pool.add(new Entry(BARRAGE, TyrantTuning.CORE_WEIGHT));
        pool.add(new Entry(PILLARS, TyrantTuning.PILLAR_WEIGHT_OVERLOADED));
        if (tier != Tier.NORMAL) {
            pool.add(new Entry(COMBO, TyrantTuning.COMBO_WEIGHT_OVERLOADED));
        }
        pool.add(new Entry(OVERLOAD, TyrantTuning.overloadWeight(tier)));
        addSummons(pool, tier, 2);
        return pool;
    }

    private static void addSummons(List<Entry> pool, Tier tier, int phase) {
        int weight = TyrantTuning.summonWeight(tier, phase);
        if (weight > 0) {
            pool.add(new Entry(SUMMONS, weight));
        }
    }

    private static void stagger(FightContext ctx) {
        ctx.animator().play("stagger", 20);
        ctx.effects().sound(ctx.boss().getLocation(), Sound.ENTITY_GENERIC_EXTINGUISH_FIRE, 2.0f, 0.5f);
    }
}
