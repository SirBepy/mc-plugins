package dev.sirbepy.mc.minibosses.arena;

import dev.sirbepy.mc.minibosses.registry.GuardianRegistry;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The arena fight's lifecycle handlers that {@link ArenaTest} does not reach: a fighter's death and
 * respawn, crash recovery on join, a fight resuming after a restart, the boss's own teleports, the
 * shutdown release, and where {@link Arena#center} puts the Guardian.
 */
class ArenaLifecycleTest {

    private static final Logger LOG = Logger.getLogger("arena-lifecycle-test");
    private static final String SENTINEL = "overgrown_sentinel";

    private ServerMock server;
    private PluginMock plugin;
    private WorldMock world;
    private PlayerMock alice;
    private ArenaRegistry arenas;
    private ArenaFights fights;
    private final AtomicLong clock = new AtomicLong(0);

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws IOException {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        world = server.addSimpleWorld("world");
        alice = server.addPlayer("Alice");
        alice.setGameMode(GameMode.SURVIVAL);
        Path guardiansDir = tempDir.resolve("guardians");
        Files.createDirectories(guardiansDir);
        GuardianRegistry guardians = new GuardianRegistry(guardiansDir.toFile(), LOG);
        guardians.load();
        arenas = new ArenaRegistry(tempDir.toFile(), LOG, guardians);
        fights = new ArenaFights(plugin, arenas, clock::get);
        server.getPluginManager().registerEvents(fights, plugin);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private Location at(double x, double y, double z) {
        return new Location(world, x, y, z);
    }

    private Arena arena() {
        Arena arena = Arena.ofCorners(SENTINEL, world, 0, 64, 0, 29, 80, 29);
        arenas.set(arena);
        return arena;
    }

    private LivingEntity boss(double x, double y, double z) {
        return (LivingEntity) world.spawnEntity(at(x, y, z), EntityType.RAVAGER);
    }

    private PlayerDeathEvent deathOf(PlayerMock player) {
        return new PlayerDeathEvent(player, DamageSource.builder(DamageType.GENERIC).build(), new ArrayList<>(), 0, null);
    }

    private PlayerRespawnEvent respawnOf(PlayerMock player) {
        return new PlayerRespawnEvent(player, at(100, 70, 100), false, false, false, PlayerRespawnEvent.RespawnReason.DEATH);
    }

    // --- Spawn-proofing ---

    private boolean spawnBlocked(Location where, CreatureSpawnEvent.SpawnReason reason) {
        CreatureSpawnEvent event = new CreatureSpawnEvent(boss(500, 65, 500), reason) {
            @Override
            public Location getLocation() {
                return where;
            }
        };
        server.getPluginManager().callEvent(event);
        return event.isCancelled();
    }

    @Test
    void dungeonMobsDoNotSpawnInsideARegisteredArenaButGuardiansStillDo() {
        arena();

        assertTrue(spawnBlocked(at(10, 65, 10), CreatureSpawnEvent.SpawnReason.NATURAL));
        assertTrue(spawnBlocked(at(10, 65, 10), CreatureSpawnEvent.SpawnReason.SPAWNER));
        assertFalse(spawnBlocked(at(10, 65, 10), CreatureSpawnEvent.SpawnReason.CUSTOM));
        assertFalse(spawnBlocked(at(100, 65, 100), CreatureSpawnEvent.SpawnReason.NATURAL));
    }

    // --- A fighter's death and respawn ---

    @Test
    void aFighterWhoDiesIsOutOfTheFightButKeepsAdventureUntilTheyRespawn() {
        alice.teleport(at(10, 65, 10));
        fights.start(arena(), boss(15, 65, 15));
        assertTrue(fights.isFighter(alice));

        server.getPluginManager().callEvent(deathOf(alice));

        assertFalse(fights.isFighter(alice), "a dead player is no longer held in the arena");
        assertEquals(GameMode.ADVENTURE, alice.getGameMode(), "the old mode comes back on respawn, not on death");
        assertTrue(fights.busy(SENTINEL), "one fighter dying does not end the fight");

        server.getPluginManager().callEvent(respawnOf(alice));

        assertEquals(GameMode.SURVIVAL, alice.getGameMode());
    }

    @Test
    void respawningWhileStillAFighterKeepsTheLock() {
        alice.teleport(at(10, 65, 10));
        fights.start(arena(), boss(15, 65, 15));

        server.getPluginManager().callEvent(respawnOf(alice));

        assertTrue(fights.isFighter(alice));
        assertEquals(GameMode.ADVENTURE, alice.getGameMode(), "a respawn must not free someone still sealed in");
    }

    // --- Join: crash recovery ---

    @Test
    void joiningAfterACrashMidFightGivesTheOldModeBack() {
        alice.teleport(at(10, 65, 10));
        fights.start(arena(), boss(15, 65, 15));
        assertEquals(GameMode.ADVENTURE, alice.getGameMode());

        // A crash never fires a quit and wipes the fight; the saved mode is all that is left.
        ArenaFights afterRestart = new ArenaFights(plugin, arenas, clock::get);
        afterRestart.onJoin(new PlayerJoinEvent(alice, Component.empty()));

        assertEquals(GameMode.SURVIVAL, alice.getGameMode());
    }

    @Test
    void joiningWhileStillAFighterKeepsTheLock() {
        alice.teleport(at(10, 65, 10));
        fights.start(arena(), boss(15, 65, 15));

        fights.onJoin(new PlayerJoinEvent(alice, Component.empty()));

        assertEquals(GameMode.ADVENTURE, alice.getGameMode());
    }

    // --- A fight resumes after a restart ---

    private LivingEntity taggedBossAt(double x, double y, double z) {
        LivingEntity boss = boss(x, y, z);
        boss.getPersistentDataContainer().set(new NamespacedKey(plugin, "guardian"), PersistentDataType.STRING, SENTINEL);
        return boss;
    }

    private void load(Entity... entities) {
        server.getPluginManager().callEvent(new EntitiesLoadEvent(world.getChunkAt(0, 0), List.of(entities)));
    }

    @Test
    void aGuardianStillAliveInItsArenaAfterARestartResumesTheFightAndSealsTheArena() {
        arena();
        alice.teleport(at(10, 65, 10));
        LivingEntity boss = taggedBossAt(15, 65, 15);
        assertFalse(fights.busy(SENTINEL));

        load(boss);

        assertTrue(fights.busy(SENTINEL));
        assertTrue(fights.isFighter(alice), "everyone already inside is sealed in again");
        assertEquals(GameMode.ADVENTURE, alice.getGameMode());
    }

    @Test
    void aLoadedGuardianOutsideItsArenaOrDeadOrAlreadyFoughtOverDoesNotStartAFight() {
        arena();

        load(taggedBossAt(500, 65, 500));
        assertFalse(fights.busy(SENTINEL), "outside the arena is not its fight");

        LivingEntity dead = taggedBossAt(15, 65, 15);
        dead.remove();
        load(dead);
        assertFalse(fights.busy(SENTINEL), "a dead Guardian has no fight to resume");

        load(boss(15, 65, 15));
        assertFalse(fights.busy(SENTINEL), "an untagged mob is not a Guardian");
    }

    @Test
    void aSecondGuardianEntityLoadingDoesNotReplaceTheRunningFight() {
        Arena arena = arena();
        LivingEntity first = boss(15, 65, 15);
        fights.start(arena, first);

        load(taggedBossAt(16, 65, 16));
        // Had the load replaced the fight, the first boss's death would no longer end it.
        server.getPluginManager().callEvent(new EntityDeathEvent(first,
                DamageSource.builder(DamageType.GENERIC).build(), new ArrayList<>()));

        assertFalse(fights.busy(SENTINEL), "the running fight stayed the first boss's");
    }

    // --- The boss's own teleports ---

    @Test
    void theBossCannotTeleportOutOfItsArenaButCanMoveInsideIt() {
        fights.start(arena(), boss(15, 65, 15));
        LivingEntity boss = world.getEntitiesByClass(LivingEntity.class).stream()
                .filter(e -> e.getType() == EntityType.RAVAGER).findFirst().orElseThrow();

        EntityTeleportEvent out = new EntityTeleportEvent(boss, boss.getLocation(), at(500, 65, 500));
        server.getPluginManager().callEvent(out);
        EntityTeleportEvent nowhere = new EntityTeleportEvent(boss, boss.getLocation(), null);
        server.getPluginManager().callEvent(nowhere);
        EntityTeleportEvent inside = new EntityTeleportEvent(boss, boss.getLocation(), at(5, 65, 5));
        server.getPluginManager().callEvent(inside);

        assertTrue(out.isCancelled(), "a blink out of the box is refused");
        assertTrue(nowhere.isCancelled(), "a teleport with no destination is refused");
        assertFalse(inside.isCancelled(), "a blink inside the box is fine");
    }

    @Test
    void aTeleportOfSomethingThatIsNotTheBossIsLeftAlone() {
        fights.start(arena(), boss(15, 65, 15));
        LivingEntity bystander = (LivingEntity) world.spawnEntity(at(12, 65, 12), EntityType.HORSE);

        EntityTeleportEvent event = new EntityTeleportEvent(bystander, bystander.getLocation(), at(500, 65, 500));
        server.getPluginManager().callEvent(event);

        assertFalse(event.isCancelled());
    }

    // --- Shutdown ---

    @Test
    void releaseAllGivesEveryFighterTheirModeBackAndEndsTheFight() {
        alice.teleport(at(10, 65, 10));
        fights.start(arena(), boss(15, 65, 15));
        assertEquals(GameMode.ADVENTURE, alice.getGameMode());

        fights.releaseAll();

        assertEquals(GameMode.SURVIVAL, alice.getGameMode());
        assertFalse(fights.isFighter(alice));
        assertFalse(fights.busy(SENTINEL));
    }

    // --- Arena.center ---

    @Test
    void centerStandsOnTheFirstFloorFromTheBottomWithTwoFreeBlocksAbove() {
        Arena arena = Arena.ofCorners(SENTINEL, world, 0, 65, 0, 9, 75, 9);
        world.getBlockAt(5, 64, 5).setType(Material.STONE);

        Location center = arena.center();

        assertEquals(5.5, center.getX());
        assertEquals(65.0, center.getY(), "feet on the first free block over the floor");
        assertEquals(5.5, center.getZ());
    }

    @Test
    void centerSkipsAFloorWithNoHeadroomAndLandsOnTheNextOne() {
        Arena arena = Arena.ofCorners(SENTINEL, world, 0, 65, 0, 9, 80, 9);
        world.getBlockAt(5, 64, 5).setType(Material.STONE);
        world.getBlockAt(5, 66, 5).setType(Material.STONE);

        assertEquals(67.0, arena.center().getY(), "a one-block gap under a ceiling cannot hold a Guardian");
    }

    @Test
    void centerFallsBackToOneAboveTheBottomWhenThereIsNoFloorAtAll() {
        Arena arena = Arena.ofCorners(SENTINEL, world, 0, 65, 0, 9, 75, 9);

        Location center = arena.center();

        assertEquals(66.0, center.getY());
        assertEquals(5.0, center.getX());
        assertEquals(5.0, center.getZ());
    }
}
