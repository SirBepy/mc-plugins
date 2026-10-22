package dev.sirbepy.mc.minibosses.tyrant.attack;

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

import java.util.ArrayList;
import java.util.List;

/**
 * The last phase's attack. The Tyrant flings its arms wide, the furnace in its chest swells and glows
 * brighter and brighter, and after a long warning it vents a pulse of heat in every direction.
 *
 * <p>How to avoid it, drawn on the ground for the whole warning: the pulse reaches
 * {@link TyrantTuning#OVERLOAD_RADIUS} blocks out from the boss, shown as a red circle, and it does
 * not reach <em>beyond</em> that circle or <em>into the blue cooling circles</em> drawn inside it. A
 * fighter is safe standing in a cooling circle or outside the red one; everyone else standing in the
 * red is hurt, thrown outward and set burning. Each cooling circle is placed within
 * {@link TyrantTuning#COOL_NEAR_FIGHTER} blocks of a fighter when the warning starts, so there is always
 * one in easy reach, and the warning is long enough to walk to it or out of the circle altogether.
 * The pulse is not interrupted by damage and cannot be jumped: the only answer is where you stand.
 *
 * <p>Mythic follows the first pulse with a second, shorter one that draws fresh cooling circles, so
 * the spot that was safe from the first is not the safe spot from the second.
 *
 * <p>The pulse and its circles are particles. Nothing is ignited or placed in the world.
 */
public final class FurnaceOverload implements BossAttack {

    public static final String ID = "furnace_overload";

    private static final Color NOVA_COLOR = Color.fromRGB(240, 50, 30);
    private static final Color COOL_COLOR = Color.fromRGB(70, 200, 255);
    private static final int GLOW_EVERY_TICKS = 3;
    private static final int MIST_EVERY_TICKS = 4;
    /** Blocks between the rings of flame drawn across the pulse at the moment it lands. */
    private static final double RING_STEP = 2.0;
    private static final double FLAME_SPACING = 1.6;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public int cooldownTicks() {
        return TyrantTuning.OVERLOAD_COOLDOWN_TICKS;
    }

    @Override
    public RunningAttack start(FightContext ctx) {
        return Runs.held(ctx, this::begin);
    }

    private RunningAttack begin(FightContext ctx) {
        Tier tier = ctx.tier();
        double base = TyrantKit.baseDamage(ctx);
        int warn = TyrantTuning.overloadWarnTicks(tier);
        // The boss is held, so the pulse is centred on where it stands now.
        Location centre = AttackKit.feet(ctx);

        // The pose scales the furnace up and stays for the whole attack, the second pulse included.
        int hold = warn + TyrantTuning.OVERLOAD_RECOVERY_TICKS
                + (tier == Tier.MYTHIC ? TyrantTuning.OVERLOAD_SECOND_DELAY_TICKS + TyrantTuning.OVERLOAD_SECOND_WARN_TICKS : 0);
        ctx.animator().play("overload", hold);
        ctx.effects().sound(centre, Sound.BLOCK_BEACON_ACTIVATE, 2.0f, 0.5f);
        ctx.effects().sound(centre, Sound.ENTITY_WITHER_SKELETON_AMBIENT, 2.0f, 0.5f);

        RunningAttack pulses = pulse(ctx, centre, warn, TyrantTuning.OVERLOAD_DAMAGE_MULTIPLE, base);
        if (tier == Tier.MYTHIC) {
            pulses = Runs.then(pulses, () -> Runs.then(Runs.pause(TyrantTuning.OVERLOAD_SECOND_DELAY_TICKS),
                    () -> pulse(ctx, centre, TyrantTuning.OVERLOAD_SECOND_WARN_TICKS,
                            TyrantTuning.OVERLOAD_SECOND_DAMAGE_MULTIPLE, base)));
        }
        RunningAttack recovered = Runs.recover(pulses, TyrantTuning.OVERLOAD_RECOVERY_TICKS);
        return Runs.withTick(recovered, age -> glow(ctx, centre, age, warn));
    }

    /** One pulse: the red circle and its cooling circles drawn for {@code warn} ticks, then the heat. */
    private RunningAttack pulse(FightContext ctx, Location centre, int warn, double multiple, double base) {
        Shape.Circle nova = new Shape.Circle(centre, TyrantTuning.OVERLOAD_RADIUS);
        List<Shape.Circle> cooling = coolingCircles(ctx, centre);

        List<StrikeSequence.Step> steps = new ArrayList<>();
        steps.add(new StrikeSequence.Step(0, c -> TelegraphedStrike.start(c,
                Telegraph.of(nova, warn).withColor(NOVA_COLOR).withSounds(Sound.ENTITY_BLAZE_AMBIENT, null),
                hit -> vent(c, centre, cooling, hit, base * multiple))));
        for (Shape.Circle circle : cooling) {
            steps.add(new StrikeSequence.Step(0, c -> TelegraphedStrike.start(c,
                    Telegraph.of(circle, warn).withColor(COOL_COLOR).withSounds(null, null), hit -> {
                    })));
        }
        return Runs.withTick(new StrikeSequence(ctx, steps), age -> mist(ctx, cooling, age, warn));
    }

    /** A cool mist rising from every cooling circle while the pulse warns, so the safe ground reads at a glance. */
    private void mist(FightContext ctx, List<Shape.Circle> cooling, int age, int warn) {
        if (age >= warn || age % MIST_EVERY_TICKS != 0) {
            return;
        }
        double lift = 0.3 + (age % 16) * 0.1;
        for (Shape.Circle circle : cooling) {
            Location centre = circle.center();
            if (ctx.area().contains(centre)) {
                ctx.effects().particle(centre.getWorld(), Particle.SNOWFLAKE, centre.getX(), centre.getY() + lift,
                        centre.getZ(), 3, TyrantTuning.COOL_RADIUS * 0.45);
            }
        }
    }

    /**
     * The cooling circles of one pulse: each within reach of a fighter (taken in turn, in a random
     * order), pulled to lie wholly inside the pulse and clear of the boss, and kept apart where there is room.
     */
    private List<Shape.Circle> coolingCircles(FightContext ctx, Location centre) {
        List<Player> fighters = TyrantKit.shuffledFighters(ctx);
        List<Shape.Circle> placed = new ArrayList<>();
        int count = TyrantTuning.coolSpots(ctx.tier());
        for (int i = 0; i < count; i++) {
            Location near = fighters.isEmpty() ? centre : fighters.get(i % fighters.size()).getLocation();
            Location candidate = null;
            for (int attempt = 0; attempt < TyrantTuning.COOL_PLACE_ATTEMPTS; attempt++) {
                candidate = insidePulse(ctx, centre, ctx.area().randomGroundPoint(ctx.rng(), near, TyrantTuning.COOL_NEAR_FIGHTER));
                if (keepsSpacing(candidate, placed)) {
                    break;
                }
            }
            placed.add(new Shape.Circle(candidate, TyrantTuning.COOL_RADIUS));
        }
        return placed;
    }

    /** {@code point} pulled along the line from the boss until it is neither on the boss nor too close to the pulse's edge. */
    private Location insidePulse(FightContext ctx, Location centre, Location point) {
        double dx = point.getX() - centre.getX();
        double dz = point.getZ() - centre.getZ();
        double distance = Math.hypot(dx, dz);
        double wanted = Math.max(TyrantTuning.COOL_MIN_DISTANCE, Math.min(TyrantTuning.COOL_MAX_DISTANCE, distance));
        if (distance < 1.0e-6) {
            dx = 1;
            dz = 0;
            distance = 1;
        }
        return AttackKit.ground(ctx, centre.getX() + dx / distance * wanted, centre.getZ() + dz / distance * wanted,
                centre.getY());
    }

    private static boolean keepsSpacing(Location candidate, List<Shape.Circle> placed) {
        for (Shape.Circle other : placed) {
            if (Math.hypot(candidate.getX() - other.center().getX(), candidate.getZ() - other.center().getZ())
                    < TyrantTuning.COOL_MIN_SPACING) {
                return false;
            }
        }
        return true;
    }

    /** The heat lands on everyone in the red circle who is not standing in a cooling circle. */
    private void vent(FightContext ctx, Location centre, List<Shape.Circle> cooling, List<Player> hit, double damage) {
        ctx.effects().sound(centre, Sound.ENTITY_GENERIC_EXPLODE, 2.5f, 0.5f);
        ctx.effects().sound(centre, Sound.ENTITY_BLAZE_SHOOT, 2.0f, 0.5f);
        flames(ctx, centre);
        for (Player player : hit) {
            if (cooling.stream().anyMatch(circle -> circle.contains(player.getLocation()))) {
                continue;
            }
            ctx.damage(player, damage);
            AttackKit.knockAway(player, centre, ctx.boss().getLocation(), TyrantTuning.OVERLOAD_KNOCKBACK_HORIZONTAL,
                    TyrantTuning.OVERLOAD_KNOCKBACK_VERTICAL);
            player.setFireTicks(Math.max(player.getFireTicks(), TyrantTuning.OVERLOAD_BURN_TICKS));
        }
    }

    /** Rings of flame from the boss out to the edge of the pulse, drawn at once; only where the fight area reaches. */
    private void flames(FightContext ctx, Location centre) {
        for (double radius = RING_STEP; radius <= TyrantTuning.OVERLOAD_RADIUS; radius += RING_STEP) {
            for (var point : new Shape.Circle(centre, radius).outline(FLAME_SPACING)) {
                Location at = new Location(centre.getWorld(), point.getX(), point.getY(), point.getZ());
                if (ctx.area().contains(at)) {
                    double y = ctx.area().surfaceY(point.getX(), point.getZ(), point.getY()) + 0.3;
                    ctx.effects().particle(at.getWorld(), Particle.FLAME, point.getX(), y, point.getZ(), 1, 0.15);
                }
            }
        }
    }

    /** The furnace burning brighter as the first warning runs out: embers off the swollen chest, more of them each time. */
    private void glow(FightContext ctx, Location centre, int age, int warn) {
        if (age % GLOW_EVERY_TICKS != 0) {
            return;
        }
        Location furnace = TyrantKit.anchorOr(ctx, "overload", "furnace", centre, 0.5, 2.5);
        if (!ctx.area().contains(furnace)) {
            return;
        }
        int strength = 2 + (int) (10.0 * Math.min(1.0, (double) age / warn));
        ctx.effects().particle(furnace.getWorld(), Particle.FLAME, furnace.getX(), furnace.getY(), furnace.getZ(), strength, 0.5);
        ctx.effects().particle(furnace.getWorld(), Particle.LAVA, furnace.getX(), furnace.getY(), furnace.getZ(), 1, 0.3);
    }
}
