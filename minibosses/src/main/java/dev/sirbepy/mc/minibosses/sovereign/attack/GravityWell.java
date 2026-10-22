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
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The Sovereign rises, arms spread and core swollen, and opens a well in the floor. The well is marked
 * for the whole warning as a violet circle with a spiral of motes running inward, and its inner core as
 * a second, brighter ring; nothing pulls and nothing hurts until the warning is over.
 *
 * <p>Then it draws. Every few ticks each fighter inside the well is taken one short step toward its centre
 * (see {@code SovereignKit.pullDestination}: capped, kept inside the area, never toward an edge or across
 * a gap). The step is far shorter than the distance walking covers in the same time, so the pull is a drag
 * to walk out against and never a trap. Only the marked core ring hurts, in small ticks.
 *
 * <p>Normal opens one well, with a long warning. Heroic opens two, far enough apart that nobody stands in
 * both. Mythic opens one that drifts, slowly, toward the fighter farthest from it, and throws everyone
 * inside it outward once, a capped and clamped step, as it closes; the ring pulls in to warn of the burst.
 * A closed well leaves a short harmless pit (see {@link VoidPatches}).
 *
 * <p>The attack holds the body still for its whole length. The wells are particles: nothing is placed or
 * broken in the world.
 */
public final class GravityWell implements BossAttack {

    public static final String ID = "gravity_well";

    private static final Color WELL_COLOR = Color.fromRGB(120, 60, 220);
    private static final Color CORE_COLOR = Color.fromRGB(255, 90, 200);
    private static final Color BURST_COLOR = Color.fromRGB(235, 220, 255);
    private static final int SPIRAL_ARMS = 3;
    private static final int SPIRAL_POINTS = 8;
    private static final double SPIRAL_TURNS = 1.25;
    /** Share of the spiral's length the motes slide inward each tick. */
    private static final double SPIRAL_SLIDE = 0.03;
    private static final int DRAW_EVERY_TICKS = 2;
    private static final double RING_SPACING = 0.9;
    /** Lifts particles off the floor so they are not buried in the surface block. */
    private static final double LIFT = 0.15;

    /** One well; its centre moves only on Mythic. */
    private static final class Well {
        private Location centre;

        private Well(Location centre) {
            this.centre = centre;
        }
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public RunningAttack start(FightContext ctx) {
        return Runs.held(ctx, this::begin);
    }

    private RunningAttack begin(FightContext ctx) {
        Tier tier = ctx.tier();
        float yaw = AttackKit.faceNearestFighter(ctx);
        int warn = SovereignTuning.wellWarnTicks(tier);
        List<Well> wells = new ArrayList<>();
        for (Location spot : spots(ctx, SovereignTuning.wellCount(tier))) {
            wells.add(new Well(spot));
        }
        if (wells.isEmpty()) {
            return Runs.pause(1); // nowhere with ground to open one: no pose, no warning, nothing
        }
        ctx.animator().play("well", warn + SovereignTuning.wellActiveTicks(tier) + SovereignTuning.WELL_RECOVERY_TICKS);
        ctx.effects().sound(ctx.boss().getLocation(), Sound.BLOCK_END_PORTAL_SPAWN, 2.0f, 0.5f);
        ctx.effects().sound(ctx.boss().getLocation(), Sound.ENTITY_WARDEN_SONIC_CHARGE, 1.5f, 0.5f);

        List<StrikeSequence.Step> steps = new ArrayList<>();
        for (Well well : wells) {
            Location spot = well.centre;
            steps.add(new StrikeSequence.Step(0, c -> TelegraphedStrike.start(c,
                    Telegraph.of(new Shape.Circle(spot, SovereignTuning.WELL_RADIUS), warn).withColor(WELL_COLOR)
                            .withSounds(null, null), hit -> {
                    })));
            steps.add(new StrikeSequence.Step(0, c -> TelegraphedStrike.start(c,
                    Telegraph.of(new Shape.Circle(spot, SovereignTuning.WELL_CORE_RADIUS), warn).withColor(CORE_COLOR)
                            .withSounds(null, null), hit -> {
                    })));
        }
        RunningAttack warning = Runs.withTick(new StrikeSequence(ctx, steps), age -> {
            // Held every tick: nothing else may turn the body while the wells are marked.
            AttackKit.face(ctx, yaw);
            if (age % DRAW_EVERY_TICKS == 0) {
                wells.forEach(well -> spiral(ctx, well.centre, age));
            }
        });
        return Runs.recover(Runs.then(warning, () -> open(ctx, wells, yaw, warn)), SovereignTuning.WELL_RECOVERY_TICKS);
    }

    // --- choosing the wells ---

    /**
     * {@code count} well centres near the fighters, taken in turn in a random order and kept
     * {@link SovereignTuning#WELL_MIN_SPACING} apart; a second one that finds no room near a fighter is
     * tried around the middle of the area, and left out if there is none.
     */
    private List<Location> spots(FightContext ctx, int count) {
        List<Player> fighters = AttackKit.shuffledFighters(ctx);
        List<Location> placed = new ArrayList<>();
        if (fighters.isEmpty()) {
            return placed;
        }
        BoundingBox box = ctx.area().box();
        Location middle = new Location(ctx.area().world(), box.getCenterX(), fighters.get(0).getLocation().getY(),
                box.getCenterZ());
        double reach = Math.min(box.getWidthX(), box.getWidthZ()) / 2;
        for (int i = 0; i < count; i++) {
            Player near = fighters.get(i % fighters.size());
            Optional<Location> spot = SovereignKit.randomStandable(ctx, near.getLocation(), SovereignTuning.WELL_SPREAD,
                    placed, SovereignTuning.WELL_MIN_SPACING);
            if (spot.isEmpty()) {
                spot = SovereignKit.randomStandable(ctx, middle, reach, placed, SovereignTuning.WELL_MIN_SPACING);
            }
            spot.ifPresent(placed::add);
        }
        return placed;
    }

    // --- the open wells ---

    /** The pull, the core's small ticks and the drift, for {@link SovereignTuning#wellActiveTicks} ticks, then the close. */
    private RunningAttack open(FightContext ctx, List<Well> wells, float yaw, int warn) {
        Tier tier = ctx.tier();
        int active = SovereignTuning.wellActiveTicks(tier);
        double base = SovereignKit.baseDamage(ctx);
        return new RunningAttack() {
            private int age;
            private boolean cancelled;

            @Override
            public boolean tick() {
                if (cancelled) {
                    return true;
                }
                age++;
                AttackKit.face(ctx, yaw);
                if (SovereignTuning.wellDrifts(tier)) {
                    wells.forEach(well -> drift(ctx, well));
                }
                if (age % DRAW_EVERY_TICKS == 0) {
                    draw(ctx, wells, warn + age, bursting(tier, active, age));
                }
                if (age % SovereignTuning.WELL_PULL_EVERY_TICKS == 0) {
                    pull(ctx, wells, SovereignTuning.wellPullStep(tier));
                }
                if (age % SovereignTuning.WELL_DAMAGE_EVERY_TICKS == 0) {
                    burn(ctx, wells, base * SovereignTuning.WELL_DAMAGE_MULTIPLE);
                }
                if (age >= active) {
                    close(ctx, wells, tier);
                    return true;
                }
                return false;
            }

            @Override
            public void cancel() {
                // The wells are particles; a cast cut short leaves no pit and no burst behind.
                cancelled = true;
            }
        };
    }

    /** Whether a well that bursts is in the last ticks before it closes, and shows its ring pulled in. */
    private static boolean bursting(Tier tier, int active, int age) {
        return SovereignTuning.wellBursts(tier) && age > active - SovereignTuning.WELL_BURST_WARN_TICKS;
    }

    /** Every fighter inside a well is taken one short step toward the centre of the nearest well that holds them. */
    private void pull(FightContext ctx, List<Well> wells, double step) {
        for (Player player : ctx.fighters()) {
            Well nearest = nearestHolding(wells, player.getLocation());
            if (nearest != null) {
                SovereignKit.pull(ctx, player, nearest.centre, step);
            }
        }
    }

    private static Well nearestHolding(List<Well> wells, Location at) {
        Well best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Well well : wells) {
            double distance = Math.hypot(at.getX() - well.centre.getX(), at.getZ() - well.centre.getZ());
            if (new Shape.Circle(well.centre, SovereignTuning.WELL_RADIUS).contains(at) && distance < bestDistance) {
                best = well;
                bestDistance = distance;
            }
        }
        return best;
    }

    /** Only the marked core hurts; a fighter in two cores (they cannot overlap) would be hurt by each. */
    private void burn(FightContext ctx, List<Well> wells, double damage) {
        for (Well well : wells) {
            Shape.Circle core = new Shape.Circle(well.centre, SovereignTuning.WELL_CORE_RADIUS);
            for (Player player : ctx.fighters()) {
                if (core.contains(player.getLocation())) {
                    ctx.damage(player, damage);
                }
            }
        }
    }

    /** Moves a drifting well {@link SovereignTuning#WELL_DRIFT_PER_TICK} toward the fighter farthest from it, onto ground only. */
    private void drift(FightContext ctx, Well well) {
        Player farthest = null;
        double farthestDistance = 0;
        for (Player player : ctx.fighters()) {
            double distance = Math.hypot(player.getLocation().getX() - well.centre.getX(),
                    player.getLocation().getZ() - well.centre.getZ());
            if (distance > farthestDistance) {
                farthest = player;
                farthestDistance = distance;
            }
        }
        if (farthest == null || farthestDistance <= SovereignTuning.WELL_DRIFT_PER_TICK) {
            return;
        }
        Vector toward = farthest.getLocation().toVector().subtract(well.centre.toVector()).setY(0).normalize()
                .multiply(SovereignTuning.WELL_DRIFT_PER_TICK);
        SovereignKit.standableUnder(ctx, well.centre.clone().add(toward)).ifPresent(moved -> well.centre = moved);
    }

    /** The well closes: a Mythic one throws its fighters outward once, and every one leaves its pit. */
    private void close(FightContext ctx, List<Well> wells, Tier tier) {
        for (Well well : wells) {
            Location centre = well.centre;
            ctx.effects().sound(centre, Sound.BLOCK_END_PORTAL_SPAWN, 1.0f, 1.5f);
            if (SovereignTuning.wellBursts(tier)) {
                ctx.effects().sound(centre, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.6f);
                Shape.Circle inside = new Shape.Circle(centre, SovereignTuning.WELL_RADIUS);
                for (Player player : ctx.fighters()) {
                    if (inside.contains(player.getLocation())) {
                        SovereignKit.push(ctx, player, centre, SovereignTuning.PUSH_STEP_MAX);
                    }
                }
            }
            if (ctx.area().contains(centre)) {
                ctx.effects().particle(centre.getWorld(), Particle.REVERSE_PORTAL, centre.getX(), centre.getY() + 0.6,
                        centre.getZ(), 40, SovereignTuning.WELL_CORE_RADIUS);
            }
            VoidPatches.of(ctx).openPit(centre, SovereignTuning.WELL_PIT_RADIUS, SovereignTuning.WELL_PIT_TICKS);
        }
    }

    // --- drawing ---

    /** The rings and the spiral of every well while it pulls; a bursting one shows a third, pale ring. */
    private void draw(FightContext ctx, List<Well> wells, int age, boolean bursting) {
        for (Well well : wells) {
            ring(ctx, well.centre, SovereignTuning.WELL_RADIUS, WELL_COLOR);
            ring(ctx, well.centre, SovereignTuning.WELL_CORE_RADIUS, CORE_COLOR);
            if (bursting) {
                ring(ctx, well.centre, SovereignTuning.WELL_RADIUS * 0.6, BURST_COLOR);
            }
            spiral(ctx, well.centre, age);
        }
    }

    private void ring(FightContext ctx, Location centre, double radius, Color color) {
        for (Vector point : new Shape.Circle(centre, radius).outline(RING_SPACING)) {
            Location at = new Location(centre.getWorld(), point.getX(), point.getY(), point.getZ());
            if (ctx.area().contains(at)) {
                ctx.effects().dust(at.getWorld(), at.getX(), ctx.area().surfaceY(at.getX(), at.getZ(), at.getY()) + LIFT,
                        at.getZ(), color, 1.1f);
            }
        }
    }

    /** {@link #SPIRAL_ARMS} arms of motes winding inward, sliding toward the centre a little more each tick. */
    private void spiral(FightContext ctx, Location centre, int age) {
        double slide = (age * SPIRAL_SLIDE) % 1.0;
        for (int arm = 0; arm < SPIRAL_ARMS; arm++) {
            for (int i = 0; i < SPIRAL_POINTS; i++) {
                double along = ((double) i / SPIRAL_POINTS + slide) % 1.0;
                double radius = SovereignTuning.WELL_RADIUS * (1.0 - along);
                double angle = Math.PI * 2 * arm / SPIRAL_ARMS + along * SPIRAL_TURNS * Math.PI * 2;
                Location at = new Location(centre.getWorld(), centre.getX() + Math.cos(angle) * radius, centre.getY(),
                        centre.getZ() + Math.sin(angle) * radius);
                if (ctx.area().contains(at)) {
                    ctx.effects().particle(at.getWorld(), Particle.REVERSE_PORTAL, at.getX(),
                            ctx.area().surfaceY(at.getX(), at.getZ(), at.getY()) + 0.4, at.getZ(), 1, 0.05);
                }
            }
        }
    }
}
