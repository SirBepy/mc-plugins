package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.BossAttack;
import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.engine.Shape;
import dev.sirbepy.mc.minibosses.engine.StrikeSequence;
import dev.sirbepy.mc.minibosses.engine.Telegraph;
import dev.sirbepy.mc.minibosses.engine.TelegraphedStrike;
import dev.sirbepy.mc.minibosses.kit.AttackKit;
import dev.sirbepy.mc.minibosses.kit.GroundMark;
import dev.sirbepy.mc.minibosses.kit.Runs;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.rig.RigMath;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The Sovereign raises both arms and tears rifts open in the floor. Each rift is a circle marked at a
 * fixed spot near the fighters, kept apart from the others, and warned in void violet for the whole
 * time the arms are up. Then the hands slam down and every rift collapses inward: whoever stands
 * inside is hurt and dragged one short step toward its centre. The step is capped and only ever taken
 * along ground inside the fight area (see {@code SovereignKit.pullDestination}), so a collapse can
 * never carry anyone toward an edge or over a gap; where it cannot, the fighter is hurt but not moved.
 * The collapsed rift lingers as a particle pit for a few seconds and hurts no one.
 *
 * <p>Heroic marks more rifts and adds a line of them running out from the boss, marked one after
 * another. Mythic follows with a second wave marked under the fighters as the first collapses, so a
 * fighter who was pulled or who dodged has the next rifts to leave while the pits of the first are
 * still drawn. Rifts of one cast are capped at {@link SovereignTuning#RIFT_MAX}.
 *
 * <p>The attack holds the body still for its whole length. The rifts are particles: nothing is
 * placed or broken in the world.
 */
public final class RiftCollapse implements BossAttack {

    public static final String ID = "rift_collapse";

    private static final Color RIFT_COLOR = Color.fromRGB(110, 40, 190);
    private static final Color RING_COLOR = Color.fromRGB(190, 110, 255);
    /** Ticks between the swirls drawn over each rift while it warns. */
    private static final int SWIRL_EVERY_TICKS = 4;
    private static final int HAND_MOTE_EVERY_TICKS = 4;
    private static final double RING_SPACING = 0.9;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public RunningAttack start(FightContext ctx) {
        return Runs.held(ctx, this::begin);
    }

    /** The collapse without its body hold, for {@link MarkCollapseCombo}, which holds the body through the whole chain. */
    RunningAttack begin(FightContext ctx) {
        Tier tier = ctx.tier();
        float yaw = AttackKit.faceNearestFighter(ctx);
        int warn = SovereignTuning.riftWarnTicks(tier);
        double base = SovereignKit.baseDamage(ctx);
        Location feet = AttackKit.feet(ctx);
        feet.setYaw(yaw);

        ctx.animator().play("collapse_windup", warn);
        ctx.effects().sound(ctx.boss().getLocation(), Sound.ENTITY_WARDEN_SONIC_CHARGE, 2.0f, 0.6f);

        List<GroundMark> marks = new ArrayList<>();
        List<StrikeSequence.Step> steps = new ArrayList<>();
        Set<UUID> hitByRifts = new HashSet<>();
        Set<UUID> hitByLine = new HashSet<>();
        Set<UUID> hitByWave = new HashSet<>();
        int budget = SovereignTuning.RIFT_MAX;

        List<Location> spots = riftSpots(ctx, Math.min(SovereignTuning.riftCount(tier), budget));
        budget -= spots.size();
        for (Location spot : spots) {
            steps.add(new StrikeSequence.Step(0,
                    c -> rift(c, marks, spot, SovereignTuning.RIFT_RADIUS, warn, hitByRifts, base)));
        }

        List<Location> line = line(ctx, feet, Math.min(SovereignTuning.lineRifts(tier), budget));
        budget -= line.size();
        for (int i = 0; i < line.size(); i++) {
            Location spot = line.get(i);
            steps.add(new StrikeSequence.Step(i * SovereignTuning.LINE_STEP_TICKS,
                    c -> rift(c, marks, spot, SovereignTuning.LINE_RIFT_RADIUS, warn, hitByLine, base)));
        }

        if (SovereignTuning.hasSecondWave(tier)) {
            int count = Math.min(SovereignTuning.WAVE_COUNT, budget);
            // Chosen on the tick the first wave collapses, after the pull, so each rift sits under where it left its fighter.
            Supplier<List<Location>> wave = once(() -> waveSpots(ctx, count));
            for (int i = 0; i < count; i++) {
                int index = i;
                steps.add(new StrikeSequence.Step(warn, c -> {
                    List<Location> chosen = wave.get();
                    return index < chosen.size()
                            ? rift(c, marks, chosen.get(index), SovereignTuning.RIFT_RADIUS,
                                    SovereignTuning.WAVE_WARN_TICKS, hitByWave, base)
                            : null;
                }));
            }
        }
        RunningAttack strikes = new StrikeSequence(ctx, steps);
        return Runs.recover(Runs.withTick(strikes, age -> {
            // Held every tick: nothing else may turn the body while the rifts are marked.
            AttackKit.face(ctx, yaw);
            swirl(ctx, marks, age);
            if (age < warn) {
                handMotes(ctx, yaw, age);
            }
        }), SovereignTuning.RIFT_RECOVERY_TICKS);
    }

    private TelegraphedStrike rift(FightContext ctx, List<GroundMark> marks, Location spot, double radius, int warn,
            Set<UUID> alreadyHit, double base) {
        GroundMark mark = new GroundMark(spot);
        marks.add(mark);
        return TelegraphedStrike.start(ctx,
                Telegraph.of(new Shape.Circle(spot, radius), warn).withColor(RIFT_COLOR).withSounds(null, null),
                hit -> {
                    mark.land();
                    collapse(ctx, spot, radius, hit, alreadyHit, base);
                });
    }

    // --- choosing the rifts ---

    /**
     * {@code count} rifts near the fighters, taken in turn in a random order, each at least
     * {@link SovereignTuning#RIFT_MIN_SPACING} from the others and on ground inside the area. A rift that
     * cannot be placed is left out.
     */
    private List<Location> riftSpots(FightContext ctx, int count) {
        List<Player> fighters = AttackKit.shuffledFighters(ctx);
        List<Location> placed = new ArrayList<>();
        if (fighters.isEmpty()) {
            return placed;
        }
        for (int i = 0; i < count; i++) {
            Player near = fighters.get(i % fighters.size());
            SovereignKit.randomStandable(ctx, near.getLocation(), SovereignTuning.RIFT_SPREAD, placed,
                    SovereignTuning.RIFT_MIN_SPACING).ifPresent(placed::add);
        }
        return placed;
    }

    /** Up to {@code count} rifts in a row straight out from the boss, ending where the ground or the area does. */
    private List<Location> line(FightContext ctx, Location feet, int count) {
        List<Location> line = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Location point = AttackKit.inFront(feet, SovereignTuning.LINE_FIRST_DISTANCE + i * SovereignTuning.LINE_SPACING);
            Optional<Location> ground = SovereignKit.standableUnder(ctx, point);
            if (ground.isEmpty()) {
                break;
            }
            line.add(ground.get());
        }
        return line;
    }

    /** The second wave: one rift under each of up to {@code count} fighters, in a random order. */
    private List<Location> waveSpots(FightContext ctx, int count) {
        List<Location> spots = new ArrayList<>();
        for (Player player : AttackKit.shuffledFighters(ctx)) {
            if (spots.size() >= count) {
                break;
            }
            SovereignKit.standableUnder(ctx, player.getLocation()).ifPresent(spots::add);
        }
        return spots;
    }

    private static <T> Supplier<T> once(Supplier<T> make) {
        Object[] cell = new Object[1];
        return () -> {
            if (cell[0] == null) {
                cell[0] = make.get();
            }
            @SuppressWarnings("unchecked")
            T value = (T) cell[0];
            return value;
        };
    }

    // --- landing ---

    private void collapse(FightContext ctx, Location spot, double radius, List<Player> hit, Set<UUID> alreadyHit,
            double base) {
        ctx.animator().play("collapse_hit", SovereignTuning.RIFT_HIT_POSE_TICKS);
        ctx.effects().sound(spot, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.5f);
        ctx.effects().sound(spot, Sound.BLOCK_END_PORTAL_SPAWN, 0.8f, 1.4f);
        implode(ctx, spot, radius);
        VoidPatches.of(ctx).openPit(spot, radius);
        for (Player player : hit) {
            if (!alreadyHit.add(player.getUniqueId())) {
                continue; // one fighter in two overlapping rifts is hurt and pulled once
            }
            ctx.damage(player, base * SovereignTuning.RIFT_DAMAGE_MULTIPLE);
            SovereignKit.pull(ctx, player, spot, SovereignTuning.PULL_STEP_MAX);
        }
    }

    // --- drawing ---

    /** Three rings drawn at once, each smaller than the last, and a burst at the centre: the rift folding in on itself. */
    private void implode(FightContext ctx, Location spot, double radius) {
        if (!ctx.area().contains(spot)) {
            return;
        }
        for (double share : new double[] {1.0, 0.66, 0.33}) {
            for (Vector point : new Shape.Circle(spot, radius * share).outline(RING_SPACING)) {
                Location dot = new Location(spot.getWorld(), point.getX(), point.getY(), point.getZ());
                if (ctx.area().contains(dot)) {
                    ctx.effects().dust(dot.getWorld(), dot.getX(), dot.getY() + 0.2, dot.getZ(), RING_COLOR, 1.1f);
                }
            }
        }
        ctx.effects().particle(spot.getWorld(), Particle.REVERSE_PORTAL, spot.getX(), spot.getY() + 0.6, spot.getZ(), 40,
                radius * 0.4);
    }

    /** A swirl over every rift that has not collapsed yet. */
    private void swirl(FightContext ctx, List<GroundMark> marks, int age) {
        if (age % SWIRL_EVERY_TICKS != 0) {
            return;
        }
        for (GroundMark mark : marks) {
            Location spot = mark.spot();
            if (mark.landed() || !ctx.area().contains(spot)) {
                continue;
            }
            ctx.effects().particle(spot.getWorld(), Particle.REVERSE_PORTAL, spot.getX(), spot.getY() + 0.5, spot.getZ(), 4,
                    SovereignTuning.RIFT_RADIUS * 0.4);
        }
    }

    /** Motes off the raised hands while the rifts warn. */
    private void handMotes(FightContext ctx, float yaw, int age) {
        if (age % HAND_MOTE_EVERY_TICKS != 0) {
            return;
        }
        Location feet = AttackKit.feet(ctx);
        feet.setYaw(yaw);
        for (String palm : new String[] {"palm_r", "palm_l"}) {
            Location hand = AttackKit.anchorOr(ctx, "collapse_windup", palm, feet, 0.5 * RigMath.tierSize(ctx.tier()), 4.0);
            if (ctx.area().contains(hand)) {
                ctx.effects().particle(hand.getWorld(), Particle.PORTAL, hand.getX(), hand.getY(), hand.getZ(), 4, 0.2);
            }
        }
    }
}
