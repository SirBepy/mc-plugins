package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.BossAttack;
import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.PhasePlan;
import dev.sirbepy.mc.minibosses.engine.PhasePlan.Entry;
import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Sound;

import java.util.ArrayList;
import java.util.List;

/**
 * The Void Sovereign's phase plans, one per tier: three phases (health 100 to 70 to 35 to 0 percent)
 * whose pools and gaps differ by tier, so Heroic and Mythic add patterns and not only health. The
 * attacks hold no per-fight state, so one set of instances serves every plan.
 *
 * <p>Every attack is one class in this package implementing {@link BossAttack}, held in a constant
 * below and weighed into the pools of the phases it belongs to; the per-tier numbers are in
 * {@link SovereignTuning}. A phase pool with a single entry repeats that attack (see
 * {@link PhasePlan#pick}), and the boss walks and engages between attacks for as long as the phase's gap.
 *
 * <p>Still to come, each as one class in this package, a constant here and a weight in the pools below
 * (the rig file {@code rigs/void_sovereign.json} already has the poses and anchors):
 * <ul>
 *   <li>Gravity Well: pose {@code well} (arms spread, body risen, core and orbs swollen), anchors
 *       {@code core} and {@code orb_r}/{@code orb_l}; joins the pool of the second phase, uses
 *       {@code SovereignKit.pull} for every displacement and {@link VoidPatches} for what it leaves.</li>
 *   <li>False Sovereigns: pose {@code decoy} (arms folded, core dimmed), anchor {@code crown}; spawns
 *       its decoys through {@code ctx.entities().spawnForAttack}, places them with
 *       {@code SovereignKit.landing} and joins the pool of the second phase.</li>
 *   <li>Dimensional Fracture: poses {@code fracture_windup} then {@code fracture_hit}, anchors
 *       {@code core} and {@code crown}; the third phase only, with a cooldown, as Furnace Overload is
 *       the Tyrant's.</li>
 *   <li>Scripted blink: pose {@code blink}, {@code SovereignKit.blink}, which also lets the one
 *       teleport through that the fight's listener otherwise cancels; called from inside an attack
 *       (a decoy swap, the Fracture) and not a pool entry of its own.</li>
 * </ul>
 */
public final class SovereignPlans {

    private static final VoidMark MARK = new VoidMark();
    private static final RiftCollapse COLLAPSE = new RiftCollapse();
    private static final MarkCollapseCombo COMBO = new MarkCollapseCombo(MARK, COLLAPSE);

    private SovereignPlans() {
    }

    public static PhasePlan forTier(Tier tier) {
        return new PhasePlan(List.of(
                new PhasePlan.Phase("veiled", SovereignTuning.gapTicks(tier, 0), veiled(tier)),
                new PhasePlan.Phase("unmoored", SovereignTuning.gapTicks(tier, 1), unmoored(tier),
                        SovereignPlans::stagger),
                new PhasePlan.Phase("collapsing", SovereignTuning.gapTicks(tier, 2), collapsing(tier),
                        SovereignPlans::stagger)));
    }

    /** 100 to 70 percent: the mark, and from Heroic the first rifts. */
    private static List<Entry> veiled(Tier tier) {
        List<Entry> pool = new ArrayList<>();
        pool.add(new Entry(MARK, SovereignTuning.CORE_WEIGHT));
        if (tier != Tier.NORMAL) {
            pool.add(new Entry(COLLAPSE, SovereignTuning.CORE_WEIGHT));
        }
        return pool;
    }

    /** 70 to 35 percent: both attacks, and from Heroic the mark can chain into a collapse. */
    private static List<Entry> unmoored(Tier tier) {
        List<Entry> pool = new ArrayList<>();
        pool.add(new Entry(MARK, SovereignTuning.CORE_WEIGHT));
        pool.add(new Entry(COLLAPSE, SovereignTuning.CORE_WEIGHT));
        if (tier != Tier.NORMAL) {
            pool.add(new Entry(COMBO, SovereignTuning.COMBO_WEIGHT_UNMOORED));
        }
        return pool;
    }

    /** Below 35 percent: the same pool with the combo weighed up, and the shorter gaps of {@link SovereignTuning#gapTicks}. */
    private static List<Entry> collapsing(Tier tier) {
        List<Entry> pool = new ArrayList<>();
        pool.add(new Entry(MARK, SovereignTuning.CORE_WEIGHT));
        pool.add(new Entry(COLLAPSE, SovereignTuning.CORE_WEIGHT));
        if (tier != Tier.NORMAL) {
            pool.add(new Entry(COMBO, SovereignTuning.COMBO_WEIGHT_COLLAPSING));
        }
        return pool;
    }

    private static void stagger(FightContext ctx) {
        ctx.animator().play("stagger", 20);
        ctx.effects().sound(ctx.boss().getLocation(), Sound.ENTITY_ENDERMAN_DEATH, 2.0f, 0.5f);
    }
}
