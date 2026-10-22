package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.kit.AttackKit;
import dev.sirbepy.mc.minibosses.kit.ScriptedTeleport;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Optional;

/**
 * The parts of the Sovereign's attack kit that read its own tuning, plus the one rule its arena makes
 * necessary: it is fought on an End platform whose edges are exposed to the void, so nothing here ever
 * puts a fighter, the boss or a warned spot over a gap. Every placement, landing and pull goes through
 * {@link #standable}; the rest of the kit is {@link AttackKit}.
 */
final class SovereignKit {

    /** Ticks the squashed, streaming pose is held around a blink. */
    static final int BLINK_POSE_TICKS = 8;
    /** Points of a circle's rim that {@link #standableDisc} checks for ground. */
    private static final int RIM_POINTS = 8;

    private SovereignKit() {
    }

    /** The boss's own attack damage (already scaled for group size at summon), the base every multiple applies to. */
    static double baseDamage(FightContext ctx) {
        return AttackKit.baseDamage(ctx, SovereignTuning.FALLBACK_BASE_DAMAGE);
    }

    /** Inside the fight area with a solid block under it: somewhere a body can safely stand. */
    static boolean standable(FightContext ctx, Location ground) {
        return ctx.area().contains(ground) && ctx.area().hasGround(ground.getX(), ground.getZ(), ground.getY());
    }

    /** The ground under {@code near}, or empty where there is none or it lies outside the area. */
    static Optional<Location> standableUnder(FightContext ctx, Location near) {
        Location ground = AttackKit.groundUnder(ctx, near);
        return standable(ctx, ground) ? Optional.of(ground) : Optional.empty();
    }

    /**
     * Whether a disc of {@code radius} around {@code centre} lies wholly inside the area with ground under
     * its middle and under eight points of its rim: a marked circle a fighter can stand anywhere in.
     */
    static boolean standableDisc(FightContext ctx, Location centre, double radius) {
        if (!standable(ctx, centre)) {
            return false;
        }
        for (int k = 0; k < RIM_POINTS; k++) {
            double angle = Math.PI * 2 * k / RIM_POINTS;
            Location rim = centre.clone().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
            if (!ctx.area().contains(rim) || !ctx.area().hasGround(rim.getX(), rim.getZ(), centre.getY())) {
                return false;
            }
        }
        return true;
    }

    /**
     * A random spot within {@code radius} of {@code near} that is standable and at least
     * {@code minSpacing} from every spot in {@code placed}; empty if none is found within
     * {@link SovereignTuning#PLACE_ATTEMPTS} tries. A spot over a void or too close to another is
     * skipped, never kept: fewer spots beat one over the gap.
     */
    static Optional<Location> randomStandable(FightContext ctx, Location near, double radius, List<Location> placed,
            double minSpacing) {
        for (int attempt = 0; attempt < SovereignTuning.PLACE_ATTEMPTS; attempt++) {
            Location candidate = ctx.area().randomGroundPoint(ctx.rng(), near, radius);
            if (standable(ctx, candidate) && keepsSpacing(candidate, placed, minSpacing)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    /** Whether {@code candidate} is at least {@code minSpacing} blocks (on the ground plane) from every spot in {@code placed}. */
    static boolean keepsSpacing(Location candidate, List<Location> placed, double minSpacing) {
        for (Location other : placed) {
            if (Math.hypot(candidate.getX() - other.getX(), candidate.getZ() - other.getZ()) < minSpacing) {
                return false;
            }
        }
        return true;
    }

    /**
     * The nearest standable ground to {@code wanted}: pulled inside the area first, then the ground
     * under it, then rings of {@link SovereignTuning#LANDING_SEARCH_RADIUS} around it. Empty when none
     * is close, so a blink or a swap that wanted a spot over the void simply does not happen.
     */
    static Optional<Location> landing(FightContext ctx, Location wanted) {
        Location inside = ctx.area().clamp(wanted);
        Optional<Location> here = standableUnder(ctx, inside);
        if (here.isPresent()) {
            return here;
        }
        for (double reach = SovereignTuning.LANDING_SEARCH_STEP; reach <= SovereignTuning.LANDING_SEARCH_RADIUS;
                reach += SovereignTuning.LANDING_SEARCH_STEP) {
            for (int k = 0; k < SovereignTuning.LANDING_SEARCH_DIRECTIONS; k++) {
                double angle = Math.PI * 2 * k / SovereignTuning.LANDING_SEARCH_DIRECTIONS;
                Location probe = inside.clone().add(Math.cos(angle) * reach, 0, Math.sin(angle) * reach);
                Optional<Location> found = standableUnder(ctx, probe);
                if (found.isPresent()) {
                    return found;
                }
            }
        }
        return Optional.empty();
    }

    /**
     * The boss's scripted blink: it vanishes from where it stands and appears on the {@link #landing} nearest
     * {@code wanted}. The only teleport the Sovereign's listener lets through (see {@link ScriptedTeleport});
     * false, and the boss stays put, when there is no standable ground near {@code wanted} or the landing would
     * put the boss inside a fighter ({@link SovereignTuning#BLINK_BODY_CLEARANCE}).
     */
    static boolean blink(FightContext ctx, Location wanted) {
        Optional<Location> landing = landing(ctx, wanted);
        if (landing.isEmpty()) {
            return false;
        }
        LivingEntity boss = ctx.boss();
        Location from = boss.getLocation();
        Location to = landing.get();
        if (onAFighter(ctx, to, SovereignTuning.BLINK_BODY_CLEARANCE)) {
            return false;
        }
        to.setYaw(from.getYaw());
        to.setPitch(from.getPitch());
        ctx.animator().play("blink", BLINK_POSE_TICKS);
        ctx.effects().sound(from, Sound.ENTITY_ENDERMAN_TELEPORT, 2.0f, 0.6f);
        ctx.effects().particle(from.getWorld(), Particle.PORTAL, from.getX(), from.getY() + 1.5, from.getZ(), 24, 0.6);
        ScriptedTeleport.run(ctx.plugin(), boss, () -> boss.teleport(to));
        ctx.effects().sound(to, Sound.ENTITY_ENDERMAN_TELEPORT, 2.0f, 0.8f);
        ctx.effects().particle(to.getWorld(), Particle.PORTAL, to.getX(), to.getY() + 1.5, to.getZ(), 24, 0.6);
        return true;
    }

    /** Whether any fighter stands within {@code clearance} blocks of {@code at} on the ground plane. */
    static boolean onAFighter(FightContext ctx, Location at, double clearance) {
        for (Player fighter : ctx.fighters()) {
            Location where = fighter.getLocation();
            if (Math.hypot(where.getX() - at.getX(), where.getZ() - at.getZ()) < clearance) {
                return true;
            }
        }
        return false;
    }

    /**
     * Where a pull from {@code from} toward {@code centre} would put a fighter, or empty when it must not
     * happen. The step is at most {@code maxStep} (never more than {@link SovereignTuning#PULL_STEP_MAX})
     * and never past the centre. The destination and the ground along the way must be inside the area with
     * ground under them; if not, the step is halved up to {@link SovereignTuning#PULL_SHORTEN_TRIES}
     * times, then the pull is skipped. A pull never moves anyone toward an edge or across a gap.
     */
    static Optional<Location> pullDestination(FightContext ctx, Location from, Location centre, double maxStep) {
        Vector toward = centre.toVector().subtract(from.toVector()).setY(0);
        double distance = toward.length();
        if (distance < SovereignTuning.PULL_MIN_DISTANCE) {
            return Optional.empty();
        }
        return stepDestination(ctx, from, toward.normalize(),
                Math.min(Math.min(maxStep, SovereignTuning.PULL_STEP_MAX), distance));
    }

    /**
     * Where a push from {@code centre} would put a fighter standing at {@code from}, or empty when it must
     * not happen: the mirror of {@link #pullDestination}, capped at {@link SovereignTuning#PUSH_STEP_MAX} and
     * halved or skipped by the same rules, so an outward push never carries anyone out of the area or over a gap.
     */
    static Optional<Location> pushDestination(FightContext ctx, Location from, Location centre, double maxStep) {
        Vector away = from.toVector().subtract(centre.toVector()).setY(0);
        // Exactly on the centre there is no "away"; any direction beats none, and the clamps still apply.
        Vector direction = away.lengthSquared() < 1.0e-6 ? new Vector(1, 0, 0) : away.normalize();
        return stepDestination(ctx, from, direction, Math.min(maxStep, SovereignTuning.PUSH_STEP_MAX));
    }

    private static Optional<Location> stepDestination(FightContext ctx, Location from, Vector direction, double step) {
        for (int tries = 0; tries <= SovereignTuning.PULL_SHORTEN_TRIES; tries++) {
            Location ground = AttackKit.ground(ctx, from.getX() + direction.getX() * step,
                    from.getZ() + direction.getZ() * step, from.getY());
            if (pullable(ctx, from, ground, direction, step)) {
                Location to = ground.clone();
                // An airborne fighter stays at their height; the pull moves them along the ground only.
                to.setY(Math.max(ground.getY(), from.getY()));
                to.setYaw(from.getYaw());
                to.setPitch(from.getPitch());
                return Optional.of(to);
            }
            step /= 2;
        }
        return Optional.empty();
    }

    private static boolean pullable(FightContext ctx, Location from, Location ground, Vector direction, double step) {
        if (!standable(ctx, ground) || Math.abs(ground.getY() - from.getY()) > SovereignTuning.PULL_MAX_Y_CHANGE) {
            return false;
        }
        for (double along = SovereignTuning.PULL_PATH_SAMPLE; along < step; along += SovereignTuning.PULL_PATH_SAMPLE) {
            Location sample = from.clone().add(direction.clone().multiply(along));
            if (!ctx.area().contains(sample) || !ctx.area().hasGround(sample.getX(), sample.getZ(), from.getY())) {
                return false;
            }
        }
        return true;
    }

    /** Pulls {@code player} one capped step toward {@code centre}; false when {@link #pullDestination} refuses. */
    static boolean pull(FightContext ctx, Player player, Location centre, double maxStep) {
        Optional<Location> to = pullDestination(ctx, player.getLocation(), centre, maxStep);
        to.ifPresent(player::teleport);
        return to.isPresent();
    }

    /** Pushes {@code player} one capped step away from {@code centre}; false when {@link #pushDestination} refuses. */
    static boolean push(FightContext ctx, Player player, Location centre, double maxStep) {
        Optional<Location> to = pushDestination(ctx, player.getLocation(), centre, maxStep);
        to.ifPresent(player::teleport);
        return to.isPresent();
    }
}
