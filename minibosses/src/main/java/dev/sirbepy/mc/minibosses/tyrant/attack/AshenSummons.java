package dev.sirbepy.mc.minibosses.tyrant.attack;

import dev.sirbepy.mc.minibosses.engine.BossAttack;
import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.kit.AttackKit;
import dev.sirbepy.mc.minibosses.kit.Runs;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.List;

/**
 * The Tyrant throws both arms up and the furnace flares. Rings of embers mark where Ashen minions will
 * rise around the edge of the arena, and when the cast is done they do, up to the tier's cap alive at
 * once ({@link TyrantTuning#minionCap}): a cast at the cap is not started, and a cast with room for
 * one raises one.
 *
 * <p>The minions are {@link AshenMinions}, which outlive the cast: they crumble after
 * {@link TyrantTuning#MINION_LIFE_TICKS}, when the arena empties, and when the fight ends. A cast cut
 * short before they rise leaves nothing behind.
 */
public final class AshenSummons implements BossAttack {

    public static final String ID = "ashen_summons";

    private static final Color RING_COLOR = Color.fromRGB(255, 120, 40);
    private static final int RING_EVERY_TICKS = 4;
    private static final int RING_POINTS = 12;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public int cooldownTicks() {
        return TyrantTuning.SUMMON_COOLDOWN_TICKS;
    }

    /** Not while the minions of an earlier cast fill the cap. */
    @Override
    public boolean canStart(FightContext ctx) {
        return AshenMinions.of(ctx).room() > 0;
    }

    @Override
    public RunningAttack start(FightContext ctx) {
        return Runs.held(ctx, this::begin);
    }

    private RunningAttack begin(FightContext ctx) {
        AshenMinions minions = AshenMinions.of(ctx);
        List<Location> points = risePoints(ctx, Math.min(TyrantTuning.minionsPerCast(ctx.tier()), minions.room()));
        ctx.animator().play("summon", TyrantTuning.SUMMON_CAST_TICKS);
        ctx.effects().sound(ctx.boss().getLocation(), Sound.ENTITY_WITHER_SKELETON_AMBIENT, 2.0f, 0.5f);
        ctx.effects().sound(ctx.boss().getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.5f, 0.5f);
        return new RunningAttack() {
            private int age;
            private boolean cancelled;

            @Override
            public boolean tick() {
                if (cancelled) {
                    return true;
                }
                age++;
                if (age < TyrantTuning.SUMMON_RISE_TICK && age % RING_EVERY_TICKS == 0) {
                    rings(ctx, points, age);
                    flare(ctx);
                }
                if (age == TyrantTuning.SUMMON_RISE_TICK) {
                    minions.spawn(points);
                }
                return age >= TyrantTuning.SUMMON_CAST_TICKS;
            }

            @Override
            public void cancel() {
                // Minions already risen belong to the fight, not to the cast; a cast cut short before then raises none.
                cancelled = true;
            }
        };
    }

    /**
     * {@code count} points on a ring just inside the edge of the fight area, evenly spaced from a random
     * start so the minions come from all sides, each set on the ground.
     */
    private List<Location> risePoints(FightContext ctx, int count) {
        BoundingBox box = ctx.area().box();
        double radius = Math.max(1.0, Math.min(box.getWidthX(), box.getWidthZ()) / 2 - TyrantTuning.SUMMON_EDGE_MARGIN);
        double start = ctx.rng().nextDouble() * Math.PI * 2;
        List<Location> points = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            double angle = start + i * Math.PI * 2 / count;
            double x = box.getCenterX() + Math.cos(angle) * radius;
            double z = box.getCenterZ() + Math.sin(angle) * radius;
            points.add(AttackKit.ground(ctx, x, z, ctx.boss().getLocation().getY()));
        }
        return points;
    }

    /** A ring of embers where each minion will rise: a promise of company, not a danger zone. */
    private void rings(FightContext ctx, List<Location> points, int age) {
        for (Location point : points) {
            if (!ctx.area().contains(point)) {
                continue;
            }
            for (int p = 0; p < RING_POINTS; p++) {
                double angle = Math.PI * 2 * p / RING_POINTS;
                ctx.effects().dust(point.getWorld(), point.getX() + Math.cos(angle) * TyrantTuning.SUMMON_RING_RADIUS,
                        point.getY() + 0.15, point.getZ() + Math.sin(angle) * TyrantTuning.SUMMON_RING_RADIUS, RING_COLOR, 1.0f);
            }
            ctx.effects().particle(point.getWorld(), Particle.SOUL_FIRE_FLAME, point.getX(), point.getY() + 0.3 + (age % 16) * 0.08,
                    point.getZ(), 2, 0.3);
        }
    }

    /** Fire off the furnace while the arms are up. */
    private void flare(FightContext ctx) {
        Location feet = AttackKit.feet(ctx);
        Location furnace = TyrantKit.anchorOr(ctx, "summon", "furnace", feet, 0.5, 2.5);
        if (ctx.area().contains(furnace)) {
            ctx.effects().particle(furnace.getWorld(), Particle.FLAME, furnace.getX(), furnace.getY(), furnace.getZ(), 6, 0.4);
        }
    }
}
