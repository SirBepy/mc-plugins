package dev.sirbepy.mc.minibosses.kit;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.rig.RigBody;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.Comparator;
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
