package dev.sirbepy.mc.minibosses.sentinel.attack;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.kit.AttackKit;
import dev.sirbepy.mc.minibosses.rig.RigMath;
import org.bukkit.Location;

/** The parts of the Sentinel's attack kit that read its own tuning and rig anchors; the rest is {@link AttackKit}. */
final class SentinelKit {

    private SentinelKit() {
    }

    /** The boss's own attack damage (already scaled for group size at summon), the base every multiple applies to. */
    static double baseDamage(FightContext ctx) {
        return AttackKit.baseDamage(ctx, SentinelTuning.FALLBACK_BASE_DAMAGE);
    }

    /**
     * Where the fist lands in the slam pose, on the ground. The model's own anchor when there is
     * one, so the circle is exactly where the fist is drawn; a fixed reach in front of the boss otherwise.
     */
    static Location slamPoint(FightContext ctx) {
        Location feet = AttackKit.feet(ctx);
        Location fist = AttackKit.body(ctx)
                .map(b -> RigMath.anchor(b.rig().definition(), ctx.tier(), "slam_hit", "slam_fist", feet))
                .orElseGet(() -> AttackKit.inFront(feet, SentinelTuning.SLAM_FALLBACK_REACH * RigMath.tierSize(ctx.tier())));
        return AttackKit.ground(ctx, fist.getX(), fist.getZ(), feet.getY());
    }
}
