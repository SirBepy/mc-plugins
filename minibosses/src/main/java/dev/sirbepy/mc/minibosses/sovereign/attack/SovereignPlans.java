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
 * <p>Void Shove, a close-range circle round the boss that throws fighters outward, is in every phase's pool.
 *
 * <p>The second phase adds the Gravity Well and the False Sovereigns, and the third adds the Dimensional
 * Fracture, which has a cooldown as Furnace Overload has the Tyrant's. The mark and the collapse chain into
 * a combo from Heroic on. The Sovereign's blink between attacks is not a pool entry: it is the
 * {@link SovereignBlinks} ticker the fight starts, and the attacks use the same scripted blink.
 */
public final class SovereignPlans {

    private static final VoidMark MARK = new VoidMark();
    private static final RiftCollapse COLLAPSE = new RiftCollapse();
    private static final MarkCollapseCombo COMBO = new MarkCollapseCombo(MARK, COLLAPSE);
    private static final GravityWell WELL = new GravityWell();
    private static final FalseSovereigns FALSE_SOVEREIGNS = new FalseSovereigns();
    private static final DimensionalFracture FRACTURE = new DimensionalFracture();
    private static final VoidShove SHOVE = new VoidShove();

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
        pool.add(new Entry(SHOVE, SovereignTuning.shoveWeight(tier)));
        return pool;
    }

    /** 70 to 35 percent: the wells and the false Sovereigns join, and from Heroic the mark can chain into a collapse. */
    private static List<Entry> unmoored(Tier tier) {
        List<Entry> pool = new ArrayList<>();
        pool.add(new Entry(MARK, SovereignTuning.CORE_WEIGHT));
        pool.add(new Entry(COLLAPSE, SovereignTuning.CORE_WEIGHT));
        if (tier != Tier.NORMAL) {
            pool.add(new Entry(COMBO, SovereignTuning.COMBO_WEIGHT_UNMOORED));
        }
        pool.add(new Entry(WELL, SovereignTuning.wellWeight(tier)));
        pool.add(new Entry(FALSE_SOVEREIGNS, SovereignTuning.falseSovereignsWeight(tier)));
        pool.add(new Entry(SHOVE, SovereignTuning.shoveWeight(tier)));
        return pool;
    }

    /** Below 35 percent: the same pool with the combo weighed up and the fracture added, and the shorter gaps of {@link SovereignTuning#gapTicks}. */
    private static List<Entry> collapsing(Tier tier) {
        List<Entry> pool = new ArrayList<>();
        pool.add(new Entry(MARK, SovereignTuning.CORE_WEIGHT));
        pool.add(new Entry(COLLAPSE, SovereignTuning.CORE_WEIGHT));
        if (tier != Tier.NORMAL) {
            pool.add(new Entry(COMBO, SovereignTuning.COMBO_WEIGHT_COLLAPSING));
        }
        pool.add(new Entry(WELL, SovereignTuning.wellWeight(tier)));
        pool.add(new Entry(FALSE_SOVEREIGNS, SovereignTuning.falseSovereignsWeight(tier)));
        pool.add(new Entry(FRACTURE, SovereignTuning.fractureWeight(tier)));
        pool.add(new Entry(SHOVE, SovereignTuning.shoveWeight(tier)));
        return pool;
    }

    private static void stagger(FightContext ctx) {
        ctx.animator().play("stagger", 20);
        ctx.effects().sound(ctx.boss().getLocation(), Sound.ENTITY_ENDERMAN_DEATH, 2.0f, 0.5f);
    }
}
