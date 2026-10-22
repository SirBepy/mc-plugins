package dev.sirbepy.mc.minibosses.tyrant.attack;

import dev.sirbepy.mc.minibosses.engine.BossAttack;
import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.kit.Runs;

/**
 * A Cinder Cleave that, once it has landed, may turn straight into Infernal Pillars. It is one attack
 * as far as the brain is concerned: the body stays held through both blows and the gap before the
 * next attack starts only after the chain. The chain is a weighted coin flip, so a player cannot
 * count on the stomp either coming or not.
 */
public final class CleaveStompCombo implements BossAttack {

    public static final String ID = "cleave_stomp_combo";

    private final CinderCleave cleave;
    private final InfernalPillars pillars;

    public CleaveStompCombo(CinderCleave cleave, InfernalPillars pillars) {
        this.cleave = cleave;
        this.pillars = pillars;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public RunningAttack start(FightContext ctx) {
        return Runs.held(ctx, c -> Runs.then(cleave.begin(c),
                () -> c.rng().nextDouble() < TyrantTuning.COMBO_CHAIN_CHANCE ? pillars.begin(c) : null));
    }
}
