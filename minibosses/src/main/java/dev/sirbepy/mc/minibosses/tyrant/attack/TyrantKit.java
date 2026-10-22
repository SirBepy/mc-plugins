package dev.sirbepy.mc.minibosses.tyrant.attack;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.kit.AttackKit;

/** The part of the Tyrant's attack kit that reads its own tuning; the rest is {@link AttackKit}. */
final class TyrantKit {

    private TyrantKit() {
    }

    /** The boss's own attack damage (already scaled for group size at summon), the base every multiple applies to. */
    static double baseDamage(FightContext ctx) {
        return AttackKit.baseDamage(ctx, TyrantTuning.FALLBACK_BASE_DAMAGE);
    }
}
