package dev.sirbepy.mc.minibosses.tyrant.attack;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.FightTicker;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.PigZombie;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The Ashen minions of one fight: Zombified Piglins (fire immune, and the Nether's own, so they fit
 * the arena and burn nothing) raised by Ashen Summons. They are spawned through the fight's
 * {@link dev.sirbepy.mc.minibosses.engine.FightEntities}, so death, shutdown, a chunk unloading and the
 * stray sweep remove them like any other fight entity, and they outlive the cast that raised them, so
 * they belong to a {@link FightTicker} that ends them: after {@link TyrantTuning#MINION_LIFE_TICKS}, or
 * as soon as nobody is left in the arena.
 *
 * <p>At most {@link TyrantTuning#minionCap} are alive at once, whatever is cast. They carry
 * {@link #TAG} so the Tyrant's listener can keep them from hurting each other or the boss and from
 * dropping anything, and they are never fighters: a fighter is a player.
 */
public final class AshenMinions implements FightTicker {

    /** Scoreboard tag of every minion; the owner boss is the engine's own owner mark on the entity. */
    public static final String TAG = "minibosses.ashen_minion";

    private static final int AMBIENT_EVERY_TICKS = 10;

    private record Minion(Mob mob, long expiresAt) {
    }

    private final FightContext ctx;
    private final List<Minion> minions = new ArrayList<>();
    private long now;

    private AshenMinions(FightContext ctx) {
        this.ctx = ctx;
    }

    /** The minions of this fight, started (and ticking) on first use. */
    public static AshenMinions of(FightContext ctx) {
        return ctx.state(AshenMinions.class, c -> {
            AshenMinions created = new AshenMinions(c);
            c.addTicker(created);
            return created;
        });
    }

    public static boolean isMinion(Entity entity) {
        return entity.getScoreboardTags().contains(TAG);
    }

    /** How many are alive now; one removed from outside (a command, an unloaded chunk) or killed no longer counts. */
    public int live() {
        prune();
        return minions.size();
    }

    /** How many more may be raised before the cap. */
    public int room() {
        return Math.max(0, TyrantTuning.minionCap(ctx.tier()) - live());
    }

    public List<Mob> mobs() {
        prune();
        return minions.stream().map(Minion::mob).toList();
    }

    /** Raises a minion at each of {@code points} in turn until the cap is reached; the ones raised. */
    public List<Mob> spawn(List<Location> points) {
        List<Mob> raised = new ArrayList<>();
        for (Location point : points) {
            if (room() == 0) {
                break;
            }
            PigZombie piglin = ctx.entities().spawn(point, PigZombie.class, this::dress);
            minions.add(new Minion(piglin, now + TyrantTuning.MINION_LIFE_TICKS));
            raised.add(piglin);
            ctx.effects().particle(point.getWorld(), Particle.FLAME, point.getX(), point.getY() + 0.5, point.getZ(), 16, 0.5);
            ctx.effects().sound(point, Sound.ENTITY_BLAZE_SHOOT, 1.0f, 0.6f);
        }
        return raised;
    }

    /** Styles a freshly spawned piglin as an Ashen Husk of this fight: its tag and name, no drops, and the fight's damage and health. */
    void dress(PigZombie piglin) {
        piglin.addScoreboardTag(TAG);
        piglin.customName(Component.text("Ashen Husk", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        piglin.setCustomNameVisible(true);
        piglin.setBaby(false);
        piglin.setAngry(true);
        EntityEquipment equipment = piglin.getEquipment();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            equipment.setDropChance(slot, 0f);
        }
        AttributeInstance attack = piglin.getAttribute(Attribute.ATTACK_DAMAGE);
        if (attack != null) {
            attack.setBaseValue(TyrantKit.baseDamage(ctx) * TyrantTuning.MINION_DAMAGE_MULTIPLE);
        }
        AttributeInstance health = piglin.getAttribute(Attribute.MAX_HEALTH);
        if (health != null) {
            health.setBaseValue(TyrantTuning.minionHealth(ctx.tier()));
            piglin.setHealth(TyrantTuning.minionHealth(ctx.tier()));
        }
    }

    @Override
    public boolean tick() {
        now++;
        prune();
        if (minions.isEmpty()) {
            return false; // kept: the next cast of this fight reuses it
        }
        if (ctx.fighters().isEmpty()) {
            crumbleAll();
            return false;
        }
        for (Minion minion : new ArrayList<>(minions)) {
            if (now >= minion.expiresAt()) {
                crumble(minion);
            }
        }
        if (now % TyrantTuning.MINION_RETARGET_TICKS == 0) {
            minions.forEach(minion -> retarget(minion.mob()));
        }
        if (now % AMBIENT_EVERY_TICKS == 0) {
            for (Minion minion : minions) {
                Location at = minion.mob().getLocation();
                ctx.effects().particle(at.getWorld(), Particle.SMOKE, at.getX(), at.getY() + 1.0, at.getZ(), 2, 0.3);
            }
        }
        return false;
    }

    @Override
    public void close() {
        for (Minion minion : new ArrayList<>(minions)) {
            ctx.entities().despawn(minion.mob());
        }
        minions.clear();
    }

    /** Points a minion at the nearest fighter unless it already has one in the fight; keeps a piglin's anger up so it does not calm down mid-fight. */
    private void retarget(Mob mob) {
        if (mob instanceof PigZombie piglin) {
            piglin.setAngry(true);
        }
        if (mob.getTarget() instanceof Player current && ctx.isEligible(current)) {
            return;
        }
        Location from = mob.getLocation();
        ctx.fighters().stream().min(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(from)))
                .ifPresent(mob::setTarget);
    }

    private void crumbleAll() {
        for (Minion minion : new ArrayList<>(minions)) {
            crumble(minion);
        }
    }

    /** A minion's time is up: it goes in a puff of smoke, and the cap has room again. */
    private void crumble(Minion minion) {
        Location at = minion.mob().getLocation();
        ctx.effects().particle(at.getWorld(), Particle.POOF, at.getX(), at.getY() + 1.0, at.getZ(), 10, 0.4);
        ctx.effects().sound(at, Sound.BLOCK_FIRE_EXTINGUISH, 0.8f, 1.0f);
        ctx.entities().despawn(minion.mob());
        minions.remove(minion);
    }

    /** Forgets minions that died or were removed from outside, so they stop counting against the cap. */
    private void prune() {
        for (Minion minion : new ArrayList<>(minions)) {
            if (!minion.mob().isValid()) {
                ctx.entities().despawn(minion.mob());
                minions.remove(minion);
            }
        }
    }
}
