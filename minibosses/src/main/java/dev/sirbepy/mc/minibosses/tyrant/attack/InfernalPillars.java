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
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The Tyrant raises a knee and stamps. Where its foot lands, circles are marked on the ground and,
 * after a warning, each erupts in a tall column of fire: whoever is inside is burned, hurt and hopped
 * into the air. The circles are chosen under the fighters at the moment of the stamp and never follow
 * them, and the extra ones are kept apart from each other where there is room, so there is always a
 * way out: nothing here fills the arena.
 *
 * <p>Heroic also sends a line of pillars straight out from the boss's feet, marked one after another
 * so it runs outward. Mythic follows the first wave with a second whose circles sit to the side of the
 * first's, so a step sideways from a circle that just erupted can be a step into the next one.
 *
 * <p>The columns are particles. No fire is placed, no block changes, nothing is spawned.
 */
public final class InfernalPillars implements BossAttack {

    public static final String ID = "infernal_pillars";

    private static final Color FLAME_COLOR = Color.fromRGB(255, 100, 20);
    private static final Color EMBER_COLOR = Color.fromRGB(255, 190, 60);
    /** Ticks between the embers rising over each circle while it warns. */
    private static final int RISE_EVERY_TICKS = 4;
    /** Blocks between the layers of a column. */
    private static final double COLUMN_STEP = 0.5;
    private static final int STOMP_DUST_EVERY_TICKS = 4;

    /** One circle on the ground; {@code landed} stops the embers over it once it has erupted. */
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

    /** The stomp without its body hold, for {@link CleaveStompCombo}, which holds the body through the whole chain. */
    RunningAttack begin(FightContext ctx) {
        float yaw = AttackKit.faceNearestFighter(ctx);
        ctx.animator().play("stomp_windup", TyrantTuning.STOMP_WINDUP_TICKS);
        ctx.effects().sound(ctx.boss().getLocation(), Sound.ENTITY_WITHER_SKELETON_AMBIENT, 2.0f, 0.5f);
        RunningAttack windup = Runs.withTick(Runs.pause(TyrantTuning.STOMP_WINDUP_TICKS), age -> {
            AttackKit.face(ctx, yaw);
            if (age % STOMP_DUST_EVERY_TICKS == 0) {
                Location feet = AttackKit.feet(ctx);
                ctx.effects().particle(feet.getWorld(), Particle.ASH, feet.getX(), feet.getY() + 0.3, feet.getZ(), 4, 1.2);
            }
        });
        return Runs.then(windup, () -> stomp(ctx, yaw));
    }

    private RunningAttack stomp(FightContext ctx, float yaw) {
        Tier tier = ctx.tier();
        double base = TyrantKit.baseDamage(ctx);
        int warn = TyrantTuning.pillarWarnTicks(tier);
        Location feet = AttackKit.feet(ctx);
        feet.setYaw(yaw);
        Location foot = TyrantKit.groundUnder(ctx,
                TyrantKit.anchorOr(ctx, "stomp_hit", "stomp_foot", feet, RigMath.tierSize(tier), 0.0));

        ctx.animator().play("stomp_hit", TyrantTuning.STOMP_HIT_POSE_TICKS);
        ctx.effects().sound(foot, Sound.ENTITY_GENERIC_EXPLODE, 2.0f, 0.6f);
        ctx.effects().sound(foot, Sound.BLOCK_ANVIL_LAND, 1.5f, 0.5f);
        crack(ctx, foot);

        List<Mark> marks = new ArrayList<>();
        List<StrikeSequence.Step> steps = new ArrayList<>();
        Set<UUID> hitByFirst = new HashSet<>();
        int budget = TyrantTuning.PILLAR_MAX_SPOTS;

        List<Location> spots = spots(ctx, Math.min(TyrantTuning.pillarSpots(tier), budget));
        budget -= spots.size();
        for (Location spot : spots) {
            steps.add(new StrikeSequence.Step(0, c -> pillar(c, marks, spot, warn, hitByFirst, base)));
        }

        List<Location> line = line(ctx, feet, Math.min(TyrantTuning.linePillars(tier), budget));
        budget -= line.size();
        for (int i = 0; i < line.size(); i++) {
            Location spot = line.get(i);
            steps.add(new StrikeSequence.Step(i * TyrantTuning.LINE_STEP_TICKS,
                    c -> pillar(c, marks, spot, warn, hitByFirst, base)));
        }

        if (TyrantTuning.hasSecondWave(tier)) {
            Set<UUID> hitBySecond = new HashSet<>();
            int count = Math.min(spots.size(), budget);
            for (int i = 0; i < count; i++) {
                Location beside = beside(ctx, spots.get(i), i);
                // Marked as the first wave erupts: the sequence ticks a strike on the tick it launches it.
                steps.add(new StrikeSequence.Step(warn,
                        c -> pillar(c, marks, beside, TyrantTuning.WAVE_WARN_TICKS, hitBySecond, base)));
            }
        }
        RunningAttack strikes = new StrikeSequence(ctx, steps);
        return Runs.recover(Runs.withTick(strikes, age -> rise(ctx, marks, age)), TyrantTuning.PILLAR_RECOVERY_TICKS);
    }

    private TelegraphedStrike pillar(FightContext ctx, List<Mark> marks, Location spot, int warn, Set<UUID> alreadyHit,
            double base) {
        Mark mark = new Mark(spot);
        marks.add(mark);
        return TelegraphedStrike.start(ctx,
                Telegraph.of(new Shape.Circle(spot, TyrantTuning.PILLAR_RADIUS), warn).withColor(FLAME_COLOR)
                        .withSounds(Sound.BLOCK_FIRE_AMBIENT, null),
                hit -> {
                    mark.landed = true;
                    erupt(ctx, spot, hit, alreadyHit, base);
                });
    }

    // --- choosing the circles ---

    /**
     * {@code count} circles: one under each fighter in a random order, then any beyond the number of
     * fighters scattered near fighters and kept apart from the others where there is room.
     */
    private List<Location> spots(FightContext ctx, int count) {
        List<Player> fighters = TyrantKit.shuffledFighters(ctx);
        List<Location> spots = new ArrayList<>();
        if (fighters.isEmpty()) {
            return spots;
        }
        for (int i = 0; i < count; i++) {
            if (i < fighters.size()) {
                spots.add(TyrantKit.groundUnder(ctx, fighters.get(i).getLocation()));
                continue;
            }
            Player near = fighters.get(ctx.rng().nextInt(fighters.size()));
            Location candidate = null;
            for (int attempt = 0; attempt < TyrantTuning.PILLAR_PLACE_ATTEMPTS; attempt++) {
                candidate = ctx.area().randomGroundPoint(ctx.rng(), near.getLocation(), TyrantTuning.PILLAR_SPREAD);
                if (keepsSpacing(candidate, spots)) {
                    break;
                }
            }
            spots.add(candidate);
        }
        return spots;
    }

    private static boolean keepsSpacing(Location candidate, List<Location> placed) {
        for (Location other : placed) {
            if (Math.hypot(candidate.getX() - other.getX(), candidate.getZ() - other.getZ()) < TyrantTuning.PILLAR_MIN_SPACING) {
                return false;
            }
        }
        return true;
    }

    /** Up to {@code count} circles in a row straight out from the boss, ending where the fight area does. */
    private List<Location> line(FightContext ctx, Location feet, int count) {
        List<Location> line = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Location point = AttackKit.inFront(feet, TyrantTuning.LINE_FIRST_DISTANCE + i * TyrantTuning.LINE_SPACING);
            if (!ctx.area().contains(point)) {
                break;
            }
            line.add(TyrantKit.groundUnder(ctx, point));
        }
        return line;
    }

    /** A second-wave circle: to the side of {@code spot}, as seen from the boss, alternating left and right. */
    private Location beside(FightContext ctx, Location spot, int index) {
        Vector out = spot.toVector().subtract(ctx.boss().getLocation().toVector()).setY(0);
        Vector sideways = new Vector(-out.getZ(), 0, out.getX());
        return TyrantKit.along(ctx, spot, sideways, index % 2 == 0 ? TyrantTuning.WAVE_OFFSET : -TyrantTuning.WAVE_OFFSET);
    }

    // --- drawing ---

    /** Embers rising from every circle that has not erupted yet. */
    private void rise(FightContext ctx, List<Mark> marks, int age) {
        if (age % RISE_EVERY_TICKS != 0) {
            return;
        }
        double lift = 0.2 + (age % 16) * 0.12;
        for (Mark mark : marks) {
            Location spot = mark.spot;
            if (mark.landed || !ctx.area().contains(spot)) {
                continue;
            }
            ctx.effects().particle(spot.getWorld(), Particle.FLAME, spot.getX(), spot.getY() + lift, spot.getZ(), 3,
                    TyrantTuning.PILLAR_RADIUS * 0.4);
            ctx.effects().dust(spot.getWorld(), spot.getX(), spot.getY() + lift, spot.getZ(), EMBER_COLOR, 1.1f);
        }
    }

    /** The ground where the foot lands, flung up; drawn only where the fight area reaches. */
    private void crack(FightContext ctx, Location foot) {
        if (!ctx.area().contains(foot)) {
            return;
        }
        ctx.effects().blockCrack(foot.getWorld(), AttackKit.groundMaterial(ctx, foot), foot.getX(), foot.getY() + 0.2,
                foot.getZ(), 24, 0.8);
        ctx.effects().particle(foot.getWorld(), Particle.EXPLOSION, foot.getX(), foot.getY() + 0.4, foot.getZ(), 1, 0.0);
    }

    private void erupt(FightContext ctx, Location spot, List<Player> hit, Set<UUID> alreadyHit, double base) {
        ctx.effects().sound(spot, Sound.ENTITY_BLAZE_SHOOT, 1.5f, 0.6f);
        ctx.effects().sound(spot, Sound.BLOCK_LAVA_EXTINGUISH, 1.0f, 0.7f);
        column(ctx, spot);
        for (Player player : hit) {
            if (!alreadyHit.add(player.getUniqueId())) {
                continue; // one player in two overlapping circles is hurt once
            }
            ctx.damage(player, base * TyrantTuning.PILLAR_DAMAGE_MULTIPLE);
            player.setVelocity(new Vector(0, TyrantTuning.PILLAR_KNOCKUP, 0));
            player.setFireTicks(Math.max(player.getFireTicks(), TyrantTuning.PILLAR_BURN_TICKS));
        }
    }

    /** A column of fire as tall as {@link TyrantTuning#PILLAR_HEIGHT}, layer by layer, smoke at its top. Particles only. */
    private void column(FightContext ctx, Location spot) {
        if (!ctx.area().contains(spot)) {
            return;
        }
        ctx.effects().blockCrack(spot.getWorld(), Material.MAGMA_BLOCK, spot.getX(), spot.getY() + 0.2, spot.getZ(), 16,
                TyrantTuning.PILLAR_RADIUS * 0.5);
        for (double h = 0.2; h <= TyrantTuning.PILLAR_HEIGHT; h += COLUMN_STEP) {
            ctx.effects().particle(spot.getWorld(), Particle.FLAME, spot.getX(), spot.getY() + h, spot.getZ(), 5,
                    TyrantTuning.PILLAR_RADIUS * 0.4);
            ctx.effects().dust(spot.getWorld(), spot.getX(), spot.getY() + h, spot.getZ(), FLAME_COLOR, 1.4f);
        }
        ctx.effects().particle(spot.getWorld(), Particle.LARGE_SMOKE, spot.getX(), spot.getY() + TyrantTuning.PILLAR_HEIGHT,
                spot.getZ(), 6, 0.6);
    }
}
