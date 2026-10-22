package dev.sirbepy.mc.minibosses.sovereign;

import com.destroystokyo.paper.entity.ai.MobGoals;
import com.destroystokyo.paper.entity.ai.VanillaGoal;
import com.destroystokyo.paper.event.entity.EndermanAttackPlayerEvent;
import com.destroystokyo.paper.event.entity.EndermanEscapeEvent;
import dev.sirbepy.mc.core.dragon.DragonFighters;
import dev.sirbepy.mc.guild.events.GuardianDefeatedEvent;
import dev.sirbepy.mc.minibosses.arena.GuardianTimedOutEvent;
import dev.sirbepy.mc.minibosses.arena.ArenaRegistry;
import dev.sirbepy.mc.minibosses.engine.BossBrain;
import dev.sirbepy.mc.minibosses.engine.FightEntities;
import dev.sirbepy.mc.minibosses.engine.FightArea;
import dev.sirbepy.mc.minibosses.engine.GuardianRuntime;
import dev.sirbepy.mc.minibosses.engine.TestFight;
import dev.sirbepy.mc.minibosses.hof.HallOfFame;
import dev.sirbepy.mc.minibosses.kit.RigBodies;
import dev.sirbepy.mc.minibosses.kit.ScriptedTeleport;
import dev.sirbepy.mc.minibosses.registry.GuardianDef;
import dev.sirbepy.mc.minibosses.registry.GuardianRegistry;
import dev.sirbepy.mc.minibosses.registry.GuardianTierRow;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.rig.RigDefinition;
import dev.sirbepy.mc.minibosses.sovereign.attack.SovereignBlinks;
import dev.sirbepy.mc.minibosses.sovereign.attack.SovereignDecoys;
import dev.sirbepy.mc.minibosses.sovereign.attack.SovereignPlans;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Owns the Void Sovereign's spawn (with solo/group scaling via {@link SovereignScaling}), fighter
 * tracking, the per-tier attack kit it is started with (see {@link SovereignPlans}), the hit flash of its
 * body, and death handling - loot, the {@code minibosses} Hall of Fame, and the {@code guild}
 * {@code GuardianDefeatedEvent} contract hook. Its model and the Bedrock stand-in are {@link RigBodies}'s.
 *
 * <p>A single {@link Enderman} stands in for the whole boss, the only vanilla mob that natively teleports,
 * which suits a ruler that is never where it was left. The rig turns it invisible and scales it to cover
 * the body. An attack holds the body still while it winds up; between attacks it keeps its own AI.
 *
 * <p>An Enderman's own habits would wreck a scripted fight, so each is switched off here. It teleports at
 * random, when hit, in water or rain and in daylight: every {@link EntityTeleportEvent} of the boss is
 * cancelled unless it is the fight's own blink ({@link ScriptedTeleport}) or brings a boss that has left
 * its area back into it (the arena's leash), and Paper's escape events are cancelled too. It takes and
 * puts down blocks: the pick-up and put-down goals are removed and the block change cancelled. Staring
 * at it makes it angry and freezes it in place: the stare goals are removed, the stare event cancelled,
 * and {@link SovereignAggro} turns it on the nearest fighter instead. Water hurts it: drowning damage
 * is cancelled. And it dodges every projectile, taking nothing and teleporting away: an arrow that hits
 * it is replaced by the same damage dealt as a melee blow from its shooter (see {@link #onProjectileHit}).
 *
 * <p>The False Sovereigns it raises ({@link SovereignDecoys}) stand on Endermen of their own, which get the
 * same treatment and one thing more: no damage ever lands on one, a hit from a fighter dispels it, and it
 * drops nothing, so it is neither a fighter nor a reward (see {@link #onDecoyDamage}).
 *
 * <p>Regression note (this Guardian's own sensitivity, being End-dimension like the Ender Dragon fight):
 * this fight's state (PDC tags, via the generalized {@code core.dragon.DragonFighters}) is fully
 * independent of {@code endfight}'s own End-dimension Ender Dragon fight/arena. Nothing here references
 * {@code endfight}; the Hall of Fame and {@code GuardianDefeatedEvent} wiring reuse the same generalized
 * surfaces the other two Guardians use.
 */
public final class SovereignFight implements Listener {

    public static final String GUARDIAN_ID = "void_sovereign";

    /** Half the width and the height of the fight area where no arena is registered: the 30 block square the engine defaults to. */
    private static final int FALLBACK_HALF_WIDTH = 15;
    private static final int FALLBACK_HEIGHT = 20;

    private final JavaPlugin plugin;
    private final GuardianRegistry guardians;
    private final DragonFighters fighters;
    private final SovereignLoot loot;
    private final HallOfFame hallOfFame;
    private final Logger logger;
    private final GuardianRuntime runtime;
    private final ArenaRegistry arenas;
    /** The model bodies; with no rig file the Sovereign fights as its plain Enderman. */
    private final RigBodies bodies;
    /** A seam: MockBukkit has no mob goals, and a live server always does. */
    private final Supplier<MobGoals> mobGoals;

    private final NamespacedKey guardianKey;
    private final NamespacedKey tierKey;
    private final NamespacedKey testFightKey;
    private final NamespacedKey centerKey;

    private final Map<UUID, BossBar> bossBars = new ConcurrentHashMap<>();

    public SovereignFight(JavaPlugin plugin, GuardianRegistry guardians, DragonFighters fighters, SovereignLoot loot,
            HallOfFame hallOfFame, Logger logger, GuardianRuntime runtime, ArenaRegistry arenas,
            Predicate<UUID> isBedrock) {
        this(plugin, guardians, fighters, loot, hallOfFame, logger, runtime, arenas, isBedrock, Bukkit::getMobGoals);
    }

    public SovereignFight(JavaPlugin plugin, GuardianRegistry guardians, DragonFighters fighters, SovereignLoot loot,
            HallOfFame hallOfFame, Logger logger, GuardianRuntime runtime, ArenaRegistry arenas,
            Predicate<UUID> isBedrock, Supplier<MobGoals> mobGoals) {
        this.plugin = plugin;
        this.guardians = guardians;
        this.fighters = fighters;
        this.loot = loot;
        this.hallOfFame = hallOfFame;
        this.logger = logger;
        this.runtime = runtime;
        this.arenas = arenas;
        this.mobGoals = mobGoals;
        this.bodies = new RigBodies(plugin, logger, RigDefinition.load(GUARDIAN_ID, logger), isBedrock);
        this.guardianKey = new NamespacedKey(plugin, "guardian");
        this.tierKey = new NamespacedKey(plugin, "guardian_tier");
        this.testFightKey = TestFight.key(plugin);
        this.centerKey = new NamespacedKey(plugin, "spawn_center");
        runtime.register(GUARDIAN_ID, this::resume);
    }

    /** Spawns a fresh Void Sovereign at {@code location} fought at {@code tier}; empty (and logged)
     * if the Guardian YAML has not loaded - should never happen once the file ships, but a
     * missing/malformed file must fail safe rather than NPE a summon attempt. */
    public Optional<LivingEntity> spawn(Location location, Tier tier) {
        GuardianDef def = guardians.get(GUARDIAN_ID).orElse(null);
        if (def == null) {
            logger.warning("Cannot spawn " + GUARDIAN_ID + ": its Guardian definition is not loaded.");
            return Optional.empty();
        }
        GuardianTierRow row = def.tiers().get(tier);

        // Fighter count is read once, here, at summon time: whoever is close enough to see the boss
        // bar is close enough to be "in the fight", the same radius used below to add them to it -
        // same convention sentinel.SentinelFight.spawn already established.
        List<Player> nearbyPlayers = new ArrayList<>();
        for (Player nearby : location.getWorld().getPlayers()) {
            if (nearby.getLocation().distanceSquared(location) <= 64 * 64) {
                nearbyPlayers.add(nearby);
            }
        }
        int fighterCount = Math.max(nearbyPlayers.size(), 1);
        double health = SovereignScaling.scaledHealth(row.health(), fighterCount);
        double damage = SovereignScaling.scaledDamage(row.damage(), fighterCount);

        Enderman sovereign = (Enderman) location.getWorld().spawnEntity(location, EntityType.ENDERMAN);
        AttributeInstance maxHealth = sovereign.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(health);
        }
        sovereign.setHealth(health);
        AttributeInstance attack = sovereign.getAttribute(Attribute.ATTACK_DAMAGE);
        if (attack != null) {
            attack.setBaseValue(damage);
        }
        // Named for death messages; the nameplate itself stays hidden (the boss bar names it, and the
        // model's invisible Enderman would otherwise float a tag over nothing).
        sovereign.customName(Component.text("The Void Sovereign", NamedTextColor.DARK_PURPLE));
        sovereign.setCustomNameVisible(false);
        // A boss fight can draw players out of range mid-engagement; it must not despawn under them.
        sovereign.setPersistent(true);

        PersistentDataContainer pdc = sovereign.getPersistentDataContainer();
        pdc.set(guardianKey, PersistentDataType.STRING, def.id());
        pdc.set(tierKey, PersistentDataType.STRING, tier.name());
        // Kept so an arena-less fight keeps the same area after a restart.
        pdc.set(centerKey, PersistentDataType.STRING, location.getX() + "," + location.getY() + "," + location.getZ());

        BossBar bar = Bukkit.createBossBar("The Void Sovereign (" + tier.displayName() + ")",
                BarColor.PURPLE, BarStyle.SOLID);
        bar.setProgress(1.0);
        for (Player nearby : nearbyPlayers) {
            bar.addPlayer(nearby);
        }
        bossBars.put(sovereign.getUniqueId(), bar);

        begin(runtime.start(sovereign, tier, SovereignPlans.forTier(tier), areaAround(location)));

        return Optional.of(sovereign);
    }

    /** The Sovereign's arena once one is registered, else the default square around where it rose. */
    private FightArea areaAround(Location center) {
        return arenas.get(GUARDIAN_ID).map(FightArea::of)
                .orElseGet(() -> FightArea.around(center, FALLBACK_HALF_WIDTH, FALLBACK_HEIGHT));
    }

    /**
     * Gives a fight its Enderman habits off, its aggro and its model. Runs for a fresh boss and for one
     * found alive after a restart alike: mob goals are not saved, so the Enderman's own come back.
     */
    private void begin(BossBrain brain) {
        tame(brain.context().boss());
        brain.context().addTicker(new SovereignAggro(brain.context()));
        brain.context().addTicker(new SovereignBlinks(brain.context()));
        bodies.attach(brain, ctx -> {
        });
    }

    /** Takes away what the Enderman does by itself that the fight must not have: taking blocks, and staring. */
    private void tame(LivingEntity boss) {
        if (!(boss instanceof Enderman enderman)) {
            return;
        }
        MobGoals goals = mobGoals.get();
        goals.removeGoal(enderman, VanillaGoal.ENDERMAN_TAKE_BLOCK);
        goals.removeGoal(enderman, VanillaGoal.ENDERMAN_LEAVE_BLOCK);
        goals.removeGoal(enderman, VanillaGoal.ENDERMAN_FREEZE_WHEN_LOOKED_AT);
        goals.removeGoal(enderman, VanillaGoal.ENDERMAN_LOOK_FOR_PLAYER);
    }

    /** A boss found alive after a restart: same tier plan, the area it rose in, and the model rebuilt on its new brain. */
    private Optional<GuardianRuntime.Resumed> resume(LivingEntity boss, Tier tier) {
        return Optional.of(new GuardianRuntime.Resumed(SovereignPlans.forTier(tier), areaAround(storedCenter(boss)), this::begin));
    }

    private Location storedCenter(LivingEntity boss) {
        String raw = boss.getPersistentDataContainer().get(centerKey, PersistentDataType.STRING);
        if (raw != null) {
            String[] parts = raw.split(",");
            try {
                return new Location(boss.getWorld(), Double.parseDouble(parts[0]), Double.parseDouble(parts[1]),
                        Double.parseDouble(parts[2]));
            } catch (RuntimeException e) {
                logger.fine("Unreadable spawn centre '" + raw + "' on " + boss.getUniqueId() + "; using where it stands.");
            }
        }
        return boss.getLocation();
    }

    /** True for a boss entity this class itself spawned - exposed so {@code SovereignDiscovery}
     * can tell an ordinary wild Enderman's death (its own rare-drop roll) apart from a real
     * Sovereign fight ending, since both are the same {@link EntityType#ENDERMAN}. */
    public boolean isOurs(LivingEntity entity) {
        return GUARDIAN_ID.equals(entity.getPersistentDataContainer().get(guardianKey, PersistentDataType.STRING));
    }

    private boolean ours(Entity entity) {
        return entity instanceof LivingEntity living && isOurs(living);
    }

    private Tier tierOf(LivingEntity entity) {
        String name = entity.getPersistentDataContainer().get(tierKey, PersistentDataType.STRING);
        return name == null ? Tier.NORMAL : Tier.valueOf(name);
    }

    // --- the Enderman's own habits ---

    /**
     * Cancels every teleport of the boss but the fight's own blink. A boss that has strayed out of its
     * area may be brought back into it (the arena's leash does that): returning home is never harmful.
     */
    @EventHandler(ignoreCancelled = true)
    public void onTeleport(EntityTeleportEvent event) {
        if (SovereignDecoys.isDecoy(event.getEntity())) {
            event.setCancelled(true); // a decoy stands where it was raised
            return;
        }
        if (!ours(event.getEntity()) || ScriptedTeleport.is(plugin, event.getEntity())) {
            return;
        }
        boolean returnsHome = runtime.get(event.getEntity().getUniqueId())
                .map(brain -> !brain.context().area().contains(event.getEntity().getLocation())
                        && brain.context().area().contains(event.getTo()))
                .orElse(false);
        if (!returnsHome) {
            event.setCancelled(true);
        }
    }

    /** Paper asks before an Enderman teleports away from water, daylight, a projectile or a critical hit. */
    @EventHandler(ignoreCancelled = true)
    public void onEscape(EndermanEscapeEvent event) {
        if (ours(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    /** Being stared at does not make the Sovereign pick a target; {@link SovereignAggro} does. */
    @EventHandler(ignoreCancelled = true)
    public void onStare(EndermanAttackPlayerEvent event) {
        if (ours(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    /** An Enderman picking up or putting down a block. */
    @EventHandler(ignoreCancelled = true)
    public void onBlockChange(EntityChangeBlockEvent event) {
        if (ours(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    /**
     * A vanilla Enderman dodges every projectile: it takes no damage and teleports away, so an arrow
     * would never hurt it even with the teleport cancelled. The arrow is cancelled and removed and the
     * damage it would have done lands as the shooter's own blow, which the Enderman does not dodge and
     * which the fight credits like any other hit. A projectile loosed by anything but a player is left alone.
     */
    @EventHandler(ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (event.getHitEntity() instanceof LivingEntity decoy && SovereignDecoys.isDecoy(decoy)
                && event.getEntity() instanceof AbstractArrow arrow) {
            // The decoy's Enderman dodges an arrow before any damage event, so the hit is read here.
            if (RigBodies.playerBehind(arrow) != null) {
                event.setCancelled(true);
                arrow.remove();
                dispelDecoy(decoy);
            }
            return;
        }
        if (!(event.getHitEntity() instanceof LivingEntity boss) || !isOurs(boss)
                || !(event.getEntity() instanceof AbstractArrow arrow)) {
            return;
        }
        Player shooter = RigBodies.playerBehind(arrow);
        if (shooter == null) {
            return;
        }
        event.setCancelled(true);
        double damage = arrowDamage(arrow);
        arrow.remove();
        // Credited and provoked here as well as through the damage event the server fires for the blow:
        // both are idempotent, and neither then depends on that event's shape.
        fighters.addFighter(boss.getPersistentDataContainer(), shooter.getUniqueId());
        if (boss instanceof Mob mob) {
            mob.setTarget(shooter);
        }
        boss.damage(damage, shooter);
    }

    /** What vanilla would have dealt: the arrow's damage times its speed rounded up, plus a random extra when critical. A trident is flat. */
    static double arrowDamage(AbstractArrow arrow) {
        if (arrow instanceof Trident) {
            return arrow.getDamage();
        }
        double damage = Math.ceil(arrow.getVelocity().length() * arrow.getDamage());
        return arrow.isCritical() ? damage + ThreadLocalRandom.current().nextInt((int) damage / 2 + 2) : damage;
    }

    // --- the False Sovereigns ---

    /** A decoy is a prop: no damage ever lands on it, and a blow from a fighter dispels it. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDecoyDamage(EntityDamageEvent event) {
        if (!SovereignDecoys.isDecoy(event.getEntity())) {
            return;
        }
        event.setCancelled(true);
        if (event instanceof EntityDamageByEntityEvent byEntity && RigBodies.playerBehind(byEntity.getDamager()) != null) {
            dispelDecoy(event.getEntity());
        }
    }

    /** A decoy killed some other way (a command) pays nothing: no drops and no experience. */
    @EventHandler
    public void onDecoyDeath(EntityDeathEvent event) {
        if (SovereignDecoys.isDecoy(event.getEntity())) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        }
    }

    private void dispelDecoy(Entity decoy) {
        UUID owner = FightEntities.ownerOf(decoy, plugin);
        if (owner != null) {
            runtime.get(owner).ifPresent(brain -> SovereignDecoys.of(brain.context()).dispel(decoy));
        }
    }

    // --- damage, death ---

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.isCancelled()) {
            return;
        }
        if (!(event.getEntity() instanceof LivingEntity boss) || !isOurs(boss)) {
            return;
        }
        if (event.getCause() == EntityDamageEvent.DamageCause.DROWNING) {
            event.setCancelled(true); // water and rain hurt an Enderman; the Sovereign is not hurt by them
            return;
        }
        fighters.onDamage(event, boss);
        if (event instanceof EntityDamageByEntityEvent byEntity && boss instanceof Mob mob
                && byEntity.getDamager() instanceof Player player) {
            // Vanilla Enderman targeting only engages when a player stares at it; force aggro onto
            // whoever hits it instead, the same convention sentinel.SentinelFight/tyrant.TyrantFight
            // already established for their own mobs.
            mob.setTarget(player);
        }
        // The event fires before the health drops, so the bar is drawn from what the boss will have left.
        updateBossBar(boss, boss.getHealth() - event.getFinalDamage());
        bodies.hit(boss.getUniqueId());
    }

    private void updateBossBar(LivingEntity boss, double health) {
        BossBar bar = bossBars.get(boss.getUniqueId());
        AttributeInstance max = boss.getAttribute(Attribute.MAX_HEALTH);
        if (bar != null && max != null && max.getValue() > 0) {
            bar.setProgress(Math.max(0, Math.min(1, health / max.getValue())));
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        LivingEntity boss = event.getEntity();
        if (!isOurs(boss)) {
            return;
        }
        Tier tier = tierOf(boss);
        event.getDrops().clear();
        if (TestFight.is(boss, testFightKey)) {
            // A /guardianadmin test rehearsal pays and records nothing: no loot, no XP, no Hall of Fame,
            // and no GuardianDefeatedEvent (which would credit Guild contracts, kills, tiers and fragments).
            event.setDroppedExp(0);
        } else {
            event.getDrops().addAll(loot.forTier(tier));

            Set<UUID> fighterIds = fighters.fighters(boss);
            hallOfFame.guardianKilled(GUARDIAN_ID, tier, fighterIds, boss.getWorld().getName());
            // A plain Bukkit event, not a direct call: Guild is a softdepend (plugin.yml), so this must
            // not require Guild to be installed - firing to no listener is harmless, same shape as
            // GuardianDefeatedEvent's own javadoc describes.
            Bukkit.getPluginManager().callEvent(new GuardianDefeatedEvent(GUARDIAN_ID, tier.name(), fighterIds));
        }

        BossBar bar = bossBars.remove(boss.getUniqueId());
        if (bar != null) {
            bar.removeAll();
        }
        bodies.forget(boss.getUniqueId());
    }

    /** The arena's hour limit removes the boss without a death event; its bar goes with it. */
    @EventHandler
    public void onTimedOut(GuardianTimedOutEvent event) {
        BossBar bar = bossBars.remove(event.boss());
        if (bar != null) {
            bar.removeAll();
        }
        bodies.forget(event.boss());
    }

    /** A Bedrock player hits the stand-in they can see; the hit is replayed on the real boss (see {@link RigBodies}). */
    @EventHandler(priority = EventPriority.LOW)
    public void onStandInDamage(EntityDamageEvent event) {
        bodies.standInDamaged(event, (boss, attacker) -> {
            // Credited and provoked here as well as through the damage event the server fires for the
            // replayed hit: both are idempotent, and neither then depends on that event's shape.
            fighters.addFighter(boss.getPersistentDataContainer(), attacker.getUniqueId());
            if (boss instanceof Mob mob) {
                mob.setTarget(attacker);
            }
        });
    }

    /** The stand-in is a prop: if it dies anyway (a command), it pays nothing. */
    @EventHandler
    public void onStandInDeath(EntityDeathEvent event) {
        bodies.standInDied(event);
    }

    /** Keeps the stand-in hidden from a Java player who logs in mid-fight, and shown to a Bedrock one. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        bodies.playerJoined(event.getPlayer());
    }

    /** The boss bar of a live fight - exposed for tests, which check who it is showing to. */
    public Optional<BossBar> bossBar(UUID boss) {
        return Optional.ofNullable(bossBars.get(boss));
    }

    /** Who hurt this boss this fight - also exposed for tests, since {@link #onDeath} already uses
     * it internally to feed both the Hall of Fame and the Guild's {@code GuardianDefeatedEvent}. */
    public Set<UUID> fightersOf(LivingEntity boss) {
        return fighters.fighters(boss);
    }
}
