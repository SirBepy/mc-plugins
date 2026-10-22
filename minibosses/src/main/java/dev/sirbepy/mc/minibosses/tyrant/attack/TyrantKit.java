package dev.sirbepy.mc.minibosses.tyrant.attack;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.kit.AttackKit;
import dev.sirbepy.mc.minibosses.rig.RigMath;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The parts of the Tyrant's attack kit that read its own tuning and rig anchors; the rest is {@link AttackKit}. */
final class TyrantKit {

    private TyrantKit() {
    }

    /** The boss's own attack damage (already scaled for group size at summon), the base every multiple applies to. */
    static double baseDamage(FightContext ctx) {
        return AttackKit.baseDamage(ctx, TyrantTuning.FALLBACK_BASE_DAMAGE);
    }

    /**
     * Where {@code anchor} sits in {@code pose} for a body standing at {@code feet}, from the model's
     * own anchor; null for a boss with no model, so the caller picks its own fallback.
     */
    static Location anchor(FightContext ctx, String pose, String anchor, Location feet) {
        return AttackKit.body(ctx)
                .map(b -> RigMath.anchor(b.rig().definition(), ctx.tier(), pose, anchor, feet))
                .orElse(null);
    }

    /** {@link #anchor}, or {@code height} blocks above a point {@code reach} in front of the boss when it has no model. */
    static Location anchorOr(FightContext ctx, String pose, String anchor, Location feet, double reach, double height) {
        Location found = anchor(ctx, pose, anchor, feet);
        if (found != null) {
            return found;
        }
        return AttackKit.inFront(feet, reach).add(0, height, 0);
    }

    /** The fighters in a random order. */
    static List<Player> shuffledFighters(FightContext ctx) {
        List<Player> fighters = new ArrayList<>(ctx.fighters());
        Collections.shuffle(fighters, ctx.rng());
        return fighters;
    }

    /** The ground under {@code at}. */
    static Location groundUnder(FightContext ctx, Location at) {
        return AttackKit.ground(ctx, at.getX(), at.getZ(), at.getY());
    }

    /** {@code from} moved {@code distance} blocks along {@code direction} on the ground plane, kept inside the area and set on the ground. */
    static Location along(FightContext ctx, Location from, Vector direction, double distance) {
        Vector flat = direction.clone().setY(0);
        if (flat.lengthSquared() < 1.0e-9) {
            flat = new Vector(1, 0, 0);
        }
        flat.normalize().multiply(distance);
        Location moved = ctx.area().clamp(from.clone().add(flat));
        return groundUnder(ctx, moved);
    }
}
