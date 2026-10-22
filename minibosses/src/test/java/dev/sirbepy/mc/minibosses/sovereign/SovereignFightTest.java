package dev.sirbepy.mc.minibosses.sovereign;

import com.destroystokyo.paper.entity.ai.VanillaGoal;
import com.destroystokyo.paper.event.entity.EndermanAttackPlayerEvent;
import com.destroystokyo.paper.event.entity.EndermanEscapeEvent;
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
import dev.sirbepy.mc.minibosses.kit.RecordingMobGoals;
import dev.sirbepy.mc.minibosses.kit.ScriptedTeleport;
import dev.sirbepy.mc.minibosses.progress.GuardianKills;
import dev.sirbepy.mc.minibosses.registry.GuardianDef;
import dev.sirbepy.mc.minibosses.registry.GuardianRegistry;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.relic.RelicRanks;
import dev.sirbepy.mc.minibosses.relic.Sigils;
import dev.sirbepy.mc.minibosses.sovereign.attack.SovereignPlans;
import dev.sirbepy.mc.minibosses.summon.SummonCooldown;
import dev.sirbepy.mc.minibosses.summon.TierPicker;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.data.BlockData;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BossBar;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Trident;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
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
import org.mockbukkit.mockbukkit.entity.EndermanMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Coverage for the Void Sovereign's fight shell: proves the real shipped
 * {@code guardians/void_sovereign.yml} loads with all 3 tiers (not a hand-duplicated copy, same
 * convention as {@code tyrant.TyrantFightTest}), that a spawn is an Enderman carrying the Guardian's
 * marks with the engine's attack loop started for it, that a fight can be simulated end to end (fighter
 * tracking via the generalized {@code core.dragon.DragonFighters}, a kill dropping the Hollow Crown),
 * that solo/group scaling changes the boss's own stats at summon time, that a kill wires into the
 * {@code minibosses} Hall of Fame and fires the {@code guild} {@code GuardianDefeatedEvent}, that the
 * discovery hook's cooldown blocks a repeat summon, and that each of the Enderman's own habits (random
 * teleports, carrying blocks, staring, water, dodging arrows) is switched off. The body, the attacks and
 * the plans have their own tests next to this one.
 */
class SovereignFightTest {

    private static final NamespacedKey KEY = new NamespacedKey("test", "sovereign-fighters");
    private static final Logger LOG = Logger.getLogger("minibosses-test");

    private ServerMock server;
    private PluginMock plugin;
    private WorldMock world;
    private PlayerMock alice;
    private GuardianRegistry guardians;
    private GuardianRuntime runtime;
    private SovereignFight fight;
    private HollowCrown hollowCrown;
    private HallOfFame hallOfFame;
    private TierPicker picker;
    private ArenaRegistry arenas;
    private SummonGate gate;
    private ArenaFights arenaFights;
    private final RecordingEffects effects = new RecordingEffects();
    private final RecordingMobGoals goals = new RecordingMobGoals();
    private final AtomicLong clock = new AtomicLong(0);

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws IOException {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        world = server.addSimpleWorld("world");
        alice = server.addPlayer("Alice");

        Path guardiansDir = tempDir.resolve("guardians");
        Files.createDirectories(guardiansDir);
        copyBundledSovereignYaml(guardiansDir);
        guardians = new GuardianRegistry(guardiansDir.toFile(), LOG);
        guardians.load();

        hollowCrown = new HollowCrown(plugin);
        SovereignLoot loot = new SovereignLoot(hollowCrown, new RelicRanks(plugin), new Sigils(plugin));
        DragonFighters fighters = new DragonFighters(KEY, clock::get);
        hallOfFame = new HallOfFame(tempDir.toFile(), LOG);
        GuardianKills kills = new GuardianKills(tempDir.toFile(), LOG);
        picker = new TierPicker(guardians, kills);
        arenas = new ArenaRegistry(tempDir.toFile(), LOG, guardians);
        arenaFights = new ArenaFights(plugin, arenas, clock::get);
        gate = new SummonGate(arenas, arenaFights);
        runtime = new GuardianRuntime(plugin, Random::new, effects, player -> true);
        server.getPluginManager().registerEvents(runtime, plugin);
        fight = new SovereignFight(plugin, guardians, fighters, loot, hallOfFame, LOG, runtime, arenas, id -> false,
                goals::goals);
        server.getPluginManager().registerEvents(fight, plugin);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private void copyBundledSovereignYaml(Path guardiansDir) throws IOException {
        try (InputStream in = Objects.requireNonNull(
                getClass().getResourceAsStream("/guardians/void_sovereign.yml"))) {
            Files.copy(in, guardiansDir.resolve("void_sovereign.yml"));
        }
    }

    /** The Sovereigns in the world; the Bedrock stand-in is a second Enderman but a fight entity, never a Guardian. */
    private List<Enderman> sovereigns() {
        return world.getEntitiesByClass(Enderman.class).stream().filter(e -> !FightEntities.isTemp(e)).toList();
    }

    @SuppressWarnings("unchecked")
    private BossBar barOf(LivingEntity boss) throws ReflectiveOperationException {
        Field bars = SovereignFight.class.getDeclaredField("bossBars");
        bars.setAccessible(true);
        return ((Map<UUID, BossBar>) bars.get(fight)).get(boss.getUniqueId());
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

    private EntityDeathEvent death(LivingEntity boss) {
        return new EntityDeathEvent(boss,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>());
    }

    @Test
    void theRealGuardianYamlLoadsWithAllThreeTiersAndNoAbilityIds() {
        GuardianDef def = guardians.get("void_sovereign").orElseThrow();

        assertEquals("void_sovereign", def.id());
        assertEquals("The Void Sovereign", def.displayName());
        assertEquals(World.Environment.THE_END, def.dimension());
        assertEquals(3, def.tiers().size());
        assertEquals(130.0, def.tiers().get(Tier.NORMAL).health());
        assertEquals(280.0, def.tiers().get(Tier.HEROIC).health());
        assertEquals(520.0, def.tiers().get(Tier.MYTHIC).health());
        assertEquals(10.0, def.tiers().get(Tier.NORMAL).damage());
        assertEquals(18.0, def.tiers().get(Tier.HEROIC).damage());
        assertEquals(28.0, def.tiers().get(Tier.MYTHIC).damage());
        // The kit is the phase plan; the file's ability lists stay parseable but empty.
        for (Tier tier : Tier.values()) {
            assertEquals(List.of(), def.tiers().get(tier).abilityIds(), tier + " lists no ability ids");
        }
    }

    // --- the spawn ---

    @Test
    void aSpawnIsAnEndermanMarkedAsTheSovereignAtItsTierWithTheEngineLoopRunning() {
        LivingEntity boss = spawnNormal();

        assertTrue(boss instanceof Enderman);
        assertTrue(fight.isOurs(boss));
        var pdc = boss.getPersistentDataContainer();
        assertEquals("void_sovereign", pdc.get(new NamespacedKey(plugin, "guardian"), PersistentDataType.STRING));
        assertEquals("NORMAL", pdc.get(new NamespacedKey(plugin, "guardian_tier"), PersistentDataType.STRING));
        assertEquals("0.0,64.0,0.0", pdc.get(new NamespacedKey(plugin, "spawn_center"), PersistentDataType.STRING));
        assertTrue(boss.isPersistent(), "a fight that draws players away must not despawn the boss");
        assertFalse(boss.isCustomNameVisible(), "the boss bar names it, not a tag floating over the model");
        assertTrue(runtime.isRunning(boss.getUniqueId()), "the attack loop starts with the spawn");
        var brain = runtime.get(boss.getUniqueId()).orElseThrow();
        assertEquals(Tier.NORMAL, brain.context().tier());
        assertEquals(3, SovereignPlans.forTier(Tier.NORMAL).phaseCount());
    }

    @Test
    void aSpawnAtEachTierCarriesThatTiersHealthAndTierMark() {
        alice.teleport(new Location(world, 0, 64, 0));
        for (Tier tier : Tier.values()) {
            LivingEntity boss = fight.spawn(new Location(world, 0, 64, 0), tier).orElseThrow();

            assertEquals(guardians.get("void_sovereign").orElseThrow().tiers().get(tier).health(), boss.getHealth());
            assertEquals(tier, runtime.get(boss.getUniqueId()).orElseThrow().context().tier());
            assertEquals(tier.name(), boss.getPersistentDataContainer()
                    .get(new NamespacedKey(plugin, "guardian_tier"), PersistentDataType.STRING));
            boss.remove();
            runtime.end(boss.getUniqueId(), "test");
        }
    }

    @Test
    void theBossBarIsTheSovereignsNameAndTierInEndPurple() throws ReflectiveOperationException {
        alice.teleport(new Location(world, 0, 64, 0));
        LivingEntity boss = fight.spawn(new Location(world, 0, 64, 0), Tier.HEROIC).orElseThrow();

        BossBar bar = barOf(boss);

        assertNotNull(bar);
        assertEquals("The Void Sovereign (Heroic)", bar.getTitle());
        assertEquals(BarColor.PURPLE, bar.getColor());
        assertEquals(1.0, bar.getProgress());
        assertTrue(bar.getPlayers().contains(alice), "whoever is near sees it");
    }

    @Test
    void theBossBarFollowsTheBossHealthAndGoesOnDeath() throws ReflectiveOperationException {
        LivingEntity boss = spawnNormal();
        // MockBukkit's Enderman has no max-health attribute; a live one always does.
        MockAttributes.give(boss, Attribute.MAX_HEALTH, 130.0);
        BossBar bar = barOf(boss);

        melee(boss, 65);

        assertEquals(0.5, bar.getProgress(), 1e-9, "65 of 130 health is half the bar");

        fight.onDeath(death(boss));
        assertTrue(bar.getPlayers().isEmpty(), "the bar is cleared when the boss dies");
        assertNull(barOf(boss));
    }

    @Test
    void withAnArenaTheFightIsHeldInsideItAndWithoutOneAroundWhereItRose() {
        alice.teleport(new Location(world, 5, 64, 5));
        arenas.set(Arena.ofCorners("void_sovereign", world, -10, 60, -10, 20, 80, 20));

        LivingEntity boss = fight.spawn(new Location(world, 5, 64, 5), Tier.NORMAL).orElseThrow();

        var area = runtime.get(boss.getUniqueId()).orElseThrow().context().area();
        assertTrue(area.contains(new Location(world, 19, 70, 19)));
        assertFalse(area.contains(new Location(world, 21, 70, 5)), "the arena's box, not the 30 block square");
    }

    // --- fighters, loot ---

    @Test
    void aFightTracksFightersAndNoHalfHealthAbilityFires() {
        LivingEntity boss = spawnNormal();
        assertEquals(130.0, boss.getHealth());
        Location start = boss.getLocation();

        melee(boss, 40);
        melee(boss, 40); // 130 -> 50: the old one-shot half-health void step used to fire here

        assertEquals(Set.of(alice.getUniqueId()), fight.fightersOf(boss));
        server.getScheduler().performTicks(200);
        assertEquals(start.getX(), boss.getLocation().getX(), 1e-9, "the retired void step must not relocate the boss");
    }

    @Test
    void aHitMakesTheBossTurnOnWhoeverStruckIt() {
        LivingEntity boss = spawnNormal();

        melee(boss, 5);

        assertEquals(alice, ((Mob) boss).getTarget());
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
    void aNormalTierKillDropsTheHollowCrown() {
        LivingEntity boss = spawnNormal();
        EntityDeathEvent death = death(boss);

        fight.onDeath(death);

        assertTrue(death.getDrops().stream().anyMatch(hollowCrown::isHollowCrown),
                "a Normal-tier kill must drop the Hollow Crown relic");
    }

    @Test
    void aHeroicKillDropsOneVoidSigilAndAMythicKillTwoPlusAMythicOneAlongsideTheRankOneCrown() {
        Sigils sigils = new Sigils(plugin);
        alice.teleport(new Location(world, 0, 64, 0));
        for (Tier tier : new Tier[] {Tier.HEROIC, Tier.MYTHIC}) {
            LivingEntity boss = fight.spawn(new Location(world, 0, 64, 0), tier).orElseThrow();
            EntityDeathEvent death = death(boss);

            fight.onDeath(death);

            int heroic = death.getDrops().stream().filter(d -> sigils.is(d, SovereignFight.GUARDIAN_ID, Tier.HEROIC))
                    .mapToInt(ItemStack::getAmount).sum();
            int mythic = death.getDrops().stream().filter(d -> sigils.is(d, SovereignFight.GUARDIAN_ID, Tier.MYTHIC))
                    .mapToInt(ItemStack::getAmount).sum();
            assertEquals(tier == Tier.HEROIC ? 1 : 2, heroic, tier + " Void Sigils");
            assertEquals(tier == Tier.HEROIC ? 0 : 1, mythic, tier + " Mythic Void Sigils");
            ItemStack crown = death.getDrops().stream().filter(hollowCrown::isHollowCrown).findFirst().orElseThrow();
            assertEquals(1, new RelicRanks(plugin).rankOf(crown));
        }
    }

    @Test
    void theHollowCrownGrantsSlowFallingOnlyWhileHeldInTheOffHand() {
        ItemStack relic = hollowCrown.create();
        alice.getInventory().setItemInOffHand(relic);

        hollowCrown.tick(alice);
        assertTrue(alice.hasPotionEffect(org.bukkit.potion.PotionEffectType.SLOW_FALLING));

        alice.getInventory().setItemInOffHand(null);
        alice.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOW_FALLING);
        hollowCrown.tick(alice);
        assertFalse(alice.hasPotionEffect(org.bukkit.potion.PotionEffectType.SLOW_FALLING),
                "no relic held, no passive effect");
    }

    // --- Solo/group scaling (SovereignScaling) ---

    @Test
    void aSoloFighterLeavesHealthAtTheTierBaseline() {
        alice.teleport(new Location(world, 0, 64, 0));
        LivingEntity boss = fight.spawn(new Location(world, 0, 64, 0), Tier.NORMAL).orElseThrow();

        assertEquals(130.0, boss.getHealth());
    }

    @Test
    void aSecondNearbyFighterScalesHealthUp() {
        alice.teleport(new Location(world, 0, 64, 0));
        PlayerMock bob = server.addPlayer("Bob");
        bob.teleport(new Location(world, 2, 64, 2));

        LivingEntity boss = fight.spawn(new Location(world, 0, 64, 0), Tier.NORMAL).orElseThrow();

        // SovereignScaling: +50% health per fighter beyond the first -> 2 nearby fighters means 1.5x
        // the Normal baseline's 130 health. (ATTACK_DAMAGE is also scaled the same way in
        // SovereignFight.spawn, but MockBukkit's Enderman exposes no ATTACK_DAMAGE AttributeInstance to
        // assert against; the spawn treats a missing attribute as a no-op, like the other Guardians.)
        assertEquals(195.0, boss.getHealth(), 0.0001, "2 nearby fighters must scale health up from the solo baseline");
    }

    @Test
    void scaledDamageIsAppliedWhenTheAttributeIsAvailable() {
        assertEquals(10.0, SovereignScaling.scaledDamage(10.0, 1), 0.0001);
        assertEquals(12.0, SovereignScaling.scaledDamage(10.0, 2), 0.0001);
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
        EntityDeathEvent death = death(boss);
        death.setDroppedExp(40);

        fight.onDeath(death);

        assertTrue(death.getDrops().isEmpty(), "a /guardianadmin test rehearsal drops nothing");
        assertEquals(0, death.getDroppedExp());
        assertFalse(hallOfFame.done(SovereignFight.GUARDIAN_ID, HallOfFame.Slot.FIRST_KILL));
        assertTrue(captured.isEmpty());
    }

    @Test
    void aNormalKillRecordsTheFirstEverHallOfFameEntry() {
        LivingEntity boss = spawnNormal();
        melee(boss, 1); // registers Alice as a fighter via DragonFighters, without killing the boss

        fight.onDeath(death(boss));

        assertTrue(hallOfFame.done(SovereignFight.GUARDIAN_ID, HallOfFame.Slot.FIRST_KILL));
        assertEquals(Map.of(alice.getUniqueId(), "Alice"),
                hallOfFame.party(SovereignFight.GUARDIAN_ID, HallOfFame.Slot.FIRST_KILL));
    }

    @Test
    void aMythicKillRecordsBothFirstKillAndFirstMythicHallOfFameSlots() {
        alice.teleport(new Location(world, 0, 64, 0));
        LivingEntity boss = fight.spawn(new Location(world, 0, 64, 0), Tier.MYTHIC).orElseThrow();
        melee(boss, 1);

        fight.onDeath(death(boss));

        assertTrue(hallOfFame.done(SovereignFight.GUARDIAN_ID, HallOfFame.Slot.FIRST_KILL));
        assertTrue(hallOfFame.done(SovereignFight.GUARDIAN_ID, HallOfFame.Slot.FIRST_MYTHIC));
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

        fight.onDeath(death(boss));

        assertEquals(1, captured.size(), "a Guardian kill must fire exactly one GuardianDefeatedEvent");
        GuardianDefeatedEvent event = captured.get(0);
        assertEquals(SovereignFight.GUARDIAN_ID, event.guardianId());
        assertEquals(Tier.NORMAL.name(), event.tier());
        assertEquals(Set.of(alice.getUniqueId()), event.fighterIds());
    }

    @Test
    void aDeathEndsTheFightAndLeavesNothingBehind() {
        LivingEntity boss = spawnNormal();
        assertFalse(world.getEntitiesByClass(org.bukkit.entity.ItemDisplay.class).isEmpty());

        server.getPluginManager().callEvent(death(boss));

        assertFalse(runtime.isRunning(boss.getUniqueId()));
        assertTrue(world.getEntitiesByClass(org.bukkit.entity.ItemDisplay.class).isEmpty(), "the model goes with the boss");
        assertTrue(world.getEntitiesByClass(Enderman.class).stream().noneMatch(FightEntities::isTemp),
                "and so does the Bedrock stand-in");
    }

    // --- the Enderman's own habits ---

    @Test
    void aSpawnTakesTheStareAndBlockGoalsOffTheEnderman() {
        LivingEntity boss = spawnNormal();

        for (var goal : List.of(VanillaGoal.ENDERMAN_FREEZE_WHEN_LOOKED_AT, VanillaGoal.ENDERMAN_LOOK_FOR_PLAYER,
                VanillaGoal.ENDERMAN_TAKE_BLOCK, VanillaGoal.ENDERMAN_LEAVE_BLOCK)) {
            assertTrue(goals.removedFrom(boss.getUniqueId(), goal), goal + " is removed");
        }
    }

    @Test
    void aBossFoundAliveAfterARestartHasItsEndermanGoalsTakenOffAgain() {
        LivingEntity boss = spawnNormal();
        runtime.end(boss.getUniqueId(), "test restart");
        goals.removed.clear(); // goals are not saved: the restarted mob has its vanilla ones back

        runtime.onEntitiesLoad(new EntitiesLoadEvent(world.getChunkAt(0, 0), List.<Entity>of(boss)));

        assertTrue(runtime.isRunning(boss.getUniqueId()));
        assertTrue(goals.removedFrom(boss.getUniqueId(), VanillaGoal.ENDERMAN_FREEZE_WHEN_LOOKED_AT));
        assertTrue(goals.removedFrom(boss.getUniqueId(), VanillaGoal.ENDERMAN_TAKE_BLOCK));
    }

    @Test
    void everyTeleportTheEndermanMakesOnItsOwnIsCancelled() {
        LivingEntity boss = spawnNormal();
        Location from = boss.getLocation();

        for (Location to : new Location[] {new Location(world, 4, 64, 4), new Location(world, 30, 64, 0),
                new Location(world, 0, 90, 0)}) {
            EntityTeleportEvent event = new EntityTeleportEvent(boss, from, to);
            server.getPluginManager().callEvent(event);
            assertTrue(event.isCancelled(), "a vanilla teleport to " + to + " must not happen");
        }
    }

    @Test
    void theFightsOwnBlinkIsTheOnlyTeleportLetThrough() {
        LivingEntity boss = spawnNormal();
        EntityTeleportEvent scripted = new EntityTeleportEvent(boss, boss.getLocation(), new Location(world, 4, 64, 4));

        ScriptedTeleport.run(plugin, boss, () -> server.getPluginManager().callEvent(scripted));

        assertFalse(scripted.isCancelled());
    }

    @Test
    void aBossThatStrayedOutOfItsAreaMayBeBroughtBackInsideButNotSentFurtherOut() {
        LivingEntity boss = spawnNormal();
        // MockBukkit raises the teleport event for a plain teleport too, so the setup goes as the fight's own.
        ScriptedTeleport.run(plugin, boss, () -> boss.teleport(new Location(world, 40, 64, 0))); // out of the 30 block square
        Location home = new Location(world, 0, 64, 0);

        EntityTeleportEvent back = new EntityTeleportEvent(boss, boss.getLocation(), home);
        server.getPluginManager().callEvent(back);
        EntityTeleportEvent further = new EntityTeleportEvent(boss, boss.getLocation(), new Location(world, 60, 64, 0));
        server.getPluginManager().callEvent(further);

        assertFalse(back.isCancelled(), "the arena's leash returns it");
        assertTrue(further.isCancelled());
    }

    @Test
    void aStandInOrAnotherMobsTeleportIsNoneOfTheFightsBusiness() {
        spawnNormal();
        Enderman wild = (Enderman) world.spawnEntity(new Location(world, 8, 64, 8), org.bukkit.entity.EntityType.ENDERMAN);

        EntityTeleportEvent event = new EntityTeleportEvent(wild, wild.getLocation(), new Location(world, 9, 64, 9));
        server.getPluginManager().callEvent(event);

        assertFalse(event.isCancelled(), "a wild Enderman keeps its teleports");
    }

    @Test
    void theEndermansEscapesFromStaringWaterAndProjectilesAreCancelled() {
        LivingEntity boss = spawnNormal();
        for (EndermanEscapeEvent.Reason reason : EndermanEscapeEvent.Reason.values()) {
            EndermanEscapeEvent escape = new EndermanEscapeEvent((Enderman) boss, reason);
            server.getPluginManager().callEvent(escape);
            assertTrue(escape.isCancelled(), reason + " must not make it run");
        }
    }

    @Test
    void beingStaredAtDoesNotMakeItPickATarget() {
        LivingEntity boss = spawnNormal();
        EndermanAttackPlayerEvent stare = new EndermanAttackPlayerEvent((Enderman) boss, alice);

        server.getPluginManager().callEvent(stare);

        assertTrue(stare.isCancelled());
    }

    @Test
    void itNeverTakesOrPlacesABlock() {
        LivingEntity boss = spawnNormal();
        Enderman wild = (Enderman) world.spawnEntity(new Location(world, 8, 64, 8), org.bukkit.entity.EntityType.ENDERMAN);
        BlockData grass = Material.GRASS_BLOCK.createBlockData();

        EntityChangeBlockEvent pickUp = new EntityChangeBlockEvent(boss, world.getBlockAt(3, 63, 3), Material.AIR.createBlockData());
        server.getPluginManager().callEvent(pickUp);
        EntityChangeBlockEvent putDown = new EntityChangeBlockEvent(boss, world.getBlockAt(3, 64, 3), grass);
        server.getPluginManager().callEvent(putDown);
        EntityChangeBlockEvent wildPickUp = new EntityChangeBlockEvent(wild, world.getBlockAt(9, 63, 9), Material.AIR.createBlockData());
        server.getPluginManager().callEvent(wildPickUp);

        assertTrue(pickUp.isCancelled());
        assertTrue(putDown.isCancelled());
        assertFalse(wildPickUp.isCancelled(), "a wild Enderman is left alone");
    }

    @Test
    void waterAndRainDoNotHurtIt() {
        LivingEntity boss = spawnNormal();
        EntityDamageEvent water = new EntityDamageEvent(boss, EntityDamageEvent.DamageCause.DROWNING, DamageSource.builder(DamageType.DROWN).build(), 1.0);

        fight.onDamage(water);

        assertTrue(water.isCancelled());
        EntityDamageEvent fall = new EntityDamageEvent(boss, EntityDamageEvent.DamageCause.FALL, DamageSource.builder(DamageType.FALL).build(), 1.0);
        fight.onDamage(fall);
        assertFalse(fall.isCancelled(), "everything else still hurts");
    }

    @Test
    void anArrowFromAPlayerHurtsItAsThatPlayersBlowAndIsGone() {
        LivingEntity boss = spawnNormal();
        Arrow arrow = (Arrow) world.spawnEntity(new Location(world, 0, 66, 4), org.bukkit.entity.EntityType.ARROW);
        arrow.setShooter(alice);
        arrow.setDamage(2.0);
        arrow.setVelocity(new org.bukkit.util.Vector(0, 0, 3.0));
        double before = boss.getHealth();
        ProjectileHitEvent hit = new ProjectileHitEvent(arrow, boss);

        server.getPluginManager().callEvent(hit);

        assertTrue(hit.isCancelled(), "the arrow does not bounce off and trigger the Enderman's dodge");
        assertFalse(arrow.isValid(), "it is spent");
        assertEquals(before - 6.0, boss.getHealth(), 1e-6, "speed 3 times damage 2, as vanilla deals");
        assertTrue(fight.fightersOf(boss).contains(alice.getUniqueId()), "the shooter is credited as a fighter");
    }

    @Test
    void aTridentDealsItsFlatDamageAndAnArrowOfAMobIsLeftAlone() {
        LivingEntity boss = spawnNormal();
        Trident trident = (Trident) world.spawnEntity(new Location(world, 0, 66, 4), org.bukkit.entity.EntityType.TRIDENT);
        trident.setShooter(alice);
        trident.setVelocity(new org.bukkit.util.Vector(0, 0, 2.5));
        double before = boss.getHealth();

        server.getPluginManager().callEvent(new ProjectileHitEvent(trident, boss));

        assertEquals(before - trident.getDamage(), boss.getHealth(), 1e-6, "speed does not scale a trident");

        Arrow skeletonArrow = (Arrow) world.spawnEntity(new Location(world, 0, 66, 4), org.bukkit.entity.EntityType.ARROW);
        ProjectileHitEvent unshot = new ProjectileHitEvent(skeletonArrow, boss);
        server.getPluginManager().callEvent(unshot);
        assertFalse(unshot.isCancelled(), "an arrow with no player behind it is none of the fight's business");
    }

    @Test
    void aCriticalArrowAddsToTheDamageWithinVanillasRange() {
        Arrow arrow = (Arrow) world.spawnEntity(new Location(world, 0, 66, 4), org.bukkit.entity.EntityType.ARROW);
        arrow.setDamage(2.0);
        arrow.setVelocity(new org.bukkit.util.Vector(0, 0, 3.0));
        arrow.setCritical(true);

        for (int i = 0; i < 50; i++) {
            double damage = SovereignFight.arrowDamage((AbstractArrow) arrow);
            assertTrue(damage >= 6.0 && damage <= 6.0 + 3 + 1, "6 plus up to half again: " + damage);
        }
    }

    @Test
    void theBossTurnsOnTheNearestFighterBySelfOnceASecondHasPassedWithNoTarget() {
        LivingEntity boss = spawnNormal();
        alice.teleport(new Location(world, 3, 64, 3));
        assertNull(((Mob) boss).getTarget());

        for (int i = 0; i < SovereignAggro.RETARGET_TICKS; i++) {
            runtime.tick();
        }

        assertEquals(alice, ((Mob) boss).getTarget());
    }

    // --- Discovery hook: rare drop + cooldown-gated summon ---

    @Test
    void discoveryCooldownBlocksARepeatSummonWithinTheWindow() {
        SummonCooldown cooldown = new SummonCooldown(SovereignDiscovery.COOLDOWN_MILLIS, clock::get);
        SovereignDiscovery discovery = new SovereignDiscovery(plugin, fight, cooldown, new Random(0), picker, gate);

        ItemStack shard = discovery.createShard();
        alice.getInventory().setItemInMainHand(shard);
        alice.teleport(new Location(world, 5, 64, 5));
        // Nether and End Guardians only rise in their arena.
        arenas.set(Arena.ofCorners(SovereignFight.GUARDIAN_ID, world, -10, 60, -10, 20, 80, 20));

        discovery.summon(alice, Tier.NORMAL);
        assertEquals(1, sovereigns().size(), "the first summon within cooldown must spawn a Sovereign");

        // Give Alice a second shard and try again immediately: must be refused by the cooldown.
        ItemStack secondShard = discovery.createShard();
        alice.getInventory().setItemInMainHand(secondShard);
        discovery.summon(alice, Tier.NORMAL);
        assertEquals(1, sovereigns().size(), "a repeat summon inside the cooldown window must not spawn a second Sovereign");
        assertEquals(1, secondShard.getAmount(), "a refused summon must not consume the shard");

        // Past the cooldown, the arena still refuses while its first Sovereign lives; once it is gone the
        // fight ends on the next tick and a new summon works again.
        clock.addAndGet(SovereignDiscovery.COOLDOWN_MILLIS + 1);
        discovery.summon(alice, Tier.NORMAL);
        assertEquals(1, sovereigns().size(), "a busy arena refuses a second Sovereign");
        sovereigns().forEach(Entity::remove);
        arenaFights.tick();
        discovery.summon(alice, Tier.NORMAL);
        assertEquals(1, sovereigns().size(),
                "once the cooldown has elapsed and the arena is free, the summon must work again");
    }

    @Test
    void killingAWildEndermanHasAChanceToDropAVoidShardButNotTheRealSovereignNorItsStandIn() {
        SummonCooldown cooldown = new SummonCooldown(SovereignDiscovery.COOLDOWN_MILLIS, clock::get);
        // A Random seeded to always roll inside the drop chance window.
        SovereignDiscovery discovery = new SovereignDiscovery(plugin, fight, cooldown, new Random() {
            @Override
            public double nextDouble() {
                return 0.0;
            }
        }, picker, gate);

        alice.teleport(new Location(world, 0, 64, 0));
        EndermanMock wild = (EndermanMock) world.spawnEntity(new Location(world, 1, 64, 1),
                org.bukkit.entity.EntityType.ENDERMAN);
        wild.setKiller(alice);
        discovery.onEndermanKilled(new EntityDeathEvent(wild,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>()));

        assertTrue(alice.getInventory().contains(Material.ENDER_EYE), "the roll inside the drop chance must grant a Void Shard");
        ItemStack found = alice.getInventory().all(Material.ENDER_EYE).values().iterator().next();
        assertTrue(discovery.isShard(found));

        // The real Sovereign boss (tagged by SovereignFight.spawn) must never roll this drop on its own death.
        alice.getInventory().clear();
        LivingEntity boss = spawnNormal();
        discovery.onEndermanKilled(new EntityDeathEvent(boss,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>()));
        assertFalse(alice.getInventory().contains(Material.ENDER_EYE),
                "the real Sovereign's own death must never also roll a Void Shard");

        // Nor may its Bedrock stand-in, which is also an Enderman, if a command kills it.
        Enderman standIn = world.getEntitiesByClass(Enderman.class).stream().filter(FightEntities::isTemp)
                .findFirst().orElseThrow();
        ((EndermanMock) standIn).setKiller(alice);
        discovery.onEndermanKilled(new EntityDeathEvent(standIn,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>()));
        assertFalse(alice.getInventory().contains(Material.ENDER_EYE),
                "the stand-in's death must not roll a Void Shard either");
    }

    // --- Summon item: right-click opens the tier picker, behind the cooldown and the arena rules ---

    private PlayerInteractEvent sovereignClick(Action action, EquipmentSlot hand, ItemStack item) {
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

    private SovereignDiscovery sovereignDiscovery() {
        return new SovereignDiscovery(plugin, fight, new SummonCooldown(SovereignDiscovery.COOLDOWN_MILLIS, clock::get),
                new Random(0), picker, gate);
    }

    @Test
    void rightClickingShardInItsArenaOpensTheTierPickerWithoutSpendingIt() {
        SovereignDiscovery discovery = sovereignDiscovery();
        arenas.set(Arena.ofCorners(SovereignFight.GUARDIAN_ID, world, -10, 60, -10, 20, 80, 20));
        ItemStack item = discovery.createShard();
        alice.getInventory().setItemInMainHand(item);
        alice.teleport(new Location(world, 5, 64, 5));
        PlayerInteractEvent click = sovereignClick(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND, item);

        discovery.onShardUsed(click);

        assertTrue(click.isCancelled(), "the click must not also place or use the item");
        assertTrue(tierPickerOpen(), "right-clicking the item must open the tier picker");
        assertEquals(1, item.getAmount(), "opening the picker must not spend the item");
        assertTrue(sovereigns().isEmpty());
    }

    @Test
    void rightClickingShardBeforeItsArenaIsSetOpensNothingAndSaysItsGroundIsNotReady() {
        SovereignDiscovery discovery = sovereignDiscovery();
        ItemStack item = discovery.createShard();
        alice.getInventory().setItemInMainHand(item);

        discovery.onShardUsed(sovereignClick(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND, item));

        assertFalse(tierPickerOpen(), "a Nether or End Guardian cannot rise before its arena exists");
        assertTrue(drainedMessages().contains("The shard stays dull."));
        assertEquals(1, item.getAmount());
    }

    @Test
    void rightClickingShardOutsideItsArenaOpensNothingAndGivesTheWrongPlaceHint() {
        SovereignDiscovery discovery = sovereignDiscovery();
        arenas.set(Arena.ofCorners(SovereignFight.GUARDIAN_ID, world, 100, 60, 100, 120, 80, 120));
        ItemStack item = discovery.createShard();
        alice.getInventory().setItemInMainHand(item);
        alice.teleport(new Location(world, 0, 64, 0));

        discovery.onShardUsed(sovereignClick(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND, item));

        assertFalse(tierPickerOpen());
        assertTrue(drainedMessages().contains("The shard goes dull."));
    }

    @Test
    void rightClickingShardOnCooldownOpensNothingAndSaysHowLongIsLeft() {
        SummonCooldown cooldown = new SummonCooldown(SovereignDiscovery.COOLDOWN_MILLIS, clock::get);
        SovereignDiscovery discovery = new SovereignDiscovery(plugin, fight, cooldown, new Random(0), picker, gate);
        arenas.set(Arena.ofCorners(SovereignFight.GUARDIAN_ID, world, -10, 60, -10, 20, 80, 20));
        cooldown.tryConsume(alice.getUniqueId());
        alice.teleport(new Location(world, 5, 64, 5));
        ItemStack item = discovery.createShard();
        alice.getInventory().setItemInMainHand(item);

        discovery.onShardUsed(sovereignClick(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND, item));

        assertFalse(tierPickerOpen());
        assertTrue(drainedMessages().contains("The void is not yet still. Try again in about"));
    }

    @Test
    void onlyAMainHandRightClickOnTheRealItemOpensThePicker() {
        SovereignDiscovery discovery = sovereignDiscovery();
        arenas.set(Arena.ofCorners(SovereignFight.GUARDIAN_ID, world, -10, 60, -10, 20, 80, 20));
        ItemStack item = discovery.createShard();
        alice.getInventory().setItemInMainHand(item);
        alice.teleport(new Location(world, 5, 64, 5));

        PlayerInteractEvent offHand = sovereignClick(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.OFF_HAND, item);
        discovery.onShardUsed(offHand);
        PlayerInteractEvent leftClick = sovereignClick(Action.LEFT_CLICK_BLOCK, EquipmentSlot.HAND, item);
        discovery.onShardUsed(leftClick);
        ItemStack lookalike = new ItemStack(item.getType());
        PlayerInteractEvent notTheItem = sovereignClick(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND, lookalike);
        discovery.onShardUsed(notTheItem);

        assertFalse(tierPickerOpen());
        assertFalse(offHand.isCancelled() || leftClick.isCancelled() || notTheItem.isCancelled(),
                "only the real item's main-hand right-click is taken over");
    }
}