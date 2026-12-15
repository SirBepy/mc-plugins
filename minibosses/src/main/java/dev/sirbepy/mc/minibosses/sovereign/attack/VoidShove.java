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

import java.util.List;

/**
 * The Sovereign's close-range answer to anyone standing at its feet: it plants both fists, a void
 * circle is warned on the ground around its own body, and when it lands everyone inside is hurt and
 * thrown outward. The throw is the capped, area-checked step of {@code SovereignKit.push}, so it never
 * carries anyone over a gap or out of the fight area; where it cannot, the fighter is hurt but stays.
 * Stepping out of the circle during the warning avoids all of it.
 *
 * <p>The attack holds the body still for its whole length. Nothing is placed in the world.
 */
public final class VoidShove implements BossAttack {

    public static final String ID = "void_shove";

    private static final Color SHOVE_COLOR = Color.fromRGB(150, 70, 230);
    private static final Color RING_COLOR = Color.fromRGB(205, 150, 255);
    private static final double RING_SPACING = 0.9;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public RunningAttack start(FightContext ctx) {
        return Runs.held(ctx, this::begin);
    }

    RunningAttack begin(FightContext ctx) {
        Tier tier = ctx.tier();
        int warn = SovereignTuning.shoveWarnTicks(tier);
        double base = SovereignKit.baseDamage(ctx);
        float yaw = AttackKit.faceNearestFighter(ctx);
        Location centre = AttackKit.feet(ctx);
        centre.setYaw(yaw);

        ctx.animator().play("collapse_windup", warn);
        ctx.effects().sound(centre, Sound.ENTITY_WARDEN_SONIC_CHARGE, 2.0f, 0.8f);

        StrikeSequence strikes = new StrikeSequence(ctx, List.of(new StrikeSequence.Step(0, c ->
                TelegraphedStrike.start(c,
                        Telegraph.of(new Shape.Circle(centre, SovereignTuning.SHOVE_RADIUS), warn)
                                .withColor(SHOVE_COLOR).withGrounded(true).withSounds(null, null),
                        hit -> land(c, centre, hit, base)))));
        // Held every tick: nothing else may turn the body while the circle is on the ground.
        return Runs.recover(Runs.withTick(strikes, age -> AttackKit.face(ctx, yaw)), SovereignTuning.SHOVE_RECOVERY_TICKS);
    }

    private void land(FightContext ctx, Location centre, List<Player> hit, double base) {
        ctx.animator().play("collapse_hit", SovereignTuning.SHOVE_RECOVERY_TICKS);
        ctx.effects().sound(centre, Sound.ENTITY_GENERIC_EXPLODE, 2.0f, 0.6f);
        ctx.effects().sound(centre, Sound.ENTITY_ENDERMAN_SCREAM, 1.0f, 0.5f);
        burst(ctx, centre);
        for (Player player : hit) {
            ctx.damage(player, base * SovereignTuning.SHOVE_DAMAGE_MULTIPLE);
            SovereignKit.push(ctx, player, centre, SovereignTuning.SHOVE_PUSH_STEP);
        }
    }

    /** A ring of void dust along the circle's edge and a burst at the boss's feet. */
    private void burst(FightContext ctx, Location centre) {
        if (!ctx.area().contains(centre)) {
            return;
        }
        for (Vector point : new Shape.Circle(centre, SovereignTuning.SHOVE_RADIUS).outline(RING_SPACING)) {
            Location dot = new Location(centre.getWorld(), point.getX(), point.getY(), point.getZ());
            if (ctx.area().contains(dot)) {
                ctx.effects().dust(dot.getWorld(), dot.getX(), dot.getY() + 0.2, dot.getZ(), RING_COLOR, 1.1f);
            }
        }
        ctx.effects().particle(centre.getWorld(), Particle.REVERSE_PORTAL, centre.getX(), centre.getY() + 0.6,
                centre.getZ(), 40, SovereignTuning.SHOVE_RADIUS * 0.3);
    }
}
