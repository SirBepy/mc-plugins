package dev.sirbepy.mc.almanac;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.sirbepy.mc.almanac.command.AlmanacCommand;
import dev.sirbepy.mc.almanac.gui.AlmanacMenus;
import dev.sirbepy.mc.core.gui.Menu;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandRegistrationFlag;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.configuration.PluginMeta;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.command.ConsoleCommandSenderMock;

import java.io.File;
import java.util.Collection;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Drives /almanac through a real Brigadier dispatcher built by {@link AlmanacCommand#registerInto}. */
class CommandTest extends AlmanacTestBase {

    private CommandDispatcher<CommandSourceStack> dispatcher;
    private ConsoleCommandSenderMock consoleSender;
    private CommandSourceStack console;
    private final AtomicInteger reloads = new AtomicInteger();

    @BeforeEach
    void setUpCommand() {
        FakeRegistrar registrar = new FakeRegistrar();
        new AlmanacCommand(service, menus, prestige, announcer, claims, eggs, trades, () -> {
            reloads.incrementAndGet();
            return null;
        }).registerInto(registrar);
        dispatcher = registrar.dispatcher;
        consoleSender = server.getConsoleSender();
        console = new FakeSourceStack(consoleSender);
    }

    private static String plain(net.kyori.adventure.text.Component text) {
        return PlainTextComponentSerializer.plainText().serialize(text);
    }

    @Test
    void claimHandsOverAWaitingRewardOnceAndSaysSo() throws Exception {
        giveSet(alice, "keeper_of_the_herd");
        dispatcher.execute("almanac claim", new FakeSourceStack(alice));
        assertTrue(plain(alice.nextComponentMessage()).contains("Antlered Helmet"));
        dispatcher.execute("almanac claim", new FakeSourceStack(alice));
        assertTrue(plain(alice.nextComponentMessage()).contains("nothing to claim"));
    }

    @Test
    void claimFromTheConsoleOnlyExplains() throws Exception {
        dispatcher.execute("almanac claim", console);
        assertTrue(consoleSender.nextMessage().contains("Only players"));
    }

    @Test
    void sellEggsWithNoEggsSaysSo() throws Exception {
        dispatcher.execute("almanac sell eggs", new FakeSourceStack(alice));
        assertTrue(plain(alice.nextComponentMessage()).contains("no golden eggs"));
    }

    @Test
    void regrantRequeuesADeliveredRewardAndRejectsAnUnknownOne() throws Exception {
        giveSet(alice, "keeper_of_the_herd");
        claims.claim(alice);
        dispatcher.execute("almanac admin regrant Alice antler_helmet", console);
        assertTrue(service.collection(alice.getUniqueId()).rewards().isPending("antler_helmet"));
        dispatcher.execute("almanac admin regrant Alice nonsense", console);
        assertTrue(consoleSender.nextMessage().contains("Queued"));
        assertTrue(consoleSender.nextMessage().contains("No reward"));
    }

    @Test
    void almanacOpensTheMenuForAPlayer() throws Exception {
        dispatcher.execute("almanac", new FakeSourceStack(alice));
        assertTrue(alice.getOpenInventory().getTopInventory().getHolder() instanceof Menu);
    }

    @Test
    void almanacFromTheConsoleOnlyExplains() throws Exception {
        dispatcher.execute("almanac", console);
        assertTrue(consoleSender.nextMessage().contains("Only players"));
    }

    @Test
    void adminGiveAddsThePieceAndTellsThePlayer() throws Exception {
        dispatcher.execute("almanac admin give Alice gt_trowel", console);
        assertTrue(owns(alice, "gt_trowel"));
        assertTrue(plain(alice.nextComponentMessage()).contains("Worn Trowel"));
    }

    @Test
    void adminGiveRejectsAnUnknownPieceAndPlayer() throws Exception {
        dispatcher.execute("almanac admin give Alice nope", console);
        assertTrue(consoleSender.nextMessage().contains("No piece"));
        assertEquals(0, totalOwned(alice));

        dispatcher.execute("almanac admin give Nobody gt_trowel", console);
        assertTrue(consoleSender.nextMessage().contains("has joined"));
    }

    @Test
    void adminResetClearsTheCollection() throws Exception {
        giveSet(alice, "green_thumb");
        dispatcher.execute("almanac admin reset Alice", console);
        assertEquals(0, totalOwned(alice));
    }

    @Test
    void adminEditsOfAnOfflinePlayerAreSavedAndNotLeftInTheCache() throws Exception {
        UUID offline = UUID.randomUUID();
        File players = new File(dataDir.toFile(), "players");
        dispatcher.execute("almanac admin give " + offline + " gt_trowel", console);
        assertFalse(service.store().isLoaded(offline));
        assertTrue(new dev.sirbepy.mc.almanac.data.AlmanacStore(players, java.util.logging.Logger.getLogger("t")).get(offline).owns("gt_trowel"));

        dispatcher.execute("almanac admin regrant " + offline + " antler_helmet", console);
        assertFalse(service.store().isLoaded(offline));
        assertTrue(new dev.sirbepy.mc.almanac.data.AlmanacStore(players, java.util.logging.Logger.getLogger("t")).get(offline)
                .rewards().isPending("antler_helmet"));

        dispatcher.execute("almanac admin reset " + offline, console);
        assertFalse(service.store().isLoaded(offline));
        assertFalse(new dev.sirbepy.mc.almanac.data.AlmanacStore(players, java.util.logging.Logger.getLogger("t")).get(offline).owns("gt_trowel"));
    }

    @Test
    void tradeNeedsAnOnlineTargetAndAPlayerSender() throws Exception {
        dispatcher.execute("almanac trade Nobody", new FakeSourceStack(alice));
        assertTrue(plain(alice.nextComponentMessage()).contains("not online"));
        dispatcher.execute("almanac trade Alice", console);
        assertTrue(consoleSender.nextMessage().contains("Only players"));
        var bob = server.addPlayer("Bob");
        dispatcher.execute("almanac trade Bob", new FakeSourceStack(alice));
        assertTrue(trades.hasRequest(alice.getUniqueId(), bob.getUniqueId()));
    }

    @Test
    void aFailedReloadIsReportedAndSuccessIsToo() throws Exception {
        FakeRegistrar registrar = new FakeRegistrar();
        new AlmanacCommand(service, menus, prestige, announcer, claims, eggs, trades, () -> "sets.yml is broken").registerInto(registrar);
        registrar.dispatcher.execute("almanac reload", console);
        assertTrue(consoleSender.nextMessage().contains("sets.yml is broken"));
        dispatcher.execute("almanac reload", console);
        assertTrue(consoleSender.nextMessage().contains("reloaded"));
    }

    @Test
    void reloadRunsTheReloadHook() throws Exception {
        dispatcher.execute("almanac reload", console);
        assertEquals(1, reloads.get());
    }

    @Test
    void aPlayerWithoutThePermissionCannotUseAdminSubcommands() {
        CommandSourceStack asAlice = new FakeSourceStack(alice);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("almanac admin give Alice gt_trowel", asAlice));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("almanac admin reset Alice", asAlice));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("almanac reload", asAlice));
        assertFalse(owns(alice, "gt_trowel"));
        assertEquals(0, reloads.get());
    }

    private static final class FakeRegistrar implements Commands {
        private final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();

        @Override
        public CommandDispatcher<CommandSourceStack> getDispatcher() {
            return dispatcher;
        }

        @Override
        public Set<String> register(LiteralCommandNode<CommandSourceStack> command, String description, Collection<String> aliases) {
            dispatcher.getRoot().addChild(command);
            return Set.of(command.getLiteral());
        }

        @Override
        public Set<String> register(PluginMeta pluginMeta, LiteralCommandNode<CommandSourceStack> command, String description,
                Collection<String> aliases) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Set<String> registerWithFlags(PluginMeta pluginMeta, LiteralCommandNode<CommandSourceStack> command,
                String description, Collection<String> aliases, Set<CommandRegistrationFlag> flags) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Set<String> register(String namespace, String description, Collection<String> aliases, BasicCommand command) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Set<String> register(PluginMeta pluginMeta, String namespace, String description, Collection<String> aliases,
                BasicCommand command) {
            throw new UnsupportedOperationException();
        }
    }

    /** Only {@link CommandSourceStack#getSender()} is on any path these tests exercise. */
    private static final class FakeSourceStack implements CommandSourceStack {
        private final CommandSender sender;

        FakeSourceStack(CommandSender sender) {
            this.sender = sender;
        }

        @Override
        public Location getLocation() {
            throw new UnsupportedOperationException();
        }

        @Override
        public CommandSender getSender() {
            return sender;
        }

        @Override
        public Entity getExecutor() {
            return null;
        }

        @Override
        public Player getPlayerOrThrow() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Entity getEntityOrThrow() {
            throw new UnsupportedOperationException();
        }

        @Override
        public CommandSourceStack withLocation(Location location) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CommandSourceStack withExecutor(Entity executor) {
            throw new UnsupportedOperationException();
        }
    }
}
