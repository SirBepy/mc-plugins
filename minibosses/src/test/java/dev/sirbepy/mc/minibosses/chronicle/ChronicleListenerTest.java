package dev.sirbepy.mc.minibosses.chronicle;

import dev.sirbepy.mc.guild.events.GuardianDefeatedEvent;
import dev.sirbepy.mc.minibosses.arena.Arena;
import dev.sirbepy.mc.minibosses.arena.ArenaRegistry;
import dev.sirbepy.mc.minibosses.progress.GuardianKills;
import dev.sirbepy.mc.minibosses.registry.GuardianRegistry;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.sentinel.SentinelFight;
import dev.sirbepy.mc.minibosses.tyrant.TyrantFight;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The player-facing half of the Chronicles: spoken lines and fragments on a kill. */
class ChronicleListenerTest {

    private static final Logger LOG = Logger.getLogger("chronicle-listener-test");

    private ServerMock server;
    private PlayerMock alice;
    private GuardianKills kills;
    private Chronicle chronicle;
    private ChronicleListener listener;
    private ArenaRegistry arenas;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        server = MockBukkit.mock();
        PluginMock plugin = MockBukkit.createMockPlugin();
        server.addSimpleWorld("world");
        alice = server.addPlayer("Alice");
        String yaml;
        try (InputStream in = Objects.requireNonNull(getClass().getResourceAsStream("/chronicles-test.yml"))) {
            yaml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        kills = new GuardianKills(tempDir.toFile(), LOG);
        chronicle = new Chronicle(ChronicleText.parse(yaml), new ChronicleProgress(tempDir.toFile(), LOG), kills, new Random(0));
        ChroniclerNpc npc = new ChroniclerNpc(plugin, tempDir.toFile(), LOG, id -> false);
        npc.setLook("Scribe", "Test Chronicler", net.kyori.adventure.text.format.TextColor.color(0x112233));
        arenas = new ArenaRegistry(tempDir.toFile(), LOG, new GuardianRegistry(tempDir.toFile(), LOG));
        listener = new ChronicleListener(plugin, chronicle, npc, arenas);
        server.getPluginManager().registerEvents(listener, plugin);
    }

    /**
     * An 11x11 arena around (x, z) in open air, where the Guardian rises on y 65, one above the lowest
     * corner. No floor block: MockBukkit hands out a block's own Location, which center() would shift.
     */
    private void arena(String guardianId, WorldMock world, int x, int z) {
        arenas.set(Arena.ofCorners(guardianId, world, x - 5, 64, z - 5, x + 5, 74, z + 5));
    }

    private List<String> talkThrough() {
        listener.talk(alice);
        server.getScheduler().performTicks(ChronicleListener.LINE_GAP_TICKS * 5);
        List<String> heard = new ArrayList<>();
        for (String line = next(); line != null; line = next()) {
            heard.add(line);
        }
        return heard;
    }

    @Test
    void theChroniclerAndJournalSayWhereTheHuntedGuardianRisesAndNoOther() {
        arena(SentinelFight.GUARDIAN_ID, server.addSimpleWorld("over"), 100, -200);
        WorldMock nether = server.addSimpleWorld("nether");
        nether.setEnvironment(World.Environment.NETHER);
        arena(TyrantFight.GUARDIAN_ID, nether, 30, 40);
        String sentinel = "The Guardian you hunt rises in the Overworld at x 100, y 65, z -200.";
        String tyrant = "The Guardian you hunt rises in the Nether at x 30, y 65, z 40.";

        assertEquals(List.of("Scribe: prologue 1", "Scribe: prologue 2", "Scribe: " + sentinel), talkThrough());
        assertEquals(List.of("Scribe: waiting one", "Scribe: " + sentinel), talkThrough());
        assertEquals(List.of("prologue page", "hunt one", sentinel), listener.journalPages(alice.getUniqueId()));

        chronicle.progress().setStage(alice.getUniqueId(), 3);
        assertEquals(List.of("Scribe: waiting two", "Scribe: " + tyrant), talkThrough());
        assertEquals(List.of("prologue page", "page one", "discovery one page", "hunt two", tyrant),
                listener.journalPages(alice.getUniqueId()));
    }

    @Test
    void noArenaSpotIsToldWithoutAHuntOrARegisteredArena() {
        UUID id = alice.getUniqueId();
        assertEquals(List.of(), listener.journalPages(id), "never met the Chronicler");
        assertEquals(List.of("Scribe: prologue 1", "Scribe: prologue 2"), talkThrough(), "no arena registered");
        assertEquals(List.of("prologue page", "hunt one"), listener.journalPages(id));

        WorldMock world = server.addSimpleWorld("over");
        arena(SentinelFight.GUARDIAN_ID, world, 100, -200);
        arena(TyrantFight.GUARDIAN_ID, world, 30, 40);
        for (int stage : new int[] {2, chronicle.finaleStage(), chronicle.doneStage()}) {
            chronicle.progress().setStage(id, stage);
            assertTrue(listener.journalPages(id).stream().noneMatch(page -> page.contains("rises in")),
                    "no current Guardian at stage " + stage);
        }
        chronicle.progress().setStage(id, 2);
        assertEquals(List.of("Scribe: reminder one"), talkThrough());

        chronicle.progress().setStage(id, 1);
        kills.record(SentinelFight.GUARDIAN_ID, Tier.NORMAL, Set.of(id));
        assertEquals(List.of("Scribe: told one"), talkThrough(), "the next Guardian is not reached yet");
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private String next() {
        var message = alice.nextComponentMessage();
        return message == null ? null : PlainTextComponentSerializer.plainText().serialize(message);
    }

    @Test
    void talkingSpeaksEachLineInTurnAndIgnoresClicksMidSpeech() {
        listener.talk(alice);
        listener.talk(alice);
        server.getScheduler().performTicks(ChronicleListener.LINE_GAP_TICKS * 2);

        assertEquals("Scribe: prologue 1", next());
        assertEquals("Scribe: prologue 2", next());
        assertNull(next(), "a click while she is still speaking must not start a second conversation");
        assertEquals(1, chronicle.stage(alice.getUniqueId()));
    }

    @Test
    void linesAfterARejoinReachTheNewConnection() {
        listener.talk(alice);
        server.getScheduler().performTicks(1);
        alice.disconnect();
        // A rejoin builds a new Player object under the same UUID; the old handle stays offline.
        PlayerMock rejoined = new PlayerMock(server, "Alice", alice.getUniqueId());
        server.addPlayer(rejoined);

        server.getScheduler().performTicks(ChronicleListener.LINE_GAP_TICKS * 2);

        var lines = new java.util.ArrayList<String>();
        for (var m = rejoined.nextComponentMessage(); m != null; m = rejoined.nextComponentMessage()) {
            lines.add(PlainTextComponentSerializer.plainText().serialize(m));
        }
        assertTrue(lines.contains("Scribe: prologue 2"), "the second line reaches the player's new handle, got " + lines);
    }

    @Test
    void aGuardianKillHandsEachStartedFighterOneFragment() {
        chronicle.talk(alice.getUniqueId());
        GuardianDefeatedEvent event = new GuardianDefeatedEvent(SentinelFight.GUARDIAN_ID, Tier.NORMAL.name(),
                Set.of(alice.getUniqueId()));

        server.getPluginManager().callEvent(event);
        server.getPluginManager().callEvent(event);

        long fragments = Arrays.stream(alice.getInventory().getContents())
                .filter(item -> item != null && item.getType() == Material.PAPER).mapToInt(ItemStack::getAmount).sum();
        assertEquals(1, fragments, "a repeat kill must not drop a second copy");
    }

    @Test
    void aFighterWhoNeverMetTheChroniclerGetsNoFragment() {
        server.getPluginManager().callEvent(new GuardianDefeatedEvent(SentinelFight.GUARDIAN_ID, Tier.NORMAL.name(),
                Set.of(alice.getUniqueId())));

        assertTrue(Arrays.stream(alice.getInventory().getContents()).allMatch(item -> item == null));
    }

    private long books(PlayerMock player) {
        return Arrays.stream(player.getInventory().getContents())
                .filter(item -> item != null && item.getType() == Material.WRITTEN_BOOK).count();
    }

    @Test
    void aPlayerWhoLogsOffMidFinaleStillGetsTheBookOnceOnRejoin() {
        chronicle.progress().setStage(alice.getUniqueId(), chronicle.finaleStage());
        listener.talk(alice);
        alice.disconnect();
        server.getScheduler().performTicks(ChronicleListener.LINE_GAP_TICKS * 5);

        alice.reconnect();
        assertEquals(1, books(alice), "the book arrives on the next join");

        alice.disconnect();
        alice.reconnect();
        assertEquals(1, books(alice), "and only once");
    }

    @Test
    void aPlayerWhoStaysGetsTheBookWhenTheFinaleEndsAndNotAgainOnRejoin() {
        chronicle.progress().setStage(alice.getUniqueId(), chronicle.finaleStage());
        listener.talk(alice);
        server.getScheduler().performTicks(ChronicleListener.LINE_GAP_TICKS * 5);
        assertEquals(1, books(alice));

        alice.disconnect();
        alice.reconnect();
        assertEquals(1, books(alice));
    }

    @Test
    void aFinishedPlayerFromBeforeTheFlagExistedIsNotHandedAnotherBook() {
        chronicle.progress().setStage(alice.getUniqueId(), chronicle.doneStage());
        alice.disconnect();
        alice.reconnect();
        assertEquals(0, books(alice));
    }
}
