package dev.sirbepy.mc.minibosses.tyrant;

import dev.sirbepy.mc.core.dragon.DragonFighters;
import dev.sirbepy.mc.guild.events.GuardianDefeatedEvent;
import dev.sirbepy.mc.minibosses.arena.GuardianTimedOutEvent;
import dev.sirbepy.mc.minibosses.arena.ArenaRegistry;
import dev.sirbepy.mc.minibosses.engine.BossBrain;
import dev.sirbepy.mc.minibosses.engine.EngineKeys;
import dev.sirbepy.mc.minibosses.engine.FightArea;
import dev.sirbepy.mc.minibosses.engine.GuardianRuntime;
import dev.sirbepy.mc.minibosses.engine.TestFight;
import dev.sirbepy.mc.minibosses.hof.HallOfFame;
import dev.sirbepy.mc.minibosses.kit.RigBodies;
import dev.sirbepy.mc.minibosses.registry.GuardianDef;
import dev.sirbepy.mc.minibosses.registry.GuardianRegistry;
import dev.sirbepy.mc.minibosses.registry.GuardianTierRow;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.rig.RigDefinition;
import dev.sirbepy.mc.minibosses.tyrant.attack.AshenMinions;
import dev.sirbepy.mc.minibosses.tyrant.attack.TyrantPlans;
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
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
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
import java.util.function.Predicate;
import java.util.logging.Logger;

/**
 * Owns the Ashen Tyrant's spawn (with solo/group scaling via {@link TyrantScaling}), fighter
 * tracking, the per-tier attack kit it is started with (see {@link TyrantPlans}), the hit flash of its
 * body, a Fire-Aspect-style burn on every hit it lands, and death handling - loot, the
 * {@code minibosses} Hall of Fame, and the {@code guild} {@code GuardianDefeatedEvent} contract hook.
 * Its model and the Bedrock stand-in are {@link RigBodies}'s.
 *
 * <p>A single {@link WitherSkeleton} stands in for the whole boss: chosen over a
 * {@link org.bukkit.entity.PiglinBrute} because a Wither Skeleton is the mob that actually spawns
 * inside a real Nether Fortress (a Piglin Brute guards Bastion Remnants, a different structure) and
 * is naturally fire-immune, so the Tyrant's own fire attacks never burn it. The rig turns it
 * invisible and scales it to cover the body. Between attacks it keeps its own AI (walking and
 * melee); an attack holds the body still while it winds up. Fire Aspect is applied by hand on every
 * hit the boss lands (see {@link #onDamage}) rather than via an enchanted weapon, since a Wither
 * Skeleton's own natural melee already applies Wither - both read as "a cursed fortress warrior".
 */
public final class TyrantFight implements Listener {

    public static final String GUARDIAN_ID = "ashen_tyrant";

    static final int FIRE_TICKS = 100; // 5 seconds of burning, a Fire-Aspect-I-ish duration

    /** Half the width and the height of the fight area where no arena is registered: the 30 block square the engine defaults to. */
    private static final int FALLBACK_HALF_WIDTH = 15;
    private static final int FALLBACK_HEIGHT = 20;

    private final GuardianRegistry guardians;
    private final DragonFighters fighters;
    private final TyrantLoot loot;
    private final HallOfFame hallOfFame;
    private final Logger logger;
    private final GuardianRuntime runtime;
    private final ArenaRegistry arenas;
    /** The model bodies; with no rig file the Tyrant fights as its plain Wither Skeleton. */
    private final RigBodies bodies;

    private final NamespacedKey guardianKey;
    private final NamespacedKey tierKey;
    private final NamespacedKey testFightKey;
    private final NamespacedKey centerKey;

    private final Map<UUID, BossBar> bossBars = new ConcurrentHashMap<>();

    public TyrantFight(JavaPlugin plugin, GuardianRegistry guardians, DragonFighters fighters, TyrantLoot loot,
            HallOfFame hallOfFame, Logger logger, GuardianRuntime runtime, ArenaRegistry arenas,
            Predicate<UUID> isBedrock) {
        this.guardians = guardians;
        this.fighters = fighters;
        this.loot = loot;
        this.hallOfFame = hallOfFame;
        this.logger = logger;
        this.runtime = runtime;
        this.arenas = arenas;
        this.bodies = new RigBodies(plugin, logger, RigDefinition.load(GUARDIAN_ID, logger), isBedrock);
        this.guardianKey = EngineKeys.guardian(plugin);
        this.tierKey = EngineKeys.guardianTier(plugin);
        this.testFightKey = TestFight.key(plugin);
        this.centerKey = new NamespacedKey(plugin, "spawn_center");
        runtime.register(GUARDIAN_ID, this::resume);
    }

    /** Spawns a fresh Ashen Tyrant at {@code location} fought at {@code tier}; empty (and logged)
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
        double health = TyrantScaling.scaledHealth(row.health(), fighterCount);
        double damage = TyrantScaling.scaledDamage(row.damage(), fighterCount);

        WitherSkeleton tyrant = (WitherSkeleton) location.getWorld().spawnEntity(location, EntityType.WITHER_SKELETON);
        AttributeInstance maxHealth = tyrant.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(health);
        }
        tyrant.setHealth(health);
        AttributeInstance attack = tyrant.getAttribute(Attribute.ATTACK_DAMAGE);
        if (attack != null) {
            attack.setBaseValue(damage);
        }
        // Named for death messages; the nameplate itself stays hidden (the boss bar names it, and the
        // model's invisible Wither Skeleton would otherwise float a tag over nothing).
        tyrant.customName(Component.text("The Ashen Tyrant", NamedTextColor.GRAY));
        tyrant.setCustomNameVisible(false);
        // A boss fight can draw players out of range mid-engagement; it must not despawn under them.
        tyrant.setPersistent(true);

        PersistentDataContainer pdc = tyrant.getPersistentDataContainer();
        pdc.set(guardianKey, PersistentDataType.STRING, def.id());
        pdc.set(tierKey, PersistentDataType.STRING, tier.name());
        // Kept so an arena-less fight keeps the same area after a restart.
        pdc.set(centerKey, PersistentDataType.STRING, location.getX() + "," + location.getY() + "," + location.getZ());

        BossBar bar = Bukkit.createBossBar("The Ashen Tyrant (" + tier.displayName() + ")",
                BarColor.RED, BarStyle.SOLID);
        bar.setProgress(1.0);
        for (Player nearby : nearbyPlayers) {
            bar.addPlayer(nearby);
        }
        bossBars.put(tyrant.getUniqueId(), bar);

        attachBody(runtime.start(tyrant, tier, TyrantPlans.forTier(tier), areaAround(location)));

        return Optional.of(tyrant);
    }

    /** The Tyrant's arena once one is registered, else the default square around where it rose. */
    private FightArea areaAround(Location center) {
        return arenas.get(GUARDIAN_ID).map(FightArea::of)
                .orElseGet(() -> FightArea.around(center, FALLBACK_HALF_WIDTH, FALLBACK_HEIGHT));
    }

    /** Dresses the fight in the model rig. */
    private void attachBody(BossBrain brain) {
        bodies.attach(brain, ctx -> {
        });
    }

    /** A boss found alive after a restart: same tier plan, the area it rose in, and the model rebuilt on its new brain. */
    private Optional<GuardianRuntime.Resumed> resume(LivingEntity boss, Tier tier) {
        return Optional.of(new GuardianRuntime.Resumed(TyrantPlans.forTier(tier), areaAround(storedCenter(boss)), this::attachBody));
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

    /** True for a boss entity this class itself spawned - exposed so {@code TyrantDiscovery} can
     * tell an ordinary wild Wither Skeleton's death (its own rare-drop roll) apart from a real
     * Tyrant fight ending, since both are the same {@link EntityType#WITHER_SKELETON}. */
    public boolean isOurs(LivingEntity entity) {
        return GUARDIAN_ID.equals(entity.getPersistentDataContainer().get(guardianKey, PersistentDataType.STRING));
    }

    private Tier tierOf(LivingEntity entity) {
        String name = entity.getPersistentDataContainer().get(tierKey, PersistentDataType.STRING);
        return name == null ? Tier.NORMAL : Tier.valueOf(name);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.isCancelled()) {
            return;
        }
        if (event instanceof EntityDamageByEntityEvent byEntity && onTheFightsSide(byEntity.getDamager())
                && onTheFightsSide(event.getEntity())) {
            // The boss and its Ashen minions never hurt one another, whatever stray blow or blast lands.
            event.setCancelled(true);
            return;
        }
        if (event.getEntity() instanceof LivingEntity boss && isOurs(boss)) {
            fighters.onDamage(event, boss);
            if (event instanceof EntityDamageByEntityEvent byEntity && boss instanceof Mob mob
                    && byEntity.getDamager() instanceof Player player) {
                // Vanilla targeting for a natural Wither Skeleton is unconditional, but forcing
                // aggro here matches the Sentinel's own convention and keeps both bosses consistent.
                mob.setTarget(player);
            }
            // The event fires before the health drops, so the bar is drawn from what the boss will have left.
            updateBossBar(boss, boss.getHealth() - event.getFinalDamage());
            bodies.hit(boss.getUniqueId());
            return;
        }
        // The other direction: the Tyrant landing a hit on a player gets a Fire-Aspect-style burn,
        // this dispatch's "minimal custom code" stand-in for an enchanted weapon.
        if (event instanceof EntityDamageByEntityEvent byEntity && event.getEntity() instanceof Player victim
                && byEntity.getDamager() instanceof LivingEntity possibleBoss && isOurs(possibleBoss)) {
            victim.setFireTicks(Math.max(victim.getFireTicks(), FIRE_TICKS));
        }
    }

    /** The Tyrant itself or one of the Ashen minions it summoned. */
    private boolean onTheFightsSide(Entity entity) {
        return AshenMinions.isMinion(entity) || (entity instanceof LivingEntity living && isOurs(living));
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
        if (AshenMinions.isMinion(boss)) {
            // A minion is part of the fight, not a reward: no loot, no experience.
            event.getDrops().clear();
            event.setDroppedExp(0);
            return;
        }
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
