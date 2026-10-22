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
import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The last phase's attack. The Sovereign flings its arms up and wide and the floor begins to break:
 * cracks creep out from it across the ground for the whole warning, and a few small circles are marked
 * as safe pockets. When the warning is over a shockwave sweeps out through the
 * whole fight area and hurts every fighter who is not standing in a pocket.
 *
 * <p>How to avoid it, drawn on the ground for the whole warning: stand in a pocket. Each pocket is placed
 * within reach of a fighter when the warning starts (at most half of what the warning lets them walk), so
 * there is always one close, lies wholly inside the fight area on ground, and keeps clear of the boss.
 * The hurt is decided when the warning ends, whoever is where; it cannot be jumped, and nobody is moved.
 * The sweep that follows is only particles.
 *
 * <p>Mythic follows with a second fracture after a short pause, a shorter warning and a lighter blow,
 * with new pockets placed away from the old ones, so the spot that was safe is not the safe spot again.
 *
 * <p>The attack holds the body still for its whole length. Nothing is placed or broken in the world.
 */
public final class DimensionalFracture implements BossAttack {

    public static final String ID = "dimensional_fracture";

    /** The edge of the shockwave's reach, drawn growing outward; the cracks and the pockets have colours of their own. */
    private static final Color RING_COLOR = Color.fromRGB(110, 40, 190);
    private static final Color CRACK_COLOR = Color.fromRGB(150, 60, 230);
    private static final Color POCKET_COLOR = Color.fromRGB(190, 235, 255);
    private static final Color WAVE_COLOR = Color.fromRGB(235, 215, 255);
    private static final int DRAW_EVERY_TICKS = 4;
    /** Multiple of the usual placement tries given to a pocket that must also keep clear of the earlier fracture's. */
    private static final int AWAY_FROM_EARLIER_TRIES = 6;
    private static final double WAVE_SPACING = 1.6;
    /** How far a crack strays to either side of a straight line, in blocks. */
    private static final double CRACK_WOBBLE = 0.35;
    /** Lifts particles off the floor so they are not buried in the surface block. */
    private static final double LIFT = 0.15;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public int cooldownTicks() {
        return SovereignTuning.FRACTURE_COOLDOWN_TICKS;
    }

    @Override
    public RunningAttack start(FightContext ctx) {
        return Runs.held(ctx, this::begin);
    }

    private RunningAttack begin(FightContext ctx) {
        Tier tier = ctx.tier();
        double base = SovereignKit.baseDamage(ctx);
        float yaw = AttackKit.faceNearestFighter(ctx);
        // The boss is held, so the shockwave is centred on where it stands now.
        Location centre = AttackKit.feet(ctx);
        centre.setYaw(yaw);
        List<Location> earlier = new ArrayList<>();
        ctx.effects().sound(centre, Sound.BLOCK_BEACON_DEACTIVATE, 2.0f, 0.5f);

        Optional<RunningAttack> first = wave(ctx, centre, SovereignTuning.fractureWarnTicks(tier),
                SovereignTuning.fractureDamageMultiple(tier), base, earlier);
        if (first.isEmpty()) {
            return Runs.pause(1); // no safe ground for a single pocket: a blow nobody could avoid is not struck
        }
        RunningAttack waves = first.get();
        if (SovereignTuning.hasSecondFracture(tier)) {
            waves = Runs.then(waves, () -> Runs.then(Runs.pause(SovereignTuning.FRACTURE_SECOND_DELAY_TICKS),
                    () -> wave(ctx, centre, SovereignTuning.FRACTURE_SECOND_WARN_TICKS,
                            SovereignTuning.FRACTURE_SECOND_DAMAGE_MULTIPLE, base, earlier).orElse(null)));
        }
        return Runs.recover(Runs.withTick(waves, age -> AttackKit.face(ctx, yaw)), SovereignTuning.FRACTURE_RECOVERY_TICKS);
    }

    /**
     * One fracture: its warning, the sweep after it, and the pockets it chose appended to {@code earlier}.
     * Empty when not a single pocket can be placed.
     */
    private Optional<RunningAttack> wave(FightContext ctx, Location centre, int warn, double multiple, double base,
            List<Location> earlier) {
        List<Shape.Circle> pockets = pockets(ctx, centre, warn, earlier);
        if (pockets.isEmpty()) {
            return Optional.empty();
        }
        pockets.forEach(pocket -> earlier.add(pocket.center()));
        List<Double> cracks = crackAngles(ctx);
        ctx.animator().play("fracture_windup", warn);

        List<StrikeSequence.Step> steps = new ArrayList<>();
        steps.add(new StrikeSequence.Step(0, c -> TelegraphedStrike.start(c,
                Telegraph.of(new Shape.Circle(centre, SovereignTuning.FRACTURE_RADIUS), warn).withColor(RING_COLOR)
                        .withSounds(Sound.ENTITY_WARDEN_SONIC_CHARGE, Sound.ENTITY_GENERIC_EXPLODE),
                hit -> shock(c, centre, pockets, hit, base * multiple))));
        for (Shape.Circle pocket : pockets) {
            steps.add(new StrikeSequence.Step(0, c -> TelegraphedStrike.start(c,
                    Telegraph.of(pocket, warn).withColor(POCKET_COLOR).withSounds(null, null), hit -> {
                    })));
        }
        RunningAttack warning = Runs.withTick(new StrikeSequence(ctx, steps), age -> {
            if (age < warn && age % DRAW_EVERY_TICKS == 0) {
                cracks(ctx, centre, cracks, (double) age / warn);
                motes(ctx, pockets, age);
            }
        });
        return Optional.of(Runs.then(warning, () -> sweep(ctx, centre)));
    }

    // --- the safe pockets ---

    /**
     * The pockets of one fracture: first one within reach of every fighter that has none yet, then more
     * up to the tier's number. A pocket lies wholly inside the area on ground, clear of the boss, and
     * keeps its distance from the others and from {@code earlier}; only a fighter's own first pocket may
     * fall back to the ground near an earlier one, and a top-up with no room clear of them is left out.
     */
    private List<Shape.Circle> pockets(FightContext ctx, Location centre, int warn, List<Location> earlier) {
        List<Player> fighters = AttackKit.shuffledFighters(ctx);
        List<Shape.Circle> pockets = new ArrayList<>();
        if (fighters.isEmpty()) {
            return pockets;
        }
        double walkable = warn / 20.0 * SovereignTuning.WALK_BLOCKS_PER_SECOND;
        double reach = Math.min(SovereignTuning.FRACTURE_POCKET_NEAR, walkable / 2);
        for (Player fighter : fighters) {
            if (pockets.size() < SovereignTuning.FRACTURE_POCKET_MAX && !hasWithin(pockets, fighter.getLocation(), reach)) {
                place(ctx, centre, fighter.getLocation(), reach, pockets, earlier, true);
            }
        }
        int wanted = Math.min(SovereignTuning.FRACTURE_POCKET_MAX, SovereignTuning.fracturePockets(ctx.tier()));
        for (int i = 0; pockets.size() < wanted && i < wanted; i++) {
            place(ctx, centre, fighters.get(i % fighters.size()).getLocation(), reach, pockets, earlier, false);
        }
        return pockets;
    }

    private static boolean hasWithin(List<Shape.Circle> pockets, Location at, double reach) {
        return pockets.stream().anyMatch(p -> Math.hypot(p.center().getX() - at.getX(), p.center().getZ() - at.getZ()) <= reach);
    }

    /**
     * One pocket within {@code reach} of {@code near}, away from {@code earlier}. A {@code required} pocket (a
     * fighter has none in reach) may fall back to ground near an earlier pocket; any other is simply left out
     * when there is no room clear of them.
     */
    private void place(FightContext ctx, Location centre, Location near, double reach, List<Shape.Circle> pockets,
            List<Location> earlier, boolean required) {
        List<Location> placed = new ArrayList<>();
        pockets.forEach(p -> placed.add(p.center()));
        List<Location> withEarlier = new ArrayList<>(placed);
        withEarlier.addAll(earlier);
        // The ground clear of the old pockets is a narrow ring round them, so it gets more tries than the open ground.
        Optional<Location> spot = tryPlace(ctx, centre, near, reach, withEarlier, SovereignTuning.PLACE_ATTEMPTS * AWAY_FROM_EARLIER_TRIES);
        if (spot.isEmpty() && required) {
            spot = tryPlace(ctx, centre, near, reach, placed, SovereignTuning.PLACE_ATTEMPTS);
        }
        spot.ifPresent(at -> pockets.add(new Shape.Circle(at, SovereignTuning.FRACTURE_POCKET_RADIUS)));
    }

    private Optional<Location> tryPlace(FightContext ctx, Location centre, Location near, double reach, List<Location> apart,
            int attempts) {
        for (int attempt = 0; attempt < attempts; attempt++) {
            Location candidate = ctx.area().randomGroundPoint(ctx.rng(), near, reach);
            boolean clearOfBoss = Math.hypot(candidate.getX() - centre.getX(), candidate.getZ() - centre.getZ())
                    >= SovereignTuning.FRACTURE_POCKET_BOSS_CLEARANCE;
            if (clearOfBoss && SovereignKit.standableDisc(ctx, candidate, SovereignTuning.FRACTURE_POCKET_RADIUS)
                    && SovereignKit.keepsSpacing(candidate, apart, SovereignTuning.FRACTURE_POCKET_SPACING)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    // --- the blow ---

    /** The shockwave lands on everyone in its reach who is not standing in a pocket. */
    private void shock(FightContext ctx, Location centre, List<Shape.Circle> pockets, List<Player> hit, double damage) {
        ctx.animator().play("fracture_hit", SovereignTuning.FRACTURE_HIT_POSE_TICKS);
        ctx.effects().sound(centre, Sound.BLOCK_END_PORTAL_SPAWN, 2.0f, 0.6f);
        for (Player player : hit) {
            if (pockets.stream().noneMatch(pocket -> pocket.contains(player.getLocation()))) {
                ctx.damage(player, damage);
            }
        }
    }

    /** Rings sweeping out from the boss to the edge of the shockwave, one a tick: the blow made visible. */
    private RunningAttack sweep(FightContext ctx, Location centre) {
        return new RunningAttack() {
            private int age;
            private boolean cancelled;

            @Override
            public boolean tick() {
                if (cancelled) {
                    return true;
                }
                age++;
                double radius = SovereignTuning.FRACTURE_RADIUS * age / SovereignTuning.FRACTURE_WAVE_TICKS;
                for (Vector point : new Shape.Circle(centre, radius).outline(WAVE_SPACING)) {
                    Location at = new Location(centre.getWorld(), point.getX(), point.getY(), point.getZ());
                    if (ctx.area().contains(at)) {
                        ctx.effects().dust(at.getWorld(), at.getX(), ctx.area().surfaceY(at.getX(), at.getZ(), at.getY()) + LIFT,
                                at.getZ(), WAVE_COLOR, 1.4f);
                    }
                }
                return age >= SovereignTuning.FRACTURE_WAVE_TICKS;
            }

            @Override
            public void cancel() {
                cancelled = true;
            }
        };
    }

    // --- drawing ---

    /** Evenly spread directions from a random start, so the cracks radiate all round the boss. */
    private List<Double> crackAngles(FightContext ctx) {
        int count = SovereignTuning.fractureCracks(ctx.tier());
        double start = ctx.rng().nextDouble() * Math.PI * 2;
        List<Double> angles = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            angles.add(start + Math.PI * 2 * i / count);
        }
        return angles;
    }

    /** The cracks out from the boss, each {@code progress} of the way to the edge of the shockwave. */
    private void cracks(FightContext ctx, Location centre, List<Double> angles, double progress) {
        double length = SovereignTuning.FRACTURE_RADIUS * progress;
        for (double angle : angles) {
            double dx = Math.cos(angle);
            double dz = Math.sin(angle);
            for (double along = SovereignTuning.FRACTURE_CRACK_STEP; along <= length; along += SovereignTuning.FRACTURE_CRACK_STEP) {
                double wobble = Math.sin(along * 1.3 + angle * 5) * CRACK_WOBBLE;
                Location at = new Location(centre.getWorld(), centre.getX() + dx * along - dz * wobble, centre.getY(),
                        centre.getZ() + dz * along + dx * wobble);
                if (ctx.area().contains(at)) {
                    ctx.effects().dust(at.getWorld(), at.getX(), ctx.area().surfaceY(at.getX(), at.getZ(), at.getY()) + LIFT,
                            at.getZ(), CRACK_COLOR, 1.0f);
                }
            }
        }
    }

    /** A pale mist rising from every safe pocket while the cracks spread, so the safe ground reads at a glance. */
    private void motes(FightContext ctx, List<Shape.Circle> pockets, int age) {
        double lift = 0.3 + (age % 16) * 0.1;
        for (Shape.Circle pocket : pockets) {
            Location at = pocket.center();
            ctx.effects().particle(at.getWorld(), Particle.END_ROD, at.getX(), at.getY() + lift, at.getZ(), 3,
                    SovereignTuning.FRACTURE_POCKET_RADIUS * 0.4);
        }
    }
}
