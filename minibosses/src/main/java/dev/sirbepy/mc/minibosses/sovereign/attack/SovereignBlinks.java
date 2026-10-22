package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.FightTicker;
import dev.sirbepy.mc.minibosses.kit.AttackKit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.Optional;

/**
 * The Sovereign's blink as flourish: between attacks, while it walks and engages, it now and then hops a
 * few blocks to one side of the fighter it faces. It is the same scripted blink the attacks use
 * ({@code SovereignKit.blink}), so it lands only on standable ground inside the area; it is rare
 * ({@link SovereignTuning#blinkGapTicks} at least between blinks, then a coin flip every
 * {@link SovereignTuning#BLINK_CHECK_EVERY_TICKS} ticks), never during an attack or a stagger, and never
 * lands within {@link SovereignTuning#BLINK_FIGHTER_CLEARANCE} blocks of a fighter, let alone on one.
 *
 * <p>A {@link FightTicker}, so it runs for the fight's whole length without being a pool entry of its own.
 */
public final class SovereignBlinks implements FightTicker {

    private final FightContext ctx;
    private int sinceBlink;

    public SovereignBlinks(FightContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public boolean tick() {
        sinceBlink++;
        if (sinceBlink < SovereignTuning.blinkGapTicks(ctx.tier()) || sinceBlink % SovereignTuning.BLINK_CHECK_EVERY_TICKS != 0) {
            return false;
        }
        if (ctx.attacking() || ctx.staggered() || ctx.fighters().isEmpty()
                || ctx.rng().nextDouble() >= SovereignTuning.BLINK_CHANCE) {
            return false;
        }
        if (hop()) {
            sinceBlink = 0;
        }
        return false;
    }

    /** One hop to a side of the nearest fighter, the side chosen at random and the other tried if it has no room; false if neither does. */
    private boolean hop() {
        Optional<Player> nearest = AttackKit.nearestFighter(ctx);
        if (nearest.isEmpty()) {
            return false;
        }
        Location from = ctx.boss().getLocation();
        Vector toward = nearest.get().getLocation().toVector().subtract(from.toVector()).setY(0);
        if (toward.lengthSquared() < 1.0e-6) {
            toward = new Vector(0, 0, 1);
        }
        double side = ctx.rng().nextBoolean() ? 1 : -1;
        for (int attempt = 0; attempt < 2; attempt++) {
            double angle = Math.toRadians(SovereignTuning.BLINK_SIDE_DEGREES) * side;
            Vector hop = toward.clone().normalize().rotateAroundY(angle).multiply(SovereignTuning.BLINK_DISTANCE);
            Optional<Location> landing = SovereignKit.landing(ctx, from.clone().add(hop));
            if (landing.isPresent() && !SovereignKit.onAFighter(ctx, landing.get(), SovereignTuning.BLINK_FIGHTER_CLEARANCE)
                    && SovereignKit.blink(ctx, landing.get())) {
                return true;
            }
            side = -side;
        }
        return false;
    }
}
