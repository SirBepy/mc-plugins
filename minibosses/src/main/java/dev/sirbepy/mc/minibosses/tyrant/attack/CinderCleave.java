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
import java.util.List;

/**
 * The Tyrant turns to the nearest fighter, raises the greatsword behind its head and brings it down
 * across a wide arc in front of it. The arc is warned on the ground for the whole wind-up; stepping
 * behind the boss or out of the arc avoids it, and whoever is caught is thrown back and set burning.
 *
 * <p>Heroic widens the arc and follows the first swing with a second, shorter one aimed at wherever
 * the nearest fighter then stands. Mythic also sends a line of embers straight ahead of the first
 * swing, landing after it, which catches whoever backed away from the arc along the boss's heading;
 * it is low enough to jump.
 *
 * <p>The attack holds the body still for its whole length. Nothing is ever placed in the world: the
 * embers are particles.
 */
public final class CinderCleave implements BossAttack {

    public static final String ID = "cinder_cleave";

    private static final Color ARC_COLOR = Color.fromRGB(240, 120, 30);
    private static final Color LINE_COLOR = Color.fromRGB(235, 60, 40);
    /** Blocks between the flames drawn along the arc's edge at the moment it lands. */
    private static final double FLAME_SPACING = 1.2;
    /** Ticks between embers shed off the raised blade while it winds up. */
    private static final int BLADE_EMBER_EVERY_TICKS = 4;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public RunningAttack start(FightContext ctx) {
        return Runs.held(ctx, this::begin);
    }

    /** The cleave without its body hold, for {@link CleaveStompCombo}, which holds the body through the whole chain. */
    RunningAttack begin(FightContext ctx) {
        Tier tier = ctx.tier();
        int warn = TyrantTuning.cleaveWarnTicks(tier);
        double base = AttackKit.baseDamage(ctx, TyrantTuning.FALLBACK_BASE_DAMAGE);
        float firstYaw = AttackKit.faceNearestFighter(ctx);
        // Read by the per-tick facing hold below: the follow-up swing turns the boss to a new heading.
        float[] heading = {firstYaw};

        ctx.animator().play("cleave_windup", warn);
        ctx.effects().sound(ctx.boss().getLocation(), Sound.ENTITY_WITHER_SKELETON_AMBIENT, 2.0f, 0.5f);

        List<StrikeSequence.Step> steps = new ArrayList<>();
        steps.add(new StrikeSequence.Step(0, c -> swing(c, firstYaw, warn, TyrantTuning.CLEAVE_DAMAGE_MULTIPLE, base)));
        if (TyrantTuning.hasSecondSwing(tier)) {
            int followWarn = TyrantTuning.secondSwingWarnTicks(tier);
            steps.add(new StrikeSequence.Step(warn + TyrantTuning.SECOND_SWING_PAUSE_TICKS, c -> {
                heading[0] = AttackKit.faceNearestFighter(c);
                c.animator().play("cleave_windup", followWarn);
                return swing(c, heading[0], followWarn, TyrantTuning.SECOND_SWING_DAMAGE_MULTIPLE, base);
            }));
        }
        if (tier == Tier.MYTHIC) {
            // One tick after the first impact: the sequence also ticks a strike on the tick it launches it,
            // so the line lands exactly LINE_WARN_TICKS after the arc did.
            steps.add(new StrikeSequence.Step(warn + 1, c -> emberLine(c, firstYaw, base)));
        }
        RunningAttack sequence = Runs.recover(new StrikeSequence(ctx, steps), TyrantTuning.CLEAVE_RECOVERY_TICKS);
        // Held every tick: nothing else may turn the body while an arc is on the ground.
        return Runs.withTick(sequence, age -> {
            AttackKit.face(ctx, heading[0]);
            if (age < warn && age % BLADE_EMBER_EVERY_TICKS == 0) {
                bladeEmber(ctx, heading[0]);
            }
        });
    }

    /** One warned arc in front of the boss at {@code yaw}, landing {@code warn} ticks from now. */
    private TelegraphedStrike swing(FightContext ctx, float yaw, int warn, double multiple, double base) {
        Tier tier = ctx.tier();
        Location origin = AttackKit.feet(ctx);
        origin.setYaw(yaw);
        Shape.Sector arc = new Shape.Sector(origin, yaw, TyrantTuning.cleaveHalfAngle(tier),
                TyrantTuning.CLEAVE_RADIUS * RigMath.tierSize(tier));
        return TelegraphedStrike.start(ctx,
                Telegraph.of(arc, warn).withColor(ARC_COLOR)
                        .withSounds(Sound.ITEM_FIRECHARGE_USE, Sound.ENTITY_PLAYER_ATTACK_SWEEP),
                hit -> land(ctx, arc, hit, multiple, base));
    }

    private void land(FightContext ctx, Shape.Sector arc, List<Player> hit, double multiple, double base) {
        ctx.animator().play("cleave_hit", TyrantTuning.CLEAVE_RECOVERY_TICKS);
        Location origin = arc.origin();
        ctx.effects().sound(origin, Sound.ENTITY_GENERIC_EXPLODE, 2.0f, 0.6f);
        ctx.effects().sound(origin, Sound.BLOCK_ANVIL_LAND, 1.5f, 0.5f);
        flames(ctx, arc);
        bladeStrike(ctx, origin);
        for (Player player : hit) {
            scorch(ctx, player, origin, base * multiple);
        }
    }

    /** The line of embers: from just ahead of the boss, straight along the first swing's heading. */
    private TelegraphedStrike emberLine(FightContext ctx, float yaw, double base) {
        double size = RigMath.tierSize(ctx.tier());
        Location feet = AttackKit.feet(ctx);
        feet.setYaw(yaw);
        Location from = AttackKit.inFront(feet, 1.5 * size);
        Location to = AttackKit.inFront(feet, TyrantTuning.CLEAVE_RADIUS * size + TyrantTuning.LINE_EXTRA_LENGTH);
        Shape.Line line = new Shape.Line(from, to, TyrantTuning.LINE_HALF_WIDTH);
        ctx.effects().sound(from, Sound.ENTITY_BLAZE_SHOOT, 2.0f, 0.5f);
        return TelegraphedStrike.start(ctx,
                Telegraph.of(line, TyrantTuning.LINE_WARN_TICKS).withColor(LINE_COLOR).withGrounded(true)
                        .withSounds(null, null),
                hit -> {
                    ctx.effects().sound(from, Sound.ENTITY_GENERIC_EXPLODE, 2.0f, 0.5f);
                    for (Player player : hit) {
                        scorch(ctx, player, from, base * TyrantTuning.LINE_DAMAGE_MULTIPLE);
                    }
                    flames(ctx, line);
                });
    }

    private void scorch(FightContext ctx, Player player, Location from, double damage) {
        ctx.damage(player, damage);
        AttackKit.knockAway(player, from, ctx.boss().getLocation(), TyrantTuning.CLEAVE_KNOCKBACK_HORIZONTAL,
                TyrantTuning.CLEAVE_KNOCKBACK_VERTICAL);
        player.setFireTicks(Math.max(player.getFireTicks(), TyrantTuning.CLEAVE_BURN_TICKS));
    }

    /** Flames along the edge of {@code shape}; drawn only where the fight area reaches. */
    private void flames(FightContext ctx, Shape shape) {
        for (Vector point : shape.outline(FLAME_SPACING)) {
            Location at = new Location(ctx.area().world(), point.getX(), point.getY(), point.getZ());
            if (ctx.area().contains(at)) {
                double y = ctx.area().surfaceY(point.getX(), point.getZ(), point.getY()) + 0.2;
                ctx.effects().particle(at.getWorld(), Particle.FLAME, point.getX(), y, point.getZ(), 1, 0.15);
            }
        }
    }

    /** Where the blade lands in the hit pose: ash and flame at its tip. */
    private void bladeStrike(FightContext ctx, Location origin) {
        Location tip = bladeTip(ctx, "cleave_hit", origin);
        if (tip != null && ctx.area().contains(tip)) {
            ctx.effects().particle(tip.getWorld(), Particle.FLAME, tip.getX(), tip.getY() + 0.2, tip.getZ(), 12, 0.6);
            ctx.effects().particle(tip.getWorld(), Particle.ASH, tip.getX(), tip.getY() + 0.4, tip.getZ(), 12, 0.8);
        }
    }

    /** An ember off the raised blade while the arc is still warning. */
    private void bladeEmber(FightContext ctx, float yaw) {
        Location feet = AttackKit.feet(ctx);
        feet.setYaw(yaw);
        Location tip = bladeTip(ctx, "cleave_windup", feet);
        if (tip != null && ctx.area().contains(tip)) {
            ctx.effects().particle(tip.getWorld(), Particle.SMALL_FLAME, tip.getX(), tip.getY(), tip.getZ(), 2, 0.2);
        }
    }

    /** The greatsword's tip in {@code pose}, from the model's own anchor; null for a boss with no model. */
    private Location bladeTip(FightContext ctx, String pose, Location feet) {
        return AttackKit.anchor(ctx, pose, "blade_tip", feet);
    }
}
