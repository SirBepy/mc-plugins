package dev.sirbepy.mc.minibosses.kit;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.rig.RigBody;
import dev.sirbepy.mc.minibosses.rig.RigMath;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Aiming, rig anchors, ground lookups and knockback shared by every Guardian's attacks. */
public final class AttackKit {

    private AttackKit() {
    }

    /**
     * The boss's own attack damage (already scaled for group size at summon), the base every multiple
     * applies to. {@code fallback} is used when the boss has no attack-damage attribute (a test
     * double); a live mob always has the attribute, so it never decides a real hit.
     */
    public static double baseDamage(FightContext ctx, double fallback) {
        AttributeInstance attack = ctx.boss().getAttribute(Attribute.ATTACK_DAMAGE);
        return attack == null ? fallback : attack.getValue();
    }

    public static Optional<Player> nearestFighter(FightContext ctx) {
        Location from = ctx.boss().getLocation();
        return ctx.fighters().stream().min(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(from)));
    }

    /** Minecraft yaw (0 faces +Z, 90 faces -X) that looks from {@code from} to {@code to}. */
    public static float yawToward(Location from, Location to) {
        return (float) Math.toDegrees(Math.atan2(-(to.getX() - from.getX()), to.getZ() - from.getZ()));
    }

    public static void face(FightContext ctx, float yaw) {
        ctx.boss().setRotation(yaw, 0f);
    }

    /** Turns the boss toward the nearest fighter and returns the yaw it now holds; its current yaw if nobody is in the area. */
    public static float faceNearestFighter(FightContext ctx) {
        float yaw = nearestFighter(ctx).map(p -> yawToward(ctx.boss().getLocation(), p.getLocation()))
                .orElse(ctx.boss().getLocation().getYaw());
        face(ctx, yaw);
        return yaw;
    }

    public static Optional<RigBody> body(FightContext ctx) {
        return ctx.animator() instanceof RigBody body ? Optional.of(body) : Optional.empty();
    }

    /** The boss's feet with its current facing, level. */
    public static Location feet(FightContext ctx) {
        Location feet = body(ctx).map(b -> b.rig().feet()).orElseGet(() -> ctx.boss().getLocation());
        feet.setPitch(0);
        return feet;
    }

    public static Location inFront(Location feet, double distance) {
        double yaw = Math.toRadians(feet.getYaw());
        return feet.clone().add(-Math.sin(yaw) * distance, 0, Math.cos(yaw) * distance);
    }

    public static Location ground(FightContext ctx, double x, double z, double refY) {
        return new Location(ctx.area().world(), x, ctx.area().surfaceY(x, z, refY), z);
    }

    /** The ground under {@code at}. */
    public static Location groundUnder(FightContext ctx, Location at) {
        return ground(ctx, at.getX(), at.getZ(), at.getY());
    }

    /** {@code from} moved {@code distance} blocks along {@code direction} on the ground plane, kept inside the area and set on the ground. */
    public static Location along(FightContext ctx, Location from, Vector direction, double distance) {
        Vector flat = direction.clone().setY(0);
        if (flat.lengthSquared() < 1.0e-9) {
            flat = new Vector(1, 0, 0);
        }
        flat.normalize().multiply(distance);
        Location moved = ctx.area().clamp(from.clone().add(flat));
        return groundUnder(ctx, moved);
    }

    /** The fighters in a random order. */
    public static List<Player> shuffledFighters(FightContext ctx) {
        List<Player> fighters = new ArrayList<>(ctx.fighters());
        Collections.shuffle(fighters, ctx.rng());
        return fighters;
    }

    /**
     * Where {@code anchor} sits in {@code pose} for a body standing at {@code feet}, from the model's
     * own anchor; null for a boss with no model, so the caller picks its own fallback.
     */
    public static Location anchor(FightContext ctx, String pose, String anchor, Location feet) {
        return body(ctx)
                .map(b -> RigMath.anchor(b.rig().definition(), ctx.tier(), pose, anchor, feet))
                .orElse(null);
    }

    /** {@link #anchor}, or {@code height} blocks above a point {@code reach} in front of the boss when it has no model. */
    public static Location anchorOr(FightContext ctx, String pose, String anchor, Location feet, double reach, double height) {
        Location found = anchor(ctx, pose, anchor, feet);
        if (found != null) {
            return found;
        }
        return inFront(feet, reach).add(0, height, 0);
    }

    /** The block under {@code at}, or stone where that chunk is not loaded or the spot is over air: what cracks. */
    public static Material groundMaterial(FightContext ctx, Location at) {
        World world = ctx.area().world();
        int x = at.getBlockX();
        int z = at.getBlockZ();
        if (!world.isChunkLoaded(x >> 4, z >> 4)) {
            return Material.STONE;
        }
        Material under = world.getBlockAt(x, at.getBlockY() - 1, z).getType();
        return under.isSolid() ? under : Material.STONE;
    }

    /** Sends {@code player} away from {@code from} along the ground; away from {@code fallbackFrom} if standing right on {@code from}. */
    public static void knockAway(Player player, Location from, Location fallbackFrom, double horizontal, double vertical) {
        Vector away = player.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (away.lengthSquared() < 1.0e-6) {
            away = player.getLocation().toVector().subtract(fallbackFrom.toVector()).setY(0);
        }
        if (away.lengthSquared() < 1.0e-6) {
            away = new Vector(0, 0, 1);
        }
        push(player, away, horizontal, vertical);
    }

    public static void push(Player player, Vector horizontalDirection, double horizontal, double vertical) {
        Vector velocity = horizontalDirection.clone().setY(0).normalize().multiply(horizontal);
        velocity.setY(vertical);
        player.setVelocity(velocity);
    }
}
