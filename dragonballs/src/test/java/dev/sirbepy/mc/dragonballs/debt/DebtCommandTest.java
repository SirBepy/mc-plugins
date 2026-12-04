package dev.sirbepy.mc.dragonballs.debt;

import dev.sirbepy.mc.dragonballs.config.DragonBallsConfig;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.ServicePriority;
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
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** {@code /debt pay}: coins already held settle the debt, never more than owed or held. */
class DebtCommandTest {

    private static final String CONFIG = """
            messages:
              debt-show: "owe <debt>."
              debt-none: "nothing owed."
              debt-paid: "paid <paid>, left <debt>."
              debt-pay-failed: "nothing paid."
            """;

    private PluginMock plugin;
    private ServerMock server;
    private DebtLedger ledger;
    private DebtCommand command;
    private PlayerMock player;

    @TempDir
    Path dir;

    @BeforeEach
    void setUp() throws Exception {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(CONFIG);
        DragonBallsConfig config = new DragonBallsConfig(yaml);
        ledger = new DebtLedger(new File(dir.toFile(), "debt.yml"), Logger.getLogger("debt-command-test"));
        command = new DebtCommand(ledger, new DebtCurseTask(ledger, () -> config), () -> config);
        player = server.addPlayer("Debtor");
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private FakeEconomy economyWith(double balance) {
        FakeEconomy economy = new FakeEconomy(balance);
        server.getServicesManager().register(Economy.class, economy, plugin, ServicePriority.Normal);
        return economy;
    }

    private String reply() {
        return PlainTextComponentSerializer.plainText().serialize(player.nextComponentMessage());
    }

    @Test
    void payingEverythingTakesOnlyWhatIsOwed() {
        FakeEconomy economy = economyWith(19000);
        ledger.charge(player.getUniqueId(), 15000);

        command.pay(player, Double.MAX_VALUE);

        assertEquals(4000, economy.getBalance(player));
        assertEquals(0, ledger.debtOf(player.getUniqueId()));
        assertEquals("paid 15000, left 0.", reply());
    }

    @Test
    void aPoorDebtorPaysTheirWholeBalanceAndStillOwesTheRest() {
        FakeEconomy economy = economyWith(1000);
        ledger.charge(player.getUniqueId(), 15000);

        command.pay(player, Double.MAX_VALUE);

        assertEquals(0, economy.getBalance(player));
        assertEquals(14000, ledger.debtOf(player.getUniqueId()));
    }

    @Test
    void aNamedAmountPaysOnlyThatMuch() {
        FakeEconomy economy = economyWith(19000);
        ledger.charge(player.getUniqueId(), 15000);

        command.pay(player, 500);

        assertEquals(18500, economy.getBalance(player));
        assertEquals(14500, ledger.debtOf(player.getUniqueId()));
    }

    @Test
    void partPaymentsInCentsLeaveNoFloatResidue() {
        economyWith(100);
        ledger.charge(player.getUniqueId(), 0.3);

        command.pay(player, 0.1);

        assertEquals(0.2, ledger.debtOf(player.getUniqueId()));
    }

    @Test
    void anEmptyBalancePaysNothing() {
        economyWith(0);
        ledger.charge(player.getUniqueId(), 15000);

        command.pay(player, Double.MAX_VALUE);

        assertEquals(15000, ledger.debtOf(player.getUniqueId()));
        assertEquals("nothing paid.", reply());
    }

    @Test
    void someoneWithoutDebtKeepsTheirCoins() {
        FakeEconomy economy = economyWith(19000);

        command.pay(player, Double.MAX_VALUE);

        assertEquals(19000, economy.getBalance(player));
        assertEquals("nothing owed.", reply());
    }

    @Test
    void plainDebtShowsTheAmount() {
        ledger.charge(player.getUniqueId(), 15000);

        command.show(player);

        assertEquals("owe 15000.", reply());
    }
}
