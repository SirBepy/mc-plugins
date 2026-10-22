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
import dev.sirbepy.mc.minibosses.rig.RigMath;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * The Tyrant thrusts its empty gauntlet forward and marks the ground under the fighters. Each circle is
 * warned in orange for its whole warning time and then bursts, a fireball streaking in from the palm,
 * and hurts whoever still stands in it. The circles are fixed where they are marked, so stepping out
 * of one dodges it, and the cast marks a handful per volley and never more than
 * {@link TyrantTuning#BARRAGE_MAX_SPOTS}.
 *
 * <p>Heroic marks more circles with tighter timing and places them ahead of a moving fighter by the
 * distance they cover in {@link TyrantTuning#barrageLeadTicks}, so running in a straight line does
 * not outrun them. Mythic follows with a second volley, marked while the first is still warning, and
 * puts a few of its circles where a fighter dodging their first circle would run to.
 *
 * <p>The attack holds the body still for its whole length. The fireballs are particles: nothing is
 * exploded, ignited or placed in the world.
 */
public final class FlameBarrage implements BossAttack {

    public static final String ID = "flame_barrage";

    private static final Color SPOT_COLOR = Color.fromRGB(255, 140, 30);
    /** Ticks between the embers and ground specks drawn over each circle while it warns. */
    private static final int RISE_EVERY_TICKS = 4;
    private static final int SPECKS_PER_DRAW = 4;
    /** Blocks between the flames of a fireball's streak. */
    private static final double STREAK_SPACING = 0.9;
    /** How high the streak arcs above the straight line from the palm to the circle, in blocks. */
    private static final double STREAK_ARC = 2.0;
    private static final int PALM_EMBER_EVERY_TICKS = 3;

    /** One circle on the ground; {@code landed} stops the embers over it once it has burst. */
    private static final class Mark {
        private final Location spot;
        private boolean landed;

        private Mark(Location spot) {
            this.spot = spot;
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
        float yaw = AttackKit.faceNearestFighter(ctx);
        Map<UUID, Location> before = snapshot(ctx);

        ctx.animator().play("barrage_windup", TyrantTuning.BARRAGE_THRUST_TICKS);
        ctx.effects().sound(ctx.boss().getLocation(), Sound.ENTITY_BLAZE_AMBIENT, 2.0f, 0.5f);

        RunningAttack thrust = Runs.withTick(Runs.pause(TyrantTuning.BARRAGE_THRUST_TICKS),
                age -> palmEmber(ctx, yaw, "barrage_windup", age));
        RunningAttack barrage = Runs.then(thrust, () -> volleys(ctx, yaw, before));
        // Held every tick: nothing else may turn the body while the gauntlet is pointing.
        return Runs.withTick(barrage, age -> AttackKit.face(ctx, yaw));
    }

    private RunningAttack volleys(FightContext ctx, float yaw, Map<UUID, Location> before) {
        Tier tier = ctx.tier();
        double base = TyrantKit.baseDamage(ctx);
        Location palm = palm(ctx, yaw, "barrage_hit");
        ctx.animator().play("barrage_hit", TyrantTuning.BARRAGE_HIT_POSE_TICKS);
        ctx.effects().sound(palm, Sound.ENTITY_BLAZE_SHOOT, 2.0f, 0.5f);

        List<Mark> marks = new ArrayList<>();
        List<StrikeSequence.Step> steps = new ArrayList<>();
        int stagger = TyrantTuning.barrageStaggerTicks(tier);

        int firstCount = Math.min(TyrantTuning.barrageSpots(tier), TyrantTuning.BARRAGE_MAX_SPOTS);
        List<Location> first = aimed(ctx, firstCount, before, TyrantTuning.BARRAGE_THRUST_TICKS);
        Set<UUID> hitByFirst = new HashSet<>();
        for (int i = 0; i < first.size(); i++) {
            Location spot = first.get(i);
            steps.add(new StrikeSequence.Step(i * stagger, c -> strike(c, marks, spot, palm, hitByFirst, base)));
        }

        if (TyrantTuning.hasSecondVolley(tier)) {
            int secondCount = Math.min(TyrantTuning.barrageSpots(tier), TyrantTuning.BARRAGE_MAX_SPOTS - first.size());
            Map<UUID, Location> atMark = snapshot(ctx);
            Supplier<List<Location>> second = once(() -> secondVolley(ctx, first, atMark, secondCount));
            Set<UUID> hitBySecond = new HashSet<>();
            for (int j = 0; j < secondCount; j++) {
                int index = j;
                steps.add(new StrikeSequence.Step(TyrantTuning.BARRAGE_VOLLEY_GAP_TICKS + j * stagger,
                        c -> strike(c, marks, second.get().get(index), palm, hitBySecond, base)));
            }
        }
        RunningAttack strikes = new StrikeSequence(ctx, steps);
        return Runs.recover(Runs.withTick(strikes, age -> rise(ctx, marks, age)), TyrantTuning.BARRAGE_RECOVERY_TICKS);
    }

    private TelegraphedStrike strike(FightContext ctx, List<Mark> marks, Location spot, Location palm,
            Set<UUID> alreadyHit, double base) {
        Mark mark = new Mark(spot);
        marks.add(mark);
        return TelegraphedStrike.start(ctx,
                Telegraph.of(new Shape.Circle(spot, TyrantTuning.BARRAGE_RADIUS), TyrantTuning.barrageWarnTicks(ctx.tier()))
                        .withColor(SPOT_COLOR).withSounds(Sound.ITEM_FIRECHARGE_USE, null),
                hit -> {
                    mark.landed = true;
                    burst(ctx, palm, spot, hit, alreadyHit, base);
                });
    }

    /** Where the fireballs of this cast come from: the model's palm in the recoil pose, or in front of the boss without one. */
    private Location palm(FightContext ctx, float yaw, String pose) {
        Location feet = AttackKit.feet(ctx);
        feet.setYaw(yaw);
        return TyrantKit.anchorOr(ctx, pose, "palm", feet, 1.5 * RigMath.tierSize(ctx.tier()), 2.0);
    }

    // --- choosing the circles ---

    private static Map<UUID, Location> snapshot(FightContext ctx) {
        Map<UUID, Location> at = new HashMap<>();
        for (Player player : ctx.fighters()) {
            at.put(player.getUniqueId(), player.getLocation());
        }
        return at;
    }

    /**
     * {@code count} circles: one on each fighter (in a random order, placed ahead of them where the tier
     * leads), then any beyond the number of fighters scattered near fighters. {@code before} is where
     * everyone stood {@code elapsed} ticks ago, which is how their pace is read.
     */
    private List<Location> aimed(FightContext ctx, int count, Map<UUID, Location> before, int elapsed) {
        List<Player> fighters = TyrantKit.shuffledFighters(ctx);
        List<Location> spots = new ArrayList<>();
        if (fighters.isEmpty()) {
            return spots;
        }
        int lead = TyrantTuning.barrageLeadTicks(ctx.tier());
        for (int i = 0; i < count; i++) {
            Player player = fighters.get(i % fighters.size());
            spots.add(i < fighters.size()
                    ? led(ctx, player, before.get(player.getUniqueId()), elapsed, lead)
                    : ctx.area().randomGroundPoint(ctx.rng(), player.getLocation(), TyrantTuning.BARRAGE_SPREAD));
        }
        return spots;
    }

    /** Where {@code player} will be {@code lead} ticks on at the pace they covered since {@code was}; where they stand for a lead of 0. */
    private Location led(FightContext ctx, Player player, Location was, int elapsed, int lead) {
        Location now = player.getLocation();
        if (lead <= 0 || was == null || elapsed <= 0) {
            return TyrantKit.groundUnder(ctx, now);
        }
        Vector pace = now.toVector().subtract(was.toVector()).setY(0).multiply((double) lead / elapsed);
        if (pace.length() > TyrantTuning.BARRAGE_LEAD_MAX) {
            pace.normalize().multiply(TyrantTuning.BARRAGE_LEAD_MAX);
        }
        return TyrantKit.along(ctx, now, pace.lengthSquared() < 1.0e-9 ? new Vector(1, 0, 0) : pace, pace.length());
    }

    /** The Mythic volley: a few circles where fighters are likely to run to, the rest led onto them as in the first. */
    private List<Location> secondVolley(FightContext ctx, List<Location> first, Map<UUID, Location> atMark, int count) {
        List<Player> fighters = TyrantKit.shuffledFighters(ctx);
        List<Location> spots = new ArrayList<>();
        if (fighters.isEmpty()) {
            // Every step of the volley was built to launch a circle, so the list must be as long as the count.
            for (int i = 0; i < count; i++) {
                spots.add(ctx.area().randomGroundPoint(ctx.rng(), ctx.boss().getLocation(), TyrantTuning.BARRAGE_SPREAD));
            }
            return spots;
        }
        int runSpots = Math.min(TyrantTuning.BARRAGE_RUN_SPOTS, count);
        for (int i = 0; i < runSpots; i++) {
            spots.add(escape(ctx, fighters.get(i % fighters.size()), first, atMark));
        }
        spots.addAll(aimed(ctx, count - runSpots, atMark, TyrantTuning.BARRAGE_VOLLEY_GAP_TICKS));
        return spots;
    }

    /**
     * Where a fighter who sees their circle coming would step: away from the nearest circle of the
     * first volley, or on along their own heading when they stand in the middle of it.
     */
    private Location escape(FightContext ctx, Player player, List<Location> first, Map<UUID, Location> atMark) {
        Location at = player.getLocation();
        Location nearest = first.stream()
                .min((a, b) -> Double.compare(a.distanceSquared(at), b.distanceSquared(at))).orElse(null);
        Vector away = nearest == null ? new Vector() : at.toVector().subtract(nearest.toVector()).setY(0);
        if (away.lengthSquared() < 0.25) {
            Location was = atMark.get(player.getUniqueId());
            away = was == null ? new Vector() : at.toVector().subtract(was.toVector()).setY(0);
        }
        if (away.lengthSquared() < 1.0e-4) {
            double angle = ctx.rng().nextDouble() * Math.PI * 2;
            away = new Vector(Math.cos(angle), 0, Math.sin(angle));
        }
        return TyrantKit.along(ctx, at, away, TyrantTuning.BARRAGE_ESCAPE_DISTANCE);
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

    // --- drawing ---

    /** Embers and orange specks over every circle that has not burst yet. */
    private void rise(FightContext ctx, List<Mark> marks, int age) {
        if (age % RISE_EVERY_TICKS != 0) {
            return;
        }
        // The specks scatter with their own random source so drawing never shifts the fight's attack picks.
        ThreadLocalRandom scatter = ThreadLocalRandom.current();
        for (Mark mark : marks) {
            Location spot = mark.spot;
            if (mark.landed || !ctx.area().contains(spot)) {
                continue;
            }
            ctx.effects().particle(spot.getWorld(), Particle.SMALL_FLAME, spot.getX(), spot.getY() + 0.3, spot.getZ(), 2,
                    TyrantTuning.BARRAGE_RADIUS * 0.4);
            for (int i = 0; i < SPECKS_PER_DRAW; i++) {
                double angle = scatter.nextDouble() * Math.PI * 2;
                double reach = Math.sqrt(scatter.nextDouble()) * TyrantTuning.BARRAGE_RADIUS;
                Location speck = new Location(spot.getWorld(), spot.getX() + Math.cos(angle) * reach, spot.getY() + 0.15,
                        spot.getZ() + Math.sin(angle) * reach);
                if (ctx.area().contains(speck)) {
                    ctx.effects().dust(spot.getWorld(), speck.getX(), speck.getY(), speck.getZ(), SPOT_COLOR, 1.0f);
                }
            }
        }
    }

    /** An ember off the gauntlet while it is held out. */
    private void palmEmber(FightContext ctx, float yaw, String pose, int age) {
        if (age % PALM_EMBER_EVERY_TICKS != 0) {
            return;
        }
        Location palm = palm(ctx, yaw, pose);
        if (ctx.area().contains(palm)) {
            ctx.effects().particle(palm.getWorld(), Particle.FLAME, palm.getX(), palm.getY(), palm.getZ(), 2, 0.15);
        }
    }

    private void burst(FightContext ctx, Location palm, Location spot, List<Player> hit, Set<UUID> alreadyHit, double base) {
        ctx.effects().sound(spot, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.8f);
        streak(ctx, palm, spot);
        if (ctx.area().contains(spot)) {
            ctx.effects().particle(spot.getWorld(), Particle.EXPLOSION, spot.getX(), spot.getY() + 0.5, spot.getZ(), 1, 0.0);
            ctx.effects().particle(spot.getWorld(), Particle.FLAME, spot.getX(), spot.getY() + 0.4, spot.getZ(), 28,
                    TyrantTuning.BARRAGE_RADIUS * 0.5);
            ctx.effects().particle(spot.getWorld(), Particle.LAVA, spot.getX(), spot.getY() + 0.4, spot.getZ(), 6,
                    TyrantTuning.BARRAGE_RADIUS * 0.4);
        }
        for (Player player : hit) {
            if (!alreadyHit.add(player.getUniqueId())) {
                continue; // one player in two overlapping circles is hurt once
            }
            ctx.damage(player, base * TyrantTuning.BARRAGE_DAMAGE_MULTIPLE);
            AttackKit.knockAway(player, spot, ctx.boss().getLocation(), TyrantTuning.BARRAGE_KNOCKBACK_HORIZONTAL,
                    TyrantTuning.BARRAGE_KNOCKBACK_VERTICAL);
            player.setFireTicks(Math.max(player.getFireTicks(), TyrantTuning.BARRAGE_BURN_TICKS));
        }
    }

    /** The fireball's flight: flames along an arc from the palm down to the circle. */
    private void streak(FightContext ctx, Location palm, Location spot) {
        double length = palm.distance(spot);
        int steps = Math.max(1, (int) Math.ceil(length / STREAK_SPACING));
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double x = palm.getX() + (spot.getX() - palm.getX()) * t;
            double y = palm.getY() + (spot.getY() - palm.getY()) * t + Math.sin(Math.PI * t) * STREAK_ARC;
            double z = palm.getZ() + (spot.getZ() - palm.getZ()) * t;
            if (ctx.area().contains(new Location(spot.getWorld(), x, y, z))) {
                ctx.effects().particle(spot.getWorld(), Particle.FLAME, x, y, z, 2, 0.12);
            }
        }
    }
}
