package dev.sirbepy.mc.minibosses.rig;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;

/**
 * A second copy of a Guardian's model, standing on a mob of its own: the same part displays as the boss
 * (a {@link RigInstance} following the carrier instead of the boss) over an invisible, silent mob of the
 * rig's hitbox kind at the boss's scale, so the copy can be hit where it is seen. The carrier has no AI,
 * no gravity and no collision, a sliver of health, and carries {@link #TAG} so the Guardian's listener can
 * tell it from the boss and from every other mob of its kind.
 *
 * <p>Everything is spawned through the fight's {@code FightEntities}, so the engine's cleanup owns it all;
 * {@link #dispose} is how a copy that ends before the fight does gives it back. The owner calls
 * {@link #tick} once per server tick, since only the boss's own body is ticked by the engine.
 */
public final class RigDouble {

    /** On the carrier, so a listener tells it from the boss and from other mobs of its kind. */
    public static final String TAG = "minibosses.rig_double";

    private final FightContext ctx;
    private final LivingEntity carrier;
    private final RigInstance rig;

    private RigDouble(FightContext ctx, LivingEntity carrier, RigInstance rig) {
        this.ctx = ctx;
        this.carrier = carrier;
        this.rig = rig;
    }

    /** A copy of {@code def}'s model standing at {@code at} (facing its yaw), with {@code health} points of health. */
    public static RigDouble spawn(RigDefinition def, FightContext ctx, Location at, double health) {
        double scale = RigBody.baseScale(def, ctx.tier());
        LivingEntity carrier = ctx.entities().spawn(at, BedrockStandIn.standInClass(def.hitboxEntity()), mob -> {
            mob.addScoreboardTag(TAG);
            mob.setAI(false);
            mob.setSilent(true);
            mob.setCollidable(false);
            mob.setGravity(false);
            mob.setCustomNameVisible(false);
            mob.addPotionEffect(RigBody.INVISIBLE);
            AttributeInstance size = mob.getAttribute(Attribute.SCALE);
            if (size != null) {
                size.setBaseValue(scale);
            }
            AttributeInstance max = mob.getAttribute(Attribute.MAX_HEALTH);
            if (max != null) {
                max.setBaseValue(health);
            }
            mob.setHealth(health);
        });
        return new RigDouble(ctx, carrier, new RigInstance(def, ctx, carrier));
    }

    public LivingEntity carrier() {
        return carrier;
    }

    public RigInstance rig() {
        return rig;
    }

    /** False once the carrier has died, been removed or left a chunk that unloaded. */
    public boolean valid() {
        return carrier.isValid();
    }

    public void tick() {
        rig.tick();
    }

    /** Removes the carrier and every part display. */
    public void dispose() {
        rig.dispose();
        ctx.entities().despawn(carrier);
    }
}
