package dev.sirbepy.mc.tweaks.packnotice;

import dev.sirbepy.mc.core.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The outdated-modpack notice: told once, with a link; silent for current, dev, no-mod and junk. */
class PackNoticeTest {

    private static final String URL = "https://mc.sirbepy.dev/java/#mods";

    private ServerMock server;
    private Plugin plugin;
    private PlayerMock player;
    private String latest = "1.9.7";
    private PackNotice notice;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin("Tweaks");
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new InputStreamReader(
                Objects.requireNonNull(getClass().getResourceAsStream("/config.yml")), StandardCharsets.UTF_8));
        notice = new PackNotice(plugin, new Messages(config.getConfigurationSection("messages")), () -> latest, () -> URL);
        server.getPluginManager().registerEvents(notice, plugin);
        player = server.addPlayer("Alice");
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private void hello(String json) {
        notice.onPluginMessageReceived(PackNotice.CHANNEL, player, json.getBytes(StandardCharsets.UTF_8));
    }

    private void helloPack(String pack) {
        hello("{\"op\":\"hello\",\"mod\":\"1.0.7\",\"pack\":\"" + pack + "\"}");
    }

    private static String plain(Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    private static String clickUrl(Component c) {
        ClickEvent own = c.clickEvent();
        if (own != null && own.action() == ClickEvent.Action.OPEN_URL) {
            return ((ClickEvent.Payload.Text) own.payload()).value();
        }
        for (Component child : c.children()) {
            String found = clickUrl(child);
            if (found != null) return found;
        }
        return null;
    }

    @Test
    void anOutdatedPackGetsOneLineWithAClickableLink() {
        helloPack("1.9.6");

        Component line = player.nextComponentMessage();
        assertNotNull(line);
        assertTrue(plain(line).contains("1.9.6"));
        assertTrue(plain(line).contains("1.9.7"));
        assertEquals(URL, clickUrl(line));
        assertNull(player.nextComponentMessage());
    }

    @Test
    void aCurrentOrNewerPackIsToldNothing() {
        helloPack("1.9.7");
        helloPack("1.9.8");

        assertNull(player.nextComponentMessage());
    }

    @Test
    void aSecondHelloInTheSameSessionIsSilent() {
        helloPack("1.9.6");
        player.nextComponentMessage();

        helloPack("1.9.6");

        assertNull(player.nextComponentMessage());
    }

    @Test
    void rejoiningIsToldAgain() {
        helloPack("1.9.6");
        player.nextComponentMessage();
        java.util.UUID id = player.getUniqueId();
        player.disconnect();
        // Same UUID: only the quit handler's cleanup can make the second hello speak.
        player = new PlayerMock(server, "Alice", id);
        server.addPlayer(player);

        helloPack("1.9.6");

        assertNotNull(player.nextComponentMessage());
    }

    @Test
    void aDevBuildWithNoStampedPackIsToldNothing() {
        helloPack("");

        assertNull(player.nextComponentMessage());
    }

    /** The version text is spliced into a MiniMessage template, so a hostile client must not get a tag through. */
    @Test
    void aVersionThatIsNotADottedNumberIsIgnoredNotSplicedIn() {
        helloPack("<click:run_command:'/op Alice'>1.0");

        assertNull(player.nextComponentMessage());
    }

    @Test
    void junkOnTheChannelIsIgnored() {
        hello("not json");
        hello("[1,2]");
        hello("{\"op\":\"click\",\"pack\":\"1.0\"}");
        hello("{\"op\":\"hello\"}");
        hello("{\"op\":\"hello\",\"pack\":{\"a\":1}}");

        assertNull(player.nextComponentMessage());
    }

    @Test
    void aBlankLatestVersionTurnsTheNoticeOff() {
        latest = "";

        helloPack("1.0.0");

        assertNull(player.nextComponentMessage());
    }

    @Test
    void aPlayerWithoutTheModNeverRegistersAChannelAndIsToldNothing() {
        server.getScheduler().performTicks(PackNotice.HELLO_GRACE_TICKS + 10);

        assertNull(player.nextComponentMessage());
    }

    @Test
    void aModTooOldToSayHelloIsToldOnceTheGraceRunsOutWhenThePackItWantsExists() {
        server.getPluginManager().callEvent(new PlayerRegisterChannelEvent(player, PackNotice.OLD_MOD_CHANNEL));

        server.getScheduler().performTicks(PackNotice.HELLO_GRACE_TICKS - 1);
        assertNull(player.nextComponentMessage());
        server.getScheduler().performTicks(2);

        Component line = player.nextComponentMessage();
        assertNotNull(line);
        assertTrue(plain(line).contains("old version"));
        assertEquals(URL, clickUrl(line));
    }

    @Test
    void aModThatSaysHelloInTimeIsNotTreatedAsTooOld() {
        server.getPluginManager().callEvent(new PlayerRegisterChannelEvent(player, PackNotice.OLD_MOD_CHANNEL));
        helloPack("1.9.7");

        server.getScheduler().performTicks(PackNotice.HELLO_GRACE_TICKS + 10);

        assertNull(player.nextComponentMessage());
    }

    /** Before any pack with the handshake exists, a silent mod is not outdated: there is nothing newer to send it to. */
    @Test
    void aSilentOldModIsLeftAloneWhileTheLatestPackPredatesTheHandshake() {
        latest = "1.9.6";
        server.getPluginManager().callEvent(new PlayerRegisterChannelEvent(player, PackNotice.OLD_MOD_CHANNEL));

        server.getScheduler().performTicks(PackNotice.HELLO_GRACE_TICKS + 10);

        assertNull(player.nextComponentMessage());
    }

    @Test
    void registeringSomeOtherChannelStartsNoGraceCheck() {
        server.getPluginManager().callEvent(new PlayerRegisterChannelEvent(player, "guild:ui"));

        server.getScheduler().performTicks(PackNotice.HELLO_GRACE_TICKS + 10);

        assertNull(player.nextComponentMessage());
    }
}
