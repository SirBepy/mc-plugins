package dev.sirbepy.mc.claudebridge.command;

import dev.sirbepy.mc.claudebridge.config.ClaudeBridgeConfig;
import dev.sirbepy.mc.claudebridge.cooldown.CooldownTracker;
import dev.sirbepy.mc.claudebridge.data.TalkMode;
import dev.sirbepy.mc.claudebridge.heartbeat.HeartbeatTracker;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Handler;
import java.util.logging.LogRecord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Drives {@link ClaudeCommand#handle} directly (the sender-type/permission checks in execute()
 * need a real Brigadier CommandSourceStack, which the rest of this repo's command tests avoid
 * building too; see NickCommandBedrockTest). Covers the spec's accept-path contract: the exact
 * console log line, the inbox.jsonl append, and the cooldown gate.
 */
class ClaudeCommandTest {

    private ServerMock server;
    private PluginMock plugin;
    private PlayerMock player;
    private File inboxFile;
    private AtomicLong clock;
    private List<String> logMessages;

    @BeforeEach
    void setUp(@TempDir Path tempDir) {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin("ClaudeBridge");
        player = server.addPlayer("Steve");
        inboxFile = new File(tempDir.toFile(), "inbox.jsonl");
        clock = new AtomicLong(0L);

        logMessages = new ArrayList<>();
        Handler capture = new Handler() {
            @Override
            public void publish(LogRecord record) {
                logMessages.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        plugin.getLogger().setUseParentHandlers(false);
        plugin.getLogger().addHandler(capture);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    // ClaudeBridgeConfig(plugin) calls plugin.reloadConfig() internally, which (for a mock plugin
    // with no backing jar/file) discards any plugin.getConfig().set(...) seeded beforehand and
    // falls back to the hardcoded default - 20s, same as the spec and config.yml's own default -
    // so no seeding is needed here.
    //
    // Heartbeat defaults to "just received" here so these accept-path tests keep exercising the
    // "sent" reply they were written against; the online/offline branch gets its own tests below.
    private ClaudeCommand commandWithDefaultCooldown() {
        HeartbeatTracker heartbeat = new HeartbeatTracker(clock::get);
        heartbeat.recordHeartbeat();
        return commandWithHeartbeat(heartbeat);
    }

    private ClaudeCommand commandWithHeartbeat(HeartbeatTracker heartbeat) {
        return commandWithHeartbeat(heartbeat, TalkMode.SHENRON);
    }

    private ClaudeCommand claudeCommand() {
        HeartbeatTracker heartbeat = new HeartbeatTracker(clock::get);
        heartbeat.recordHeartbeat();
        return commandWithHeartbeat(heartbeat, TalkMode.CLAUDE);
    }

    private ClaudeCommand commandWithHeartbeat(HeartbeatTracker heartbeat, TalkMode mode) {
        ClaudeBridgeConfig config = new ClaudeBridgeConfig(plugin);
        CooldownTracker cooldown = new CooldownTracker(clock::get);
        return new ClaudeCommand(plugin, config, cooldown, inboxFile, heartbeat, mode);
    }

    private PlayerMock allowedPlayer(String name, String uuid) {
        PlayerMock p = new PlayerMock(server, name, UUID.fromString(uuid));
        server.addPlayer(p);
        return p;
    }

    private static String plain(PlayerMock p) {
        return PlainTextComponentSerializer.plainText().serialize(p.nextComponentMessage());
    }

    private List<String> inboxLines() throws Exception {
        if (!inboxFile.exists()) {
            return List.of();
        }
        return Files.readAllLines(inboxFile.toPath(), StandardCharsets.UTF_8);
    }

    @Test
    void acceptedMessageLogsTheExactConsoleLine() {
        ClaudeCommand command = commandWithDefaultCooldown();

        command.handle(player, "how do I craft a beacon?");

        assertEquals(1, logMessages.size());
        assertEquals("[ClaudeBridge] Steve (" + player.getUniqueId() + "): how do I craft a beacon?", logMessages.get(0));
    }

    @Test
    void acceptedMessageStripsNewlinesFromTheLoggedLine() {
        ClaudeCommand command = commandWithDefaultCooldown();

        // The validator already strips every control character (newlines included) before this
        // reaches the log line, so "removed" means gone, not replaced with a space.
        command.handle(player, "line one\nline two");

        assertEquals(1, logMessages.size());
        assertFalse(logMessages.get(0).contains("\n"));
        assertTrue(logMessages.get(0).endsWith("line oneline two"));
    }

    @Test
    void acceptedMessageAppendsOneInboxLineWithAllFields() throws Exception {
        ClaudeCommand command = commandWithDefaultCooldown();

        command.handle(player, "hello there");

        List<String> lines = inboxLines();
        assertEquals(1, lines.size());
        String line = lines.get(0);
        assertTrue(line.contains("\"player\":\"Steve\""), line);
        assertTrue(line.contains("\"uuid\":\"" + player.getUniqueId() + "\""), line);
        assertTrue(line.contains("\"message\":\"hello there\""), line);
        assertTrue(line.contains("\"time\":\""), line);
    }

    @Test
    void blankMessageIsRejectedWithNoLogAndNoInboxEntry() throws Exception {
        ClaudeCommand command = commandWithDefaultCooldown();

        command.handle(player, "   ");

        assertEquals(0, logMessages.size());
        assertEquals(0, inboxLines().size());
    }

    @Test
    void tooLongMessageIsRejectedWithNoLogAndNoInboxEntry() throws Exception {
        ClaudeCommand command = commandWithDefaultCooldown();

        command.handle(player, "a".repeat(257));

        assertEquals(0, logMessages.size());
        assertEquals(0, inboxLines().size());
    }

    @Test
    void secondMessageWithinCooldownWindowIsRejected() throws Exception {
        ClaudeCommand command = commandWithDefaultCooldown();

        command.handle(player, "first message");
        command.handle(player, "second message");

        // Only the first accepted message produced a log line / inbox entry; the cooldown
        // blocked the second without touching either.
        assertEquals(1, logMessages.size());
        assertEquals(1, inboxLines().size());
    }

    @Test
    void messageAfterCooldownElapsesIsAccepted() throws Exception {
        ClaudeCommand command = commandWithDefaultCooldown();

        command.handle(player, "first message");
        clock.set(20_000L);
        command.handle(player, "second message");

        assertEquals(2, logMessages.size());
        assertEquals(2, inboxLines().size());
    }

    @Test
    void rejectedAttemptDuringCooldownDoesNotExtendIt() throws Exception {
        ClaudeCommand command = commandWithDefaultCooldown();

        command.handle(player, "first message");
        clock.set(10_000L);
        command.handle(player, ""); // rejected as blank, must not touch the cooldown clock
        clock.set(20_000L);
        command.handle(player, "second message");

        assertEquals(2, logMessages.size());
        assertEquals(2, inboxLines().size());
    }

    // ClaudeBridgeConfig(plugin) on this mock plugin has no config file of its own, exactly like a
    // live plugins/ClaudeBridge/config.yml that predates a key, so every reply below comes from
    // the jar's bundled config.yml through ClaudeBridgeConfig's fallback.
    private static final String SPOKEN = "You speak to Shenron: hello";
    private static final String SENT = "Shenron is considering your words. His answer will show up in chat (usually within a minute).";
    private static final String OFFLINE = "Shenron is napping right now - I've got your message, he'll reply once he's back.";

    @Test
    void recentHeartbeatGetsTheSentReply() throws Exception {
        HeartbeatTracker heartbeat = new HeartbeatTracker(clock::get);
        heartbeat.recordHeartbeat();
        ClaudeCommand command = commandWithHeartbeat(heartbeat);

        command.handle(player, "hello");

        assertEquals(SPOKEN, plain(player));
        assertEquals(SENT, plain(player));
        // Still written through either way: the offline branch only changes the reply, never
        // whether the message reaches Shenron.
        assertEquals(1, inboxLines().size());
    }

    @Test
    void staleHeartbeatGetsTheOfflineReply() throws Exception {
        HeartbeatTracker heartbeat = new HeartbeatTracker(clock::get);
        heartbeat.recordHeartbeat();
        clock.set(46_000L); // past the 45s default threshold
        ClaudeCommand command = commandWithHeartbeat(heartbeat);

        command.handle(player, "hello");

        assertEquals(SPOKEN, plain(player));
        assertEquals(OFFLINE, plain(player));
        assertEquals(1, inboxLines().size());
    }

    @Test
    void noHeartbeatEverReceivedDefaultsToOfflineReply() throws Exception {
        // A fresh plugin boot (e.g. right after a live restart) must not assume Shenron is awake
        // just because nothing has proven otherwise yet.
        HeartbeatTracker heartbeat = new HeartbeatTracker(clock::get);
        ClaudeCommand command = commandWithHeartbeat(heartbeat);

        command.handle(player, "hello");

        assertEquals(SPOKEN, plain(player));
        assertEquals(OFFLINE, plain(player));
    }

    // ---- /shenron vs /claude ----

    private static final String BEPY = "a6f30e22-f8d5-4ae8-a69c-2f81662b1950";
    private static final String COFFIE = "7dca8f8e-2981-4925-a7d7-128395ca11b9";
    private static final String MIJO = "8c0c13b9-057a-4ac8-aacf-7b6c77f8742b";

    @Test
    void shenronIsOpenToAnyPlayerAndTagsTheInboxLineWithModeShenron() throws Exception {
        commandWithDefaultCooldown().handle(player, "hello");

        List<String> lines = inboxLines();
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).contains("\"mode\":\"shenron\""), lines.get(0));
    }

    @Test
    void claudeRefusesAPlayerOutsideTheAllowedListWithAPointerToShenron() throws Exception {
        claudeCommand().handle(player, "give me diamonds");

        assertEquals("/claude is only for the server owners. To talk to Shenron, use /shenron <message>.", plain(player));
        assertEquals(0, logMessages.size());
        assertEquals(0, inboxLines().size());
    }

    @Test
    void aRefusedClaudeAttemptDoesNotBurnTheCooldown() throws Exception {
        // The tracker is handed in so the test can read the refused player's own clock directly.
        CooldownTracker cooldown = new CooldownTracker(clock::get);
        HeartbeatTracker heartbeat = new HeartbeatTracker(clock::get);
        heartbeat.recordHeartbeat();
        ClaudeCommand command = new ClaudeCommand(plugin, new ClaudeBridgeConfig(plugin), cooldown, inboxFile,
                heartbeat, TalkMode.CLAUDE);

        command.handle(player, "first");

        assertEquals(0, cooldown.secondsRemaining(player.getUniqueId(), 20));
    }

    @Test
    void claudeAcceptsEachOfTheThreeAllowedPlayersByUuid() throws Exception {
        ClaudeCommand command = claudeCommand();

        command.handle(allowedPlayer("SirBepy", BEPY), "one");
        command.handle(allowedPlayer("CoffiebagSupreme", COFFIE), "two");
        command.handle(allowedPlayer("ImMijo", MIJO), "three");

        assertEquals(3, inboxLines().size());
    }

    @Test
    void claudeIsGatedOnUuidNotName() throws Exception {
        // A different account that merely carries an allowed player's name is still refused.
        PlayerMock impostor = new PlayerMock(server, "SirBepy", UUID.randomUUID());
        server.addPlayer(impostor);

        claudeCommand().handle(impostor, "do things");

        assertEquals(0, inboxLines().size());
    }

    @Test
    void claudeInboxLineCarriesModeClaudeAndTheSendersNameAndUuid() throws Exception {
        PlayerMock bepy = allowedPlayer("SirBepy", BEPY);

        claudeCommand().handle(bepy, "implement it");

        String line = inboxLines().get(0);
        assertTrue(line.contains("\"mode\":\"claude\""), line);
        assertTrue(line.contains("\"player\":\"SirBepy\""), line);
        assertTrue(line.contains("\"uuid\":\"" + BEPY + "\""), line);
        assertTrue(line.contains("\"message\":\"implement it\""), line);
    }

    @Test
    void claudeRepliesAsPlainClaudeNotShenron() throws Exception {
        PlayerMock bepy = allowedPlayer("SirBepy", BEPY);

        claudeCommand().handle(bepy, "hi");

        assertEquals("You tell Claude: hi", plain(bepy));
        assertEquals("Sent. Claude's answer will show up in chat (usually within a minute).", plain(bepy));
    }

    @Test
    void claudeConsoleLineIsMarkedAndShenronLineIsNot() {
        PlayerMock bepy = allowedPlayer("SirBepy", BEPY);

        claudeCommand().handle(bepy, "hi");

        assertEquals("[ClaudeBridge] SirBepy (" + BEPY + ") [claude]: hi", logMessages.get(0));
    }
}
