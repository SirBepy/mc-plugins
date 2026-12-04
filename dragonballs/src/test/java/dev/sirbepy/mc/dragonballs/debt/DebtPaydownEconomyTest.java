package dev.sirbepy.mc.dragonballs.debt;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 100%-to-debt redirect: every deposit pays the player's debt down first, in full,
 * and only the leftover (once debt is clear) ever reaches the real economy.
 */
class DebtPaydownEconomyTest {

    private static final Logger LOG = Logger.getLogger("debt-paydown-economy-test");

    private ServerMock server;
    private PlayerMock player;

    @TempDir
    File dir;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        player = server.addPlayer();
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private DebtLedger ledger() {
        return new DebtLedger(new File(dir, "debt.yml"), LOG);
    }

    @Test
    void aDepositWhileInDebtPaysDownDebtInsteadOfCreditingBalance() {
        FakeEconomy real = new FakeEconomy(0);
        DebtLedger debt = ledger();
        debt.charge(player.getUniqueId(), 25000);
        DebtPaydownEconomy economy = new DebtPaydownEconomy(real, debt);

        economy.depositPlayer(player, 10000);

        assertEquals(15000, debt.debtOf(player.getUniqueId()));
        assertEquals(0, real.getBalance(player), "the real balance never moved - it all went to debt");
    }

    @Test
    void overflowOnceDebtClearsStillCreditsTheRealBalance() {
        FakeEconomy real = new FakeEconomy(0);
        DebtLedger debt = ledger();
        debt.charge(player.getUniqueId(), 25000);
        DebtPaydownEconomy economy = new DebtPaydownEconomy(real, debt);

        economy.depositPlayer(player, 30000);

        assertEquals(0, debt.debtOf(player.getUniqueId()));
        assertEquals(5000, real.getBalance(player), "only the leftover past the debt reaches the real balance");
    }

    @Test
    void aDepositWithNoDebtCreditsTheRealBalanceInFull() {
        FakeEconomy real = new FakeEconomy(0);
        DebtLedger debt = ledger();
        DebtPaydownEconomy economy = new DebtPaydownEconomy(real, debt);

        economy.depositPlayer(player, 500);

        assertEquals(500, real.getBalance(player));
    }

    @Test
    void withdrawalsAlwaysDelegateStraightToTheRealEconomyRegardlessOfDebt() {
        FakeEconomy real = new FakeEconomy(1000);
        DebtLedger debt = ledger();
        debt.charge(player.getUniqueId(), 25000);
        DebtPaydownEconomy economy = new DebtPaydownEconomy(real, debt);

        EconomyResponse response = economy.withdrawPlayer(player, 400);

        assertTrue(response.transactionSuccess());
        assertEquals(600, real.getBalance(player));
        assertEquals(25000, debt.debtOf(player.getUniqueId()), "a withdrawal never touches debt");
    }
}
