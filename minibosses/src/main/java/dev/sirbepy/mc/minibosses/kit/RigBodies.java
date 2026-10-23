package dev.sirbepy.mc.minibosses.kit;

import dev.sirbepy.mc.minibosses.engine.BossBrain;
import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.rig.BedrockStandIn;
import dev.sirbepy.mc.minibosses.rig.RigBody;
import dev.sirbepy.mc.minibosses.rig.RigDefinition;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The model bodies of one Guardian's live fights and what hangs off them: dressing a brain in its
 * rig and hit flash, the Bedrock stand-in's hits replayed onto the real boss, and the join refresh.
 * The Guardian's own listener owns the events and calls in here, so every rigged boss behaves the
 * same where a Bedrock player or a late joiner is concerned.
 */
public final class RigBodies {

    private final Plugin plugin;
    private final Logger logger;
    /** Empty when the rig file is missing or malformed: the Guardian then fights as its plain base mob. */
    private final Optional<RigDefinition> rig;
    private final Predicate<UUID> isBedrock;
    /** Live model bodies by boss UUID, for the join refresh and the stand-in hit forwarding. */
    private final Map<UUID, RigBody> bodies = new ConcurrentHashMap<>();
    private final Map<UUID, HitFlash> flashes = new ConcurrentHashMap<>();

    public RigBodies(Plugin plugin, Logger logger, Optional<RigDefinition> rig, Predicate<UUID> isBedrock) {
        this.plugin = plugin;
        this.logger = logger;
        this.rig = rig;
        this.isBedrock = isBedrock;
    }

    /**
     * Dresses the fight in the model rig; a rig that fails to build leaves the plain base mob fighting.
     * {@code prepare} runs first, with or without a rig, for whatever the Guardian must clear from a
     * fight saved mid-attack: a boss that fights as its plain mob wakes up just as stale.
     */
    public void attach(BossBrain brain, Consumer<FightContext> prepare) {
        FightContext ctx = brain.context();
        prepare.accept(ctx);
        // A boss saved mid-attack must not wake up with its AI still held off.
        if (ctx.boss() instanceof Mob mob) {
            ctx.effects().hold(mob, false);
        }
        if (rig.isEmpty()) {
            return;
        }
        try {
            RigBody body = new RigBody(rig.get(), ctx, isBedrock);
            ctx.animator(body);
            bodies.put(ctx.boss().getUniqueId(), body);
            HitFlash flash = new HitFlash(body);
            ctx.addTicker(flash);
            flashes.put(ctx.boss().getUniqueId(), flash);
        } catch (RuntimeException e) {
            logger.log(Level.SEVERE, "Could not build the model of " + ctx.boss().getType() + " " + ctx.boss().getUniqueId()
                    + "; it fights without one", e);
        }
    }

    /** The boss took a hit: its body glows. */
    public void hit(UUID boss) {
        HitFlash flash = flashes.get(boss);
        if (flash != null) {
            flash.hit();
        }
    }

    /** The boss is dead: its body is no longer tracked (the engine removes the displays). */
    public void forget(UUID boss) {
        bodies.remove(boss);
        flashes.remove(boss);
    }

    /**
     * A Bedrock player hits the stand-in they can see: the hit never lands on it, it is replayed as
     * the same player hitting the real boss, so credit, aggro and the boss bar behave as in a Java hit.
     * {@code credit} runs for the real boss and the attacker before the replay.
     */
    public void standInDamaged(EntityDamageEvent event, BiConsumer<LivingEntity, Player> credit) {
        Optional<UUID> owner = BedrockStandIn.ownerOf(plugin, event.getEntity());
        if (owner.isEmpty()) {
            return;
        }
        event.setCancelled(true);
        RigBody body = bodies.get(owner.get());
        // The server sweeps entities it hid from a Java client too, and the stand-in sits on the
        // boss, so a sword sweep at the boss always clips it; replaying that would hit twice.
        if (body == null || !(event instanceof EntityDamageByEntityEvent byEntity)
                || event.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) {
            return;
        }
        Player attacker = playerBehind(byEntity.getDamager());
        LivingEntity boss = body.boss();
        if (attacker != null && boss.isValid() && !boss.isDead()) {
            credit.accept(boss, attacker);
            boss.damage(byEntity.getDamage(), attacker);
        }
    }

    /** The stand-in is a prop: if it dies anyway (a command), it pays nothing. */
    public void standInDied(EntityDeathEvent event) {
        if (event.getEntity().getScoreboardTags().contains(BedrockStandIn.TAG)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        }
    }

    /** Keeps the stand-in hidden from a Java player who logs in mid-fight, and shown to a Bedrock one. */
    public void playerJoined(Player player) {
        // A body whose boss has left the world (chunk unload, removal) no longer needs its entry; its stand-in
        // is not a reason to drop it, since the stand-in respawns itself.
        bodies.values().removeIf(body -> body.released() || !body.boss().isValid());
        flashes.keySet().retainAll(bodies.keySet());
        for (RigBody body : bodies.values()) {
            body.playerJoined(player);
        }
    }

    /** How many live bodies are tracked; tests read it to see a released one was pruned. */
    public int bodyCount() {
        return bodies.size();
    }

    /** The player behind a blow: the attacker themselves, or the shooter of an arrow they loosed. */
    public static Player playerBehind(Entity damager) {
        if (damager instanceof Player player) {
            return player;
        }
        return damager instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter ? shooter : null;
    }
}
