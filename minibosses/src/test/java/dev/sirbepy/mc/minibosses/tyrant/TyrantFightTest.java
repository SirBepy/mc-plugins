package dev.sirbepy.mc.minibosses.tyrant;

import dev.sirbepy.mc.core.dragon.DragonFighters;
import dev.sirbepy.mc.guild.events.GuardianDefeatedEvent;
import dev.sirbepy.mc.minibosses.arena.Arena;
import dev.sirbepy.mc.minibosses.arena.ArenaFights;
import dev.sirbepy.mc.minibosses.arena.ArenaRegistry;
import dev.sirbepy.mc.minibosses.arena.SummonGate;
import dev.sirbepy.mc.minibosses.engine.FightEntities;
import dev.sirbepy.mc.minibosses.engine.GuardianRuntime;
import dev.sirbepy.mc.minibosses.engine.TestFight;
import dev.sirbepy.mc.minibosses.hof.HallOfFame;
import dev.sirbepy.mc.minibosses.kit.MockAttributes;
import dev.sirbepy.mc.minibosses.kit.RecordingEffects;
import dev.sirbepy.mc.minibosses.progress.GuardianKills;
import dev.sirbepy.mc.minibosses.registry.GuardianDef;
import dev.sirbepy.mc.minibosses.registry.GuardianRegistry;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.relic.RelicRanks;
import dev.sirbepy.mc.minibosses.relic.Sigils;
import dev.sirbepy.mc.minibosses.summon.SummonCooldown;
import dev.sirbepy.mc.minibosses.summon.TierPicker;
import dev.sirbepy.mc.minibosses.tyrant.attack.TyrantPlans;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BossBar;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.Action;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.entity.WitherSkeletonMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Coverage for the Ashen Tyrant's fight shell: proves the real shipped
 * {@code guardians/ashen_tyrant.yml} loads with all 3 tiers (not a hand-duplicated copy, same
 * convention as {@code sentinel.SentinelFightTest}), that a spawn is an invisible-ready Wither Skeleton
 * carrying the Guardian's marks with the engine's attack loop started for it, that a fight can be
 * simulated end to end (fighter tracking via the generalized {@code core.dragon.DragonFighters}, a
 * kill dropping the Ashen Core), that solo/group scaling changes the boss's own stats at summon time,
 * that a kill wires into the {@code minibosses} Hall of Fame and fires the {@code guild}
 * {@code GuardianDefeatedEvent}, and that the discovery hook's cooldown blocks a repeat summon. The
 * body, the attacks and the plans have their own tests next to this one.
 */
class TyrantFightTest {

    private static final NamespacedKey KEY = new NamespacedKey("test", "tyrant-fighters");
    private static final Logger LOG = Logger.getLogger("minibosses-test");

    private ServerMock server;
    private PluginMock plugin;
    private WorldMock world;
    private PlayerMock alice;
    private GuardianRegistry guardians;
    private GuardianRuntime runtime;
    private TyrantFight fight;
    private AshenCore ashenCore;
    private HallOfFame hallOfFame;
    private TierPicker picker;
    private ArenaRegistry arenas;
    private SummonGate gate;
    private ArenaFights arenaFights;
    private final RecordingEffects effects = new RecordingEffects();
    private final AtomicLong clock = new AtomicLong(0);

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws IOException {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        world = server.addSimpleWorld("world");
        alice = server.addPlayer("Alice");

        Path guardiansDir = tempDir.resolve("guardians");
        Files.createDirectories(guardiansDir);
        copyBundledTyrantYaml(guardiansDir);
        guardians = new GuardianRegistry(guardiansDir.toFile(), LOG);
        guardians.load();

        ashenCore = new AshenCore(plugin);
        TyrantLoot loot = new TyrantLoot(ashenCore, new RelicRanks(plugin), new Sigils(plugin));
        DragonFighters fighters = new DragonFighters(KEY, clock::get);
        hallOfFame = new HallOfFame(tempDir.toFile(), LOG);
        GuardianKills kills = new GuardianKills(tempDir.toFile(), LOG);
        picker = new TierPicker(guardians, kills);
        arenas = new ArenaRegistry(tempDir.toFile(), LOG, guardians);
        arenaFights = new ArenaFights(plugin, arenas, clock::get);
        gate = new SummonGate(arenas, arenaFights);
        runtime = new GuardianRuntime(plugin, Random::new, effects, player -> true);
        server.getPluginManager().registerEvents(runtime, plugin);
        fight = new TyrantFight(plugin, guardians, fighters, loot, hallOfFame, LOG, runtime, arenas, id -> false);
        server.getPluginManager().registerEvents(fight, plugin);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private void copyBundledTyrantYaml(Path guardiansDir) throws IOException {
        try (InputStream in = Objects.requireNonNull(
                getClass().getResourceAsStream("/guardians/ashen_tyrant.yml"))) {
            Files.copy(in, guardiansDir.resolve("ashen_tyrant.yml"));
        }
    }

    /** The Tyrants in the world; the Bedrock stand-in is a second Wither Skeleton but a fight entity, never a Guardian. */
    private List<WitherSkeleton> tyrants() {
        return world.getEntitiesByClass(WitherSkeleton.class).stream().filter(w -> !FightEntities.isTemp(w)).toList();
    }

    @SuppressWarnings("unchecked")
    private BossBar barOf(LivingEntity boss) throws ReflectiveOperationException {
        Field bars = TyrantFight.class.getDeclaredField("bossBars");
        bars.setAccessible(true);
        return ((Map<UUID, BossBar>) bars.get(fight)).get(boss.getUniqueId());
    }

    @Test
    void theRealGuardianYamlLoadsWithAllThreeTiersAndNoAbilityIds() {
        GuardianDef def = guardians.get("ashen_tyrant").orElseThrow();

        assertEquals("ashen_tyrant", def.id());
        assertEquals("The Ashen Tyrant", def.displayName());
        assertEquals(World.Environment.NETHER, def.dimension());
        assertEquals(3, def.tiers().size());
        assertEquals(140.0, def.tiers().get(Tier.NORMAL).health());
        assertEquals(300.0, def.tiers().get(Tier.HEROIC).health());
        assertEquals(560.0, def.tiers().get(Tier.MYTHIC).health());
        assertEquals(9.0, def.tiers().get(Tier.NORMAL).damage());
        assertEquals(16.0, def.tiers().get(Tier.HEROIC).damage());
        assertEquals(25.0, def.tiers().get(Tier.MYTHIC).damage());
        // The kit is the phase plan; the file's ability lists stay parseable but empty.
        for (Tier tier : Tier.values()) {
            assertEquals(List.of(), def.tiers().get(tier).abilityIds(), tier + " lists no ability ids");
        }
    }

    private LivingEntity spawnNormal() {
        alice.teleport(new Location(world, 0, 64, 0));
        return fight.spawn(new Location(world, 0, 64, 0), Tier.NORMAL).orElseThrow();
    }

    private void melee(LivingEntity boss, double damage) {
        fight.onDamage(new EntityDamageByEntityEvent(alice, boss, EntityDamageEvent.DamageCause.ENTITY_ATTACK,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), damage));
        boss.setHealth(Math.max(0, boss.getHealth() - damage));
    }

    // --- the spawn ---

    @Test
    void aSpawnIsAWitherSkeletonMarkedAsTheTyrantAtItsTierWithTheEngineLoopRunning() {
        LivingEntity boss = spawnNormal();

        assertTrue(boss instanceof WitherSkeleton);
        assertTrue(fight.isOurs(boss));
        var pdc = boss.getPersistentDataContainer();
        assertEquals("ashen_tyrant", pdc.get(new NamespacedKey(plugin, "guardian"), PersistentDataType.STRING));
        assertEquals("NORMAL", pdc.get(new NamespacedKey(plugin, "guardian_tier"), PersistentDataType.STRING));
        assertEquals("0.0,64.0,0.0", pdc.get(new NamespacedKey(plugin, "spawn_center"), PersistentDataType.STRING));
        assertTrue(boss.isPersistent(), "a fight that draws players away must not despawn the boss");
        assertFalse(boss.isCustomNameVisible(), "the boss bar names it, not a tag floating over the model");
        assertTrue(runtime.isRunning(boss.getUniqueId()), "the attack loop starts with the spawn");
        var brain = runtime.get(boss.getUniqueId()).orElseThrow();
        assertEquals(Tier.NORMAL, brain.context().tier());
        assertEquals(3, TyrantPlans.forTier(Tier.NORMAL).phaseCount());
    }

    @Test
    void aSpawnAtEachTierCarriesThatTiersHealthAndTierMark() {
        alice.teleport(new Location(world, 0, 64, 0));
        for (Tier tier : Tier.values()) {
            LivingEntity boss = fight.spawn(new Location(world, 0, 64, 0), tier).orElseThrow();

            assertEquals(guardians.get("ashen_tyrant").orElseThrow().tiers().get(tier).health(), boss.getHealth());
            assertEquals(tier, runtime.get(boss.getUniqueId()).orElseThrow().context().tier());
            assertEquals(tier.name(), boss.getPersistentDataContainer()
                    .get(new NamespacedKey(plugin, "guardian_tier"), PersistentDataType.STRING));
            boss.remove();
            runtime.end(boss.getUniqueId(), "test");
        }
    }

    @Test
    void theBossBarIsTheTyrantsNameAndTierInNetherRed() throws ReflectiveOperationException {
        alice.teleport(new Location(world, 0, 64, 0));
        LivingEntity boss = fight.spawn(new Location(world, 0, 64, 0), Tier.HEROIC).orElseThrow();

        BossBar bar = barOf(boss);

        assertNotNull(bar);
        assertEquals("The Ashen Tyrant (Heroic)", bar.getTitle());
        assertEquals(BarColor.RED, bar.getColor());
        assertEquals(1.0, bar.getProgress());
        assertTrue(bar.getPlayers().contains(alice), "whoever is near sees it");
    }

    @Test
    void theBossBarFollowsTheBossHealthAndGoesOnDeath() throws ReflectiveOperationException {
        LivingEntity boss = spawnNormal();
        // MockBukkit's Wither Skeleton has no max-health attribute; a live one always does.
        MockAttributes.give(boss, Attribute.MAX_HEALTH, 140.0);
        BossBar bar = barOf(boss);

        melee(boss, 70);

        assertEquals(0.5, bar.getProgress(), 1e-9, "70 of 140 health is half the bar");

        fight.onDeath(new EntityDeathEvent(boss,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>()));
        assertTrue(bar.getPlayers().isEmpty(), "the bar is cleared when the boss dies");
        assertEquals(null, barOf(boss));
    }

    @Test
    void withAnArenaTheFightIsHeldInsideItAndWithoutOneAroundWhereItRose() {
        alice.teleport(new Location(world, 5, 64, 5));
        arenas.set(Arena.ofCorners("ashen_tyrant", world, -10, 60, -10, 20, 80, 20));

        LivingEntity boss = fight.spawn(new Location(world, 5, 64, 5), Tier.NORMAL).orElseThrow();

        var area = runtime.get(boss.getUniqueId()).orElseThrow().context().area();
        assertTrue(area.contains(new Location(world, 19, 70, 19)));
        assertFalse(area.contains(new Location(world, 21, 70, 5)), "the arena's box, not the 30 block square");
    }

    // --- fighters, loot, burn ---

    @Test
    void aFightTracksFighters() {
        LivingEntity boss = spawnNormal();
        assertEquals(140.0, boss.getHealth());

        melee(boss, 40);
        melee(boss, 40); // 140 -> 60: the old one-shot half-health abilities used to fire here

        assertEquals(Set.of(alice.getUniqueId()), fight.fightersOf(boss));
        assertEquals(0, world.getEntitiesByClass(org.bukkit.entity.Blaze.class).size(),
                "the retired half-health blaze summon must not fire");
    }

    @Test
    void aHitMakesTheBossTurnOnWhoeverStruckIt() {
        LivingEntity boss = spawnNormal();

        melee(boss, 5);

        assertEquals(alice, ((org.bukkit.entity.Mob) boss).getTarget());
    }

    @Test
    void aHitMakesTheBodyGlowRedForAMoment() {
        LivingEntity boss = spawnNormal();
        var displays = world.getEntitiesByClass(org.bukkit.entity.ItemDisplay.class);
        assertFalse(displays.isEmpty());
        assertTrue(displays.stream().noneMatch(org.bukkit.entity.Display::isGlowing));

        melee(boss, 5);

        assertTrue(displays.stream().allMatch(org.bukkit.entity.Display::isGlowing), "every part glows");
        for (int i = 0; i < dev.sirbepy.mc.minibosses.kit.HitFlash.TICKS; i++) {
            runtime.tick();
        }
        assertTrue(displays.stream().noneMatch(org.bukkit.entity.Display::isGlowing), "and it fades");
    }

    @Test
    void aCancelledHitDoesNotCountAsAFighter() {
        LivingEntity boss = spawnNormal();

        EntityDamageByEntityEvent cancelled = new EntityDamageByEntityEvent(alice, boss,
                EntityDamageEvent.DamageCause.ENTITY_ATTACK,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), 100);
        cancelled.setCancelled(true);
        fight.onDamage(cancelled);

        assertEquals(Set.of(), fight.fightersOf(boss),
                "a cancelled hit must never credit its attacker as a fighter");
    }

    @Test
    void theTyrantIgnitesAPlayerItHitsFireAspectStyle() {
        LivingEntity boss = spawnNormal();
        assertTrue(alice.getFireTicks() < TyrantFight.FIRE_TICKS, "no burn before the Tyrant lands a hit");

        fight.onDamage(new EntityDamageByEntityEvent(boss, alice, EntityDamageEvent.DamageCause.ENTITY_ATTACK,
                DamageSource.builder(DamageType.MOB_ATTACK).withDirectEntity(boss).build(), 9.0));

        assertTrue(alice.getFireTicks() >= TyrantFight.FIRE_TICKS,
                "the Tyrant's hit must apply a Fire-Aspect-style burn to the player it struck");
    }

    @Test
    void aNormalTierKillDropsTheAshenCore() {
        LivingEntity boss = spawnNormal();
        EntityDeathEvent death = new EntityDeathEvent(boss,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>());

        fight.onDeath(death);

        assertTrue(death.getDrops().stream().anyMatch(ashenCore::isAshenCore),
                "a Normal-tier kill must drop the Ashen Core relic");
    }

    @Test
    void aHeroicKillDropsOneAshenSigilAndAMythicKillTwoPlusAMythicOneThroughTheFightsOwnDeathHandler() {
        Sigils sigils = new Sigils(plugin);
        for (Tier tier : new Tier[] {Tier.HEROIC, Tier.MYTHIC}) {
            alice.teleport(new Location(world, 0, 64, 0));
            LivingEntity boss = fight.spawn(new Location(world, 0, 64, 0), tier).orElseThrow();
            EntityDeathEvent death = new EntityDeathEvent(boss,
                    DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>());

            fight.onDeath(death);

            int heroic = death.getDrops().stream().filter(d -> sigils.is(d, TyrantFight.GUARDIAN_ID, Tier.HEROIC))
                    .mapToInt(ItemStack::getAmount).sum();
            int mythic = death.getDrops().stream().filter(d -> sigils.is(d, TyrantFight.GUARDIAN_ID, Tier.MYTHIC))
                    .mapToInt(ItemStack::getAmount).sum();
            assertEquals(tier == Tier.HEROIC ? 1 : 2, heroic, tier + " Ashen Sigils");
            assertEquals(tier == Tier.HEROIC ? 0 : 1, mythic, tier + " Mythic Ashen Sigils");
            assertTrue(death.getDrops().stream().anyMatch(ashenCore::isAshenCore), "and the Core, as before");
            runtime.shutdown();
            world.getEntities().stream().filter(e -> !(e instanceof org.bukkit.entity.Player)).forEach(Entity::remove);
        }
    }

    @Test
    void aTestRehearsalDropsNoSigilsEither() {
        LivingEntity boss = fight.spawn(new Location(world, 0, 64, 0), Tier.MYTHIC).orElseThrow();
        TestFight.mark(boss, TestFight.key(plugin));
        EntityDeathEvent death = new EntityDeathEvent(boss,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>());

        fight.onDeath(death);

        assertTrue(death.getDrops().isEmpty());
    }

    @Test
    void theAshenCoreGrantsFireResistanceOnlyWhileHeldInTheOffHand() {
        ItemStack relic = ashenCore.create();
        alice.getInventory().setItemInOffHand(relic);

        ashenCore.tick(alice);
        assertTrue(alice.hasPotionEffect(org.bukkit.potion.PotionEffectType.FIRE_RESISTANCE));

        alice.getInventory().setItemInOffHand(null);
        alice.removePotionEffect(org.bukkit.potion.PotionEffectType.FIRE_RESISTANCE);
        ashenCore.tick(alice);
        assertTrue(!alice.hasPotionEffect(org.bukkit.potion.PotionEffectType.FIRE_RESISTANCE),
                "no relic held, no passive effect");
    }

    // --- Solo/group scaling (TyrantScaling) ---

    @Test
    void aSoloFighterLeavesHealthAtTheTierBaseline() {
        alice.teleport(new Location(world, 0, 64, 0));
        LivingEntity boss = fight.spawn(new Location(world, 0, 64, 0), Tier.NORMAL).orElseThrow();

        assertEquals(140.0, boss.getHealth());
    }

    @Test
    void aSecondNearbyFighterScalesHealthUp() {
        alice.teleport(new Location(world, 0, 64, 0));
        PlayerMock bob = server.addPlayer("Bob");
        bob.teleport(new Location(world, 2, 64, 2));

        LivingEntity boss = fight.spawn(new Location(world, 0, 64, 0), Tier.NORMAL).orElseThrow();

        // TyrantScaling: +50% health per fighter beyond the first -> 2 nearby fighters means 1.5x
        // the Normal baseline's 140 health. (ATTACK_DAMAGE is also scaled the same way in
        // TyrantFight.spawn, but MockBukkit's WitherSkeleton exposes no ATTACK_DAMAGE
        // AttributeInstance to assert against - TyrantFight already treats a missing attribute as
        // a no-op, same null-guard precedent sentinel.SentinelFight already established.)
        assertEquals(210.0, boss.getHealth(), 0.0001, "2 nearby fighters must scale health up from the solo baseline");
    }

    @Test
    void scaledDamageIsAppliedWhenTheAttributeIsAvailable() {
        // TyrantScaling itself, independent of whatever attributes MockBukkit's WitherSkeleton
        // exposes: proves the formula TyrantFight.spawn feeds into Attribute.ATTACK_DAMAGE is correct.
        assertEquals(9.0, TyrantScaling.scaledDamage(9.0, 1), 0.0001);
        assertEquals(10.8, TyrantScaling.scaledDamage(9.0, 2), 0.0001);
    }

    // --- Hall of Fame + Guild contract wiring ---

    @Test
    void aTestFightBossDropsNothingRecordsNothingAndFiresNoDefeatedEvent() {
        LivingEntity boss = spawnNormal();
        melee(boss, 1);
        TestFight.mark(boss, TestFight.key(plugin));
        List<GuardianDefeatedEvent> captured = new ArrayList<>();
        server.getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void onGuardianDefeated(GuardianDefeatedEvent event) {
                captured.add(event);
            }
        }, plugin);
        EntityDeathEvent death = new EntityDeathEvent(boss,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>());
        death.setDroppedExp(40);

        fight.onDeath(death);

        assertTrue(death.getDrops().isEmpty(), "a /guardianadmin test rehearsal drops nothing");
        assertEquals(0, death.getDroppedExp());
        assertFalse(hallOfFame.done(TyrantFight.GUARDIAN_ID, HallOfFame.Slot.FIRST_KILL));
        assertTrue(captured.isEmpty());
    }

    @Test
    void aNormalKillRecordsTheFirstEverHallOfFameEntry() {
        LivingEntity boss = spawnNormal();
        melee(boss, 1); // registers Alice as a fighter via DragonFighters, without killing the boss
        EntityDeathEvent death = new EntityDeathEvent(boss,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>());

        fight.onDeath(death);

        assertTrue(hallOfFame.done(TyrantFight.GUARDIAN_ID, HallOfFame.Slot.FIRST_KILL));
        assertEquals(Map.of(alice.getUniqueId(), "Alice"),
                hallOfFame.party(TyrantFight.GUARDIAN_ID, HallOfFame.Slot.FIRST_KILL));
    }

    @Test
    void aMythicKillRecordsBothFirstKillAndFirstMythicHallOfFameSlots() {
        alice.teleport(new Location(world, 0, 64, 0));
        LivingEntity boss = fight.spawn(new Location(world, 0, 64, 0), Tier.MYTHIC).orElseThrow();
        melee(boss, 1);
        EntityDeathEvent death = new EntityDeathEvent(boss,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>());

        fight.onDeath(death);

        assertTrue(hallOfFame.done(TyrantFight.GUARDIAN_ID, HallOfFame.Slot.FIRST_KILL));
        assertTrue(hallOfFame.done(TyrantFight.GUARDIAN_ID, HallOfFame.Slot.FIRST_MYTHIC));
    }

    @Test
    void aKillFiresTheGuildGuardianDefeatedEventWithTheRightShape() {
        LivingEntity boss = spawnNormal();
        melee(boss, 1);
        List<GuardianDefeatedEvent> captured = new ArrayList<>();
        server.getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void onGuardianDefeated(GuardianDefeatedEvent event) {
                captured.add(event);
            }
        }, plugin);
        EntityDeathEvent death = new EntityDeathEvent(boss,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>());

        fight.onDeath(death);

        assertEquals(1, captured.size(), "a Guardian kill must fire exactly one GuardianDefeatedEvent");
        GuardianDefeatedEvent event = captured.get(0);
        assertEquals(TyrantFight.GUARDIAN_ID, event.guardianId());
        assertEquals(Tier.NORMAL.name(), event.tier());
        assertEquals(Set.of(alice.getUniqueId()), event.fighterIds());
    }

    @Test
    void aDeathEndsTheFightAndLeavesNothingBehind() {
        LivingEntity boss = spawnNormal();
        assertFalse(world.getEntitiesByClass(org.bukkit.entity.ItemDisplay.class).isEmpty());

        server.getPluginManager().callEvent(new EntityDeathEvent(boss,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>()));

        assertFalse(runtime.isRunning(boss.getUniqueId()));
        assertTrue(world.getEntitiesByClass(org.bukkit.entity.ItemDisplay.class).isEmpty(), "the model goes with the boss");
        assertTrue(world.getEntitiesByClass(WitherSkeleton.class).stream().noneMatch(FightEntities::isTemp),
                "and so does the Bedrock stand-in");
    }

    // --- Discovery hook: rare drop + cooldown-gated summon ---

    @Test
    void discoveryCooldownBlocksARepeatSummonWithinTheWindow() {
        SummonCooldown cooldown = new SummonCooldown(TyrantDiscovery.COOLDOWN_MILLIS, clock::get);
        TyrantDiscovery discovery = new TyrantDiscovery(plugin, fight, cooldown, new Random(0), picker, gate);

        ItemStack ember = discovery.createEmber();
        alice.getInventory().setItemInMainHand(ember);
        alice.teleport(new Location(world, 5, 64, 5));
        // Nether and End Guardians only rise in their arena.
        arenas.set(Arena.ofCorners(TyrantFight.GUARDIAN_ID, world, -10, 60, -10, 20, 80, 20));

        discovery.summon(alice, Tier.NORMAL);
        assertEquals(1, tyrants().size(), "the first summon within cooldown must spawn a Tyrant");

        // Give Alice a second ember and try again immediately: must be refused by the cooldown.
        ItemStack secondEmber = discovery.createEmber();
        alice.getInventory().setItemInMainHand(secondEmber);
        discovery.summon(alice, Tier.NORMAL);
        assertEquals(1, tyrants().size(), "a repeat summon inside the cooldown window must not spawn a second Tyrant");
        assertEquals(1, secondEmber.getAmount(), "a refused summon must not consume the ember");

        // Past the cooldown, the arena still refuses while its first Tyrant lives; once it is gone the
        // fight ends on the next tick and a new summon works again.
        clock.addAndGet(TyrantDiscovery.COOLDOWN_MILLIS + 1);
        discovery.summon(alice, Tier.NORMAL);
        assertEquals(1, tyrants().size(), "a busy arena refuses a second Tyrant");
        tyrants().forEach(org.bukkit.entity.Entity::remove);
        arenaFights.tick();
        discovery.summon(alice, Tier.NORMAL);
        assertEquals(1, tyrants().size(),
                "once the cooldown has elapsed and the arena is free, the summon must work again");
    }

    @Test
    void killingAWildWitherSkeletonHasAChanceToDropAnAshenEmberButNotTheRealTyrantNorItsStandIn() {
        SummonCooldown cooldown = new SummonCooldown(TyrantDiscovery.COOLDOWN_MILLIS, clock::get);
        // A Random seeded to always roll inside the drop chance window.
        TyrantDiscovery discovery = new TyrantDiscovery(plugin, fight, cooldown, new Random() {
            @Override
            public double nextDouble() {
                return 0.0;
            }
        }, picker, gate);

        alice.teleport(new Location(world, 0, 64, 0));
        WitherSkeletonMock wild = (WitherSkeletonMock) world.spawnEntity(new Location(world, 1, 64, 1),
                org.bukkit.entity.EntityType.WITHER_SKELETON);
        wild.setKiller(alice);
        discovery.onWitherSkeletonKilled(new EntityDeathEvent(wild,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>()));

        assertTrue(alice.getInventory().contains(org.bukkit.Material.FIRE_CHARGE),
                "the roll inside the drop chance must grant an Ashen Ember");
        ItemStack found = alice.getInventory().all(org.bukkit.Material.FIRE_CHARGE).values().iterator().next();
        assertTrue(discovery.isEmber(found));

        // The real Tyrant boss (tagged by TyrantFight.spawn) must never roll this drop on its own death.
        alice.getInventory().clear();
        LivingEntity boss = spawnNormal();
        discovery.onWitherSkeletonKilled(new EntityDeathEvent(boss,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>()));
        assertTrue(!alice.getInventory().contains(org.bukkit.Material.FIRE_CHARGE),
                "the real Tyrant's own death must never also roll an Ashen Ember");

        // Nor may its Bedrock stand-in, which is also a Wither Skeleton, if a command kills it.
        WitherSkeleton standIn = world.getEntitiesByClass(WitherSkeleton.class).stream()
                .filter(FightEntities::isTemp).findFirst().orElseThrow();
        ((WitherSkeletonMock) standIn).setKiller(alice);
        discovery.onWitherSkeletonKilled(new EntityDeathEvent(standIn,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>()));
        assertTrue(!alice.getInventory().contains(org.bukkit.Material.FIRE_CHARGE),
                "the stand-in's death must not roll an Ashen Ember either");
    }

    // --- Summon item: right-click opens the tier picker, behind the cooldown and the arena rules ---

    private PlayerInteractEvent tyrantClick(Action action, EquipmentSlot hand, ItemStack item) {
        return new PlayerInteractEvent(alice, action, item, world.getBlockAt(0, 63, 0), org.bukkit.block.BlockFace.UP, hand);
    }

    private boolean tierPickerOpen() {
        var top = alice.getOpenInventory().getTopInventory();
        return top != null && top.getHolder() instanceof dev.sirbepy.mc.core.gui.Menu;
    }

    /** Everything still queued for Alice as one plain string; drains the queue. */
    private String drainedMessages() {
        StringBuilder all = new StringBuilder();
        net.kyori.adventure.text.Component line;
        while ((line = alice.nextComponentMessage()) != null) {
            all.append(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(line)).append('\n');
        }
        return all.toString();
    }

    private TyrantDiscovery tyrantDiscovery() {
        return new TyrantDiscovery(plugin, fight, new SummonCooldown(TyrantDiscovery.COOLDOWN_MILLIS, clock::get),
                new Random(0), picker, gate);
    }

    @Test
    void rightClickingEmberInItsArenaOpensTheTierPickerWithoutSpendingIt() {
        TyrantDiscovery discovery = tyrantDiscovery();
        arenas.set(Arena.ofCorners(TyrantFight.GUARDIAN_ID, world, -10, 60, -10, 20, 80, 20));
        ItemStack item = discovery.createEmber();
        alice.getInventory().setItemInMainHand(item);
        alice.teleport(new Location(world, 5, 64, 5));
        PlayerInteractEvent click = tyrantClick(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND, item);

        discovery.onEmberUsed(click);

        assertTrue(click.isCancelled(), "the click must not also place or use the item");
        assertTrue(tierPickerOpen(), "right-clicking the item must open the tier picker");
        assertEquals(1, item.getAmount(), "opening the picker must not spend the item");
        assertTrue(tyrants().isEmpty());
    }

    @Test
    void rightClickingEmberBeforeItsArenaIsSetOpensNothingAndSaysItsGroundIsNotReady() {
        TyrantDiscovery discovery = tyrantDiscovery();
        ItemStack item = discovery.createEmber();
        alice.getInventory().setItemInMainHand(item);

        discovery.onEmberUsed(tyrantClick(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND, item));

        assertFalse(tierPickerOpen(), "a Nether or End Guardian cannot rise before its arena exists");
        assertTrue(drainedMessages().contains("The ember stays cold."));
        assertEquals(1, item.getAmount());
    }

    @Test
    void rightClickingEmberOutsideItsArenaOpensNothingAndGivesTheWrongPlaceHint() {
        TyrantDiscovery discovery = tyrantDiscovery();
        arenas.set(Arena.ofCorners(TyrantFight.GUARDIAN_ID, world, 100, 60, 100, 120, 80, 120));
        ItemStack item = discovery.createEmber();
        alice.getInventory().setItemInMainHand(item);
        alice.teleport(new Location(world, 0, 64, 0));

        discovery.onEmberUsed(tyrantClick(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND, item));

        assertFalse(tierPickerOpen());
        assertTrue(drainedMessages().contains("The ember gutters out."));
    }

    @Test
    void rightClickingEmberOnCooldownOpensNothingAndSaysHowLongIsLeft() {
        SummonCooldown cooldown = new SummonCooldown(TyrantDiscovery.COOLDOWN_MILLIS, clock::get);
        TyrantDiscovery discovery = new TyrantDiscovery(plugin, fight, cooldown, new Random(0), picker, gate);
        arenas.set(Arena.ofCorners(TyrantFight.GUARDIAN_ID, world, -10, 60, -10, 20, 80, 20));
        cooldown.tryConsume(alice.getUniqueId());
        alice.teleport(new Location(world, 5, 64, 5));
        ItemStack item = discovery.createEmber();
        alice.getInventory().setItemInMainHand(item);

        discovery.onEmberUsed(tyrantClick(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND, item));

        assertFalse(tierPickerOpen());
        assertTrue(drainedMessages().contains("The Tyrant still smolders, resting. Try again in about"));
    }

    @Test
    void onlyAMainHandRightClickOnTheRealItemOpensThePicker() {
        TyrantDiscovery discovery = tyrantDiscovery();
        arenas.set(Arena.ofCorners(TyrantFight.GUARDIAN_ID, world, -10, 60, -10, 20, 80, 20));
        ItemStack item = discovery.createEmber();
        alice.getInventory().setItemInMainHand(item);
        alice.teleport(new Location(world, 5, 64, 5));

        PlayerInteractEvent offHand = tyrantClick(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.OFF_HAND, item);
        discovery.onEmberUsed(offHand);
        PlayerInteractEvent leftClick = tyrantClick(Action.LEFT_CLICK_BLOCK, EquipmentSlot.HAND, item);
        discovery.onEmberUsed(leftClick);
        ItemStack lookalike = new ItemStack(item.getType());
        PlayerInteractEvent notTheItem = tyrantClick(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND, lookalike);
        discovery.onEmberUsed(notTheItem);

        assertFalse(tierPickerOpen());
        assertFalse(offHand.isCancelled() || leftClick.isCancelled() || notTheItem.isCancelled(),
                "only the real item's main-hand right-click is taken over");
    }
}