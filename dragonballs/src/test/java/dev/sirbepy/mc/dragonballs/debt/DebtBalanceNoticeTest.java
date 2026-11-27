package dev.sirbepy.mc.dragonballs.debt;

import dev.sirbepy.mc.dragonballs.config.DragonBallsConfig;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The debt line under Essentials' {@code /balance}: sent a tick after the command, only for a debtor,
 * and only when the command really is Essentials' own.
 */
class DebtBalanceNoticeTest {

    private static final String CONFIG = """
            debt-curse:
              tiers:
                - { debt: 30000, effects: { slowness: 1 } }
                - { debt: 90000, effects: { slowness: 2, mining_fatigue: 1, weakness: 1 } }
            messages:
              balance-debt: "you owe <debt><curse>."
              balance-debt-other: "<player> owes <debt><curse>."
            """;

    private ServerMock server;
    private PluginMock plugin;
    private DebtLedger ledger;
    private PlayerMock player;

    /** A stand-in command: Essentials' real /balance is a plugin.yml command with these aliases. */
    private static final class FakeCommand extends Command {
        FakeCommand(String name, List<String> aliases) {
            super(name, "", "/" + name, aliases);
        }

        @Override
        public boolean execute(CommandSender sender, String label, String[] args) {
            return true;
        }
    }

    @BeforeEach
    void setUp(@TempDir Path dir) throws Exception {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(CONFIG);
        DragonBallsConfig config = new DragonBallsConfig(yaml);
        ledger = new DebtLedger(new File(dir.toFile(), "debt.yml"), Logger.getLogger("balance-notice-test"));
        server.getPluginManager().registerEvents(new DebtBalanceNotice(plugin, ledger, () -> config), plugin);
        server.getCommandMap().register("essentials", new FakeCommand("balance", List.of("bal", "money")));
        player = server.addPlayer("Debtor");
        player.addAttachment(plugin, "essentials.balance", true);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    /** Runs the command as the player, lets the next tick pass, and returns the one line sent (or null). */
    private String after(PlayerMock who, String command) {
        server.getPluginManager().callEvent(new PlayerCommandPreprocessEvent(who, command));
        assertNull(who.nextComponentMessage(), "nothing may be sent in the command's own tick");
        server.getScheduler().performOneTick();
        var message = who.nextComponentMessage();
        String text = message == null ? null : PlainTextComponentSerializer.plainText().serialize(message);
        assertNull(who.nextComponentMessage(), "at most one line");
        return text;
    }

    @Test
    void aDebtorSeesTheirDebtAndCurseAfterBalance() {
        ledger.charge(player.getUniqueId(), 96763.16);
        assertEquals("you owe 96763.16 (Slowness II, Mining Fatigue I, Weakness I).", after(player, "/balance"));
    }

    @Test
    void belowTheFirstCurseTierOnlyTheAmountShows() {
        ledger.charge(player.getUniqueId(), 500);
        assertEquals("you owe 500.", after(player, "/balance"));
    }

    @Test
    void everyEssentialsAliasAndTheNamespacedFormCount() {
        ledger.charge(player.getUniqueId(), 500);
        assertEquals("you owe 500.", after(player, "/bal"));
        assertEquals("you owe 500.", after(player, "/MONEY"));
        assertEquals("you owe 500.", after(player, "/essentials:balance"));
    }

    @Test
    void someoneWithNoDebtSeesNothingExtra() {
        assertNull(after(player, "/balance"));
    }

    @Test
    void otherCommandsAreIgnored() {
        ledger.charge(player.getUniqueId(), 500);
        assertNull(after(player, "/pay Debtor 5"));
        assertNull(after(player, "/balancetop"));
    }

    @Test
    void aBalanceCommandFromAnotherPluginIsIgnored() {
        ledger.charge(player.getUniqueId(), 500);
        server.getCommandMap().getKnownCommands().put("balance", new FakeCommand("balance", List.of()));
        assertNull(after(player, "/balance"));
        assertEquals("you owe 500.", after(player, "/bal"));
    }

    @Test
    void anAdminCheckingADebtorIsToldWhoOwes() {
        PlayerMock admin = server.addPlayer("Admin");
        admin.addAttachment(plugin, "essentials.balance", true);
        admin.addAttachment(plugin, "essentials.balance.others", true);
        ledger.charge(player.getUniqueId(), 40000);
        assertEquals("Debtor owes 40000 (Slowness I).", after(admin, "/balance Debtor"));
        assertEquals("Debtor owes 40000 (Slowness I).", after(admin, "/bal debtor"));
    }

    @Test
    void checkingYourOwnNameGetsTheOwnLine() {
        ledger.charge(player.getUniqueId(), 500);
        assertEquals("you owe 500.", after(player, "/balance Debtor"));
    }

    @Test
    void checkingSomeoneElseWithoutTheOthersPermissionSaysNothing() {
        PlayerMock nosy = server.addPlayer("Nosy");
        nosy.addAttachment(plugin, "essentials.balance", true);
        ledger.charge(player.getUniqueId(), 500);
        assertNull(after(nosy, "/balance Debtor"));
    }

    @Test
    void anUnknownPlayerSaysNothing() {
        player.addAttachment(plugin, "essentials.balance.others", true);
        ledger.charge(player.getUniqueId(), 500);
        assertNull(after(player, "/balance NobodyByThatName"));
    }

    @Test
    void aPlayerEssentialsRefusedSeesNoDebtLine() {
        PlayerMock outsider = server.addPlayer("Outsider");
        ledger.charge(outsider.getUniqueId(), 500);
        assertNull(after(outsider, "/balance"));
    }

    @Test
    void aCancelledCommandSendsNothing() {
        ledger.charge(player.getUniqueId(), 500);
        var event = new PlayerCommandPreprocessEvent(player, "/balance");
        event.setCancelled(true);
        server.getPluginManager().callEvent(event);
        server.getScheduler().performOneTick();
        assertNull(player.nextComponentMessage());
    }
}
