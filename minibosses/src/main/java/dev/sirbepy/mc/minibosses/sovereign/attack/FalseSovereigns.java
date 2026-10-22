package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.BossAttack;
import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.engine.Shape;
import dev.sirbepy.mc.minibosses.engine.StrikeSequence;
import dev.sirbepy.mc.minibosses.engine.Telegraph;
import dev.sirbepy.mc.minibosses.engine.TelegraphedStrike;
import dev.sirbepy.mc.minibosses.kit.AttackKit;
import dev.sirbepy.mc.minibosses.kit.Runs;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * The Sovereign folds its arms and the floor around it splits: circles are marked on a ring of ground
 * about it, one more than there will be decoys. When the marking is done the boss blinks to one of them,
 * chosen at random, and a {@link SovereignDecoys decoy} (a second cube-built Sovereign) stands on every
 * other, so nothing about where they stand says which is the real one. The boss and the decoys are in the
 * same pose; the boss's own walking and attacking give it away afterwards, and a hit that vanishes
 * proves it.
 *
 * <p>The decoys outlive the cast and are capped ({@link SovereignTuning#decoyCap}): a cast made while they
 * fill the cap is not started, and a cast with room for one raises one. They are dispelled by a hit and
 * pulse once, warned, when their time is up; see {@link SovereignDecoys}. The cast itself hurts no one.
 *
 * <p>The attack holds the body still for its whole length. Every spot is on ground inside the area; a spot
 * that has none is left out, and the cast is skipped if fewer than two are left.
 */
public final class FalseSovereigns implements BossAttack {

    public static final String ID = "false_sovereigns";

    private static final Color SLOT_COLOR = Color.fromRGB(200, 150, 255);
    private static final double SLOT_RADIUS = 1.3;
    private static final int MOTE_EVERY_TICKS = 4;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public int cooldownTicks() {
        return SovereignTuning.FALSE_COOLDOWN_TICKS;
    }

    /** Not while earlier decoys fill the cap, and not for a boss with no model to copy. */
    @Override
    public boolean canStart(FightContext ctx) {
        return AttackKit.body(ctx).isPresent() && SovereignDecoys.of(ctx).room() > 0;
    }

    @Override
    public RunningAttack start(FightContext ctx) {
        return Runs.held(ctx, this::begin);
    }

    private RunningAttack begin(FightContext ctx) {
        SovereignDecoys decoys = SovereignDecoys.of(ctx);
        int split = SovereignTuning.falseSplitTicks(ctx.tier());
        int count = Math.min(SovereignTuning.decoyCap(ctx.tier()), decoys.room());
        float yaw = AttackKit.faceNearestFighter(ctx);
        List<Location> slots = slots(ctx, AttackKit.feet(ctx), count + 1);
        if (slots.size() < 2) {
            return Runs.pause(1); // no room on the ground for a second Sovereign: nothing is marked
        }
        ctx.animator().play("decoy", split);
        ctx.effects().sound(ctx.boss().getLocation(), Sound.ENTITY_ENDERMAN_STARE, 2.0f, 0.5f);
        ctx.effects().sound(ctx.boss().getLocation(), Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 1.5f, 0.6f);

        List<StrikeSequence.Step> steps = new ArrayList<>();
        for (Location slot : slots) {
            steps.add(new StrikeSequence.Step(0, c -> TelegraphedStrike.start(c,
                    Telegraph.of(new Shape.Circle(slot, SLOT_RADIUS), split).withColor(SLOT_COLOR).withSounds(null, null),
                    hit -> {
                    })));
        }
        steps.add(new StrikeSequence.Step(split, c -> {
            splitOff(c, decoys, slots);
            return null;
        }));
        return Runs.recover(Runs.withTick(new StrikeSequence(ctx, steps), age -> {
            // Held every tick: nothing else may turn the body while the ring is marked.
            AttackKit.face(ctx, yaw);
            if (age < split && age % MOTE_EVERY_TICKS == 0) {
                motes(ctx, slots, age);
            }
        }), SovereignTuning.FALSE_RECOVERY_TICKS);
    }

    /**
     * {@code count} spots evenly round {@code centre} on the ring, from a random start, each set on the ground
     * nearest it inside the area and at least {@link SovereignTuning#FALSE_SLOT_MIN_SPACING} from the others;
     * a spot with no ground near it is left out.
     */
    private List<Location> slots(FightContext ctx, Location centre, int count) {
        double start = ctx.rng().nextDouble() * Math.PI * 2;
        List<Location> placed = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            double angle = start + Math.PI * 2 * i / count;
            Location wanted = centre.clone().add(Math.cos(angle) * SovereignTuning.FALSE_RING_RADIUS, 0,
                    Math.sin(angle) * SovereignTuning.FALSE_RING_RADIUS);
            Optional<Location> ground = SovereignKit.landing(ctx, wanted);
            if (ground.isPresent() && SovereignKit.keepsSpacing(ground.get(), placed, SovereignTuning.FALSE_SLOT_MIN_SPACING)) {
                placed.add(ground.get());
            }
        }
        return placed;
    }

    /**
     * The moment of the split: the boss blinks to a random spot and a decoy stands on each of the others.
     * A boss whose blink is refused (a fighter stands on its spot) stays where it is, and that spot is left empty.
     */
    private void splitOff(FightContext ctx, SovereignDecoys decoys, List<Location> slots) {
        List<Location> order = new ArrayList<>(slots);
        Collections.shuffle(order, ctx.rng());
        SovereignKit.blink(ctx, order.get(0));
        for (Location slot : order.subList(1, order.size())) {
            Location at = slot.clone();
            at.setYaw(AttackKit.nearestFighter(ctx).map(p -> AttackKit.yawToward(slot, p.getLocation())).orElse(0f));
            decoys.spawn(at).ifPresent(carrier -> burst(ctx, slot));
        }
        burst(ctx, order.get(0));
    }

    /** A flash of the void where a Sovereign has just stood up. */
    private void burst(FightContext ctx, Location at) {
        ctx.effects().particle(at.getWorld(), Particle.PORTAL, at.getX(), at.getY() + 1.5, at.getZ(), 30, 0.8);
        ctx.effects().particle(at.getWorld(), Particle.END_ROD, at.getX(), at.getY() + 1.0, at.getZ(), 10, 0.5);
        ctx.effects().sound(at, Sound.ENTITY_ENDERMAN_TELEPORT, 1.5f, 0.7f);
    }

    /** A column of motes rising from every marked spot: the boss's spot looks like the rest. */
    private void motes(FightContext ctx, List<Location> slots, int age) {
        double lift = 0.3 + (age % 16) * 0.12;
        for (Location slot : slots) {
            ctx.effects().particle(slot.getWorld(), Particle.END_ROD, slot.getX(), slot.getY() + lift, slot.getZ(), 2,
                    SLOT_RADIUS * 0.4);
        }
    }
}
