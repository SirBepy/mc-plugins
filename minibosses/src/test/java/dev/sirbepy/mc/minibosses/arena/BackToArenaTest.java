package dev.sirbepy.mc.minibosses.arena;

import dev.sirbepy.mc.minibosses.kit.HazardBlocks;
import dev.sirbepy.mc.minibosses.registry.GuardianRegistry;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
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
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code /backtoarena}: putting a stranded fighter back on safe ground, and the rules around it. */
class BackToArenaTest {

    private static final Logger LOG = Logger.getLogger("back-to-arena-test");
    private static final String SENTINEL = "overgrown_sentinel";
    private static final int FLOOR_Y = 64;

    private ServerMock server;
    private PluginMock plugin;
    private WorldMock world;
    private PlayerMock alice;
    private ArenaFights fights;
    private BackToArenaCommand command;
    private Arena arena;
    private LivingEntity boss;
    private final AtomicLong clock = new AtomicLong(1_000_000);

    @BeforeEach
    void setUp(@TempDir Path dir) throws IOException {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        world = server.addSimpleWorld("world");
        alice = server.addPlayer("Alice");
        alice.setGameMode(GameMode.SURVIVAL);
        Path guardiansDir = dir.resolve("guardians");
        Files.createDirectories(guardiansDir);
        try (InputStream in = Objects.requireNonNull(getClass().getResourceAsStream("/guardians/" + SENTINEL + ".yml"))) {
            Files.copy(in, guardiansDir.resolve(SENTINEL + ".yml"));
        }
        GuardianRegistry guardians = new GuardianRegistry(guardiansDir.toFile(), LOG);
        guardians.load();
        ArenaRegistry arenas = new ArenaRegistry(dir.toFile(), LOG, guardians);
        fights = new ArenaFights(plugin, arenas, clock::get);
        server.getPluginManager().registerEvents(fights, plugin);
        command = new BackToArenaCommand(fights, clock::get);

        arena = Arena.ofCorners(SENTINEL, world, 0, FLOOR_Y, 0, 29, 80, 29);
        arenas.set(arena);
        for (int cx = 0; cx <= 1; cx++) {
            for (int cz = 0; cz <= 1; cz++) {
                world.loadChunk(cx, cz); // ground is never read from a chunk that is not loaded
            }
        }
        floor(0, 29);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private void floor(int from, int to) {
        for (int x = from; x <= to; x++) {
            for (int z = 0; z <= 29; z++) {
                world.getBlockAt(x, FLOOR_Y, z).setType(Material.STONE);
            }
        }
    }

    private Location at(double x, double y, double z) {
        return new Location(world, x, y, z);
    }

    /** Alice inside the box when the Guardian rises at its center. */
    private void startFight() {
        alice.teleport(at(14, FLOOR_Y + 1, 14));
        boss = (LivingEntity) world.spawnEntity(at(15.5, FLOOR_Y + 1, 15.5), EntityType.RAVAGER);
        fights.start(arena, boss);
    }

    private String lastMessage(PlayerMock player) {
        var message = player.nextComponentMessage();
        String last = null;
        while (message != null) {
            last = PlainTextComponentSerializer.plainText().serialize(message);
            message = player.nextComponentMessage();
        }
        return last;
    }

    private void run(PlayerMock sender, String... args) {
        command.onCommand(sender, null, "backtoarena", args);
    }

    @Test
    void aFighterIsPutOnGroundInsideTheArenaFarFromTheGuardian() {
        startFight();

        run(alice);

        Location now = alice.getLocation();
        assertTrue(arena.contains(now), "inside the box, at " + now);
        assertEquals(FLOOR_Y + 1, now.getY(), 1.0e-9, "standing on the floor");
        assertTrue(Math.hypot(now.getX() - boss.getLocation().getX(), now.getZ() - boss.getLocation().getZ()) >= 12,
                "well away from the Guardian, at " + now);
    }

    @Test
    void aFighterWhoGotOutsideTheBoxIsLetBackIn() {
        startFight();
        alice.setLocation(at(200, 70, 200)); // what a glitch leaves behind; the lock only refuses moves it sees

        run(alice);

        assertTrue(arena.contains(alice.getLocation()), "the lock must let a teleport that lands inside through");
    }

    @Test
    void itIsNeverOverAVoidOrOnAnEdge() {
        for (int x = 0; x <= 15; x++) { // the whole west half is a void
            for (int z = 0; z <= 29; z++) {
                world.getBlockAt(x, FLOOR_Y, z).setType(Material.AIR);
            }
        }
        startFight();

        run(alice);

        Location now = alice.getLocation();
        assertTrue(now.getX() >= 17, "a spot beside the void would be an edge, at " + now);
        assertEquals(Material.STONE, world.getBlockAt(now.getBlockX(), FLOOR_Y, now.getBlockZ()).getType());
    }

    /** Everything nearer the Guardian than the far east strip is {@code hazard}; the strip is the only safe ground. */
    private void assertAvoids(Material hazard) {
        for (int x = 0; x <= 23; x++) {
            for (int z = 0; z <= 29; z++) {
                world.getBlockAt(x, FLOOR_Y + 1, z).setType(hazard);
            }
        }
        startFight();

        run(alice);

        Location now = alice.getLocation();
        assertTrue(now.getX() >= 24, "a spot in the clear strip, not " + now);
        assertFalse(HazardBlocks.UNSAFE.contains(world.getBlockAt(now.getBlockX(), now.getBlockY(), now.getBlockZ()).getType()));
    }

    @Test
    void itNeverPutsAFighterInWater() {
        assertAvoids(Material.WATER);
    }

    @Test
    void itNeverPutsAFighterInACobweb() {
        assertAvoids(Material.COBWEB);
    }

    @Test
    void itNeverPutsAFighterInPowderSnow() {
        assertAvoids(Material.POWDER_SNOW);
    }

    @Test
    void itNeverPutsAFighterInABubbleColumn() {
        assertAvoids(Material.BUBBLE_COLUMN);
    }

    @Test
    void itRefusesWhenNothingInTheArenaIsSafeToStandOn() {
        for (int x = 0; x <= 29; x++) {
            for (int z = 0; z <= 29; z++) {
                world.getBlockAt(x, FLOOR_Y, z).setType(Material.AIR);
            }
        }
        startFight();
        Location before = alice.getLocation();

        run(alice);

        assertEquals(before, alice.getLocation());
        assertTrue(lastMessage(alice).contains("no safe ground"));
    }

    @Test
    void itOnlyMovesTheFighterAndLeavesTheirModeAndPlaceInTheFight() {
        startFight();

        run(alice);

        assertTrue(fights.isFighter(alice));
        assertEquals(GameMode.ADVENTURE, alice.getGameMode());
    }

    @Test
    void aPlayerNotInAFightIsRefusedAndStaysPut() {
        Location before = alice.getLocation();

        run(alice);

        assertEquals("You are not in a Guardian fight.", lastMessage(alice));
        assertEquals(before, alice.getLocation());
    }

    @Test
    void aCreativeOpWatchingTheFightIsNotAFighterSoItDoesNothing() {
        startFight();
        PlayerMock op = server.addPlayer("Op");
        op.setGameMode(GameMode.CREATIVE);
        op.teleport(at(5, FLOOR_Y + 1, 5));
        Location before = op.getLocation();

        run(op);

        assertEquals("You are not in a Guardian fight.", lastMessage(op));
        assertEquals(before, op.getLocation());
        assertEquals(GameMode.CREATIVE, op.getGameMode());
    }

    @Test
    void itCannotBeSpammedButWorksAgainAfterTheCooldown() {
        startFight();
        run(alice);
        alice.setLocation(at(14, FLOOR_Y + 1, 14));
        lastMessage(alice);

        run(alice);
        assertTrue(lastMessage(alice).startsWith("Wait "), "second use inside the cooldown is refused");
        assertEquals(14, alice.getLocation().getX(), 1.0e-9, "and moves nobody");

        clock.addAndGet(BackToArenaCommand.COOLDOWN_MILLIS + 1);
        run(alice);
        assertTrue(Math.abs(alice.getLocation().getX() - 14) > 1 || Math.abs(alice.getLocation().getZ() - 14) > 1,
                "after the cooldown it sends them back again");
    }

    @Test
    void anOpCanSendAnotherFighterBackButAPlayerCannot() {
        startFight();
        alice.setLocation(at(14, FLOOR_Y + 1, 14));
        PlayerMock bob = server.addPlayer("Bob");
        run(bob, "Alice");
        assertEquals("You can only send yourself back.", lastMessage(bob));
        assertEquals(14, alice.getLocation().getX(), 1.0e-9);

        PlayerMock op = server.addPlayer("Op");
        op.addAttachment(plugin, BackToArenaCommand.PERMISSION_OTHERS, true);
        run(op, "Alice");

        assertTrue(Math.abs(alice.getLocation().getX() - 14) > 1 || Math.abs(alice.getLocation().getZ() - 14) > 1);
        assertEquals("Sent Alice back to the arena.", lastMessage(op));
    }

    @Test
    void theOpFormNamesWhoIsNotInAFightOrNotOnline() {
        PlayerMock op = server.addPlayer("Op");
        op.addAttachment(plugin, BackToArenaCommand.PERMISSION_OTHERS, true);

        run(op, "Alice");
        assertEquals("Alice is not in a Guardian fight.", lastMessage(op));
        run(op, "Nobody");
        assertEquals("No player called Nobody is online.", lastMessage(op));
    }

    @Test
    void onlyThoseAllowedToSendOthersGetPlayerNamesToTabComplete() {
        PlayerMock bob = server.addPlayer("Bob");
        PlayerMock op = server.addPlayer("Op");
        op.addAttachment(plugin, BackToArenaCommand.PERMISSION_OTHERS, true);

        assertEquals(List.of("Alice"), command.onTabComplete(op, null, "backtoarena", new String[] {"al"}));
        assertEquals(List.of(), command.onTabComplete(bob, null, "backtoarena", new String[] {"al"}));
        assertEquals(List.of(), command.onTabComplete(op, null, "backtoarena", new String[] {"alice", ""}));
    }

    @Test
    void theConsoleMustNameAPlayer() {
        command.onCommand(server.getConsoleSender(), null, "backtoarena", new String[0]);

        assertFalse(fights.isFighter(alice));
    }
}
