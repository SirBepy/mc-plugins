package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.BossAttack;
import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.kit.Runs;

/**
 * A Void Mark that, once its marks have detonated, may turn straight into a Rift Collapse. It is one
 * attack as far as the brain is concerned: the body stays held through both and the gap before the next
 * attack starts only after the chain. The chain is a weighted coin flip, so a player cannot count on
 * the collapse either coming or not.
 */
public final class MarkCollapseCombo implements BossAttack {

    public static final String ID = "mark_collapse_combo";

    private final VoidMark mark;
    private final RiftCollapse collapse;

    public MarkCollapseCombo(VoidMark mark, RiftCollapse collapse) {
        this.mark = mark;
        this.collapse = collapse;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public RunningAttack start(FightContext ctx) {
        return Runs.held(ctx, c -> Runs.then(mark.begin(c),
                () -> c.rng().nextDouble() < SovereignTuning.COMBO_CHAIN_CHANCE ? collapse.begin(c) : null));
    }
}
