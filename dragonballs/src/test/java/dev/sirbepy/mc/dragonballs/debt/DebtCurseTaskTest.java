package dev.sirbepy.mc.dragonballs.debt;

import dev.sirbepy.mc.dragonballs.config.DragonBallsConfig;
import org.bukkit.GameMode;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The tiered debt curse: which tier a debt lands in, what the task applies, and who it visits. */
class DebtCurseTaskTest {

    private static final String TIERS = """
            debt-curse:
              refresh-seconds: 10
              duration-seconds: 20
              tiers:
                - { debt: 30000, effects: { slowness: 1 } }
                - { debt: 60000, effects: { slowness: 1, mining_fatigue: 1 } }
                - { debt: 90000, effects: { slowness: 2, mining_fatigue: 1, weakness: 1 } }
                - { debt: 120000, effects: { slowness: 2, mining_fatigue: 2, weakness: 1, hunger: 1 } }
            messages:
              debt-curse-up: "up <tier> <debt>"
              debt-curse-down: "down <tier> <debt>"
              debt-curse-lifted: "lifted"
            """;

    private ServerMock server;
    private File debtFile;
    private DebtLedger ledger;
    private DebtCurseTask task;
    private PlayerMock player;
    private DragonBallsConfig config;

    @BeforeEach
    void setUp(@TempDir Path dir) throws Exception {
        server = MockBukkit.mock();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(TIERS);
        config = new DragonBallsConfig(yaml);
        debtFile = new File(dir.toFile(), "debt.yml");
        ledger = new DebtLedger(debtFile, Logger.getLogger("curse-test"));
        task = new DebtCurseTask(ledger, () -> config);
        player = server.addPlayer();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private PotionEffect effect(PotionEffectType type) {
        return player.getPotionEffect(type);
    }

    @Test
    void tierBoundariesAreInclusiveAndTheHighestOneWins() {
        var curse = config.debtCurse();
        assertEquals(0, curse.tierFor(0));
        assertEquals(0, curse.tierFor(29999));
        assertEquals(1, curse.tierFor(30000));
        assertEquals(1, curse.tierFor(59999));
        assertEquals(2, curse.tierFor(60000));
        assertEquals(3, curse.tierFor(90000));
        assertEquals(3, curse.tierFor(119999));
        assertEquals(4, curse.tierFor(120000));
        assertEquals(4, curse.tierFor(500000));
    }

    @Test
    void belowTheFirstThresholdNothingIsApplied() {
        ledger.charge(player.getUniqueId(), 29999);
        task.run();
        assertTrue(player.getActivePotionEffects().isEmpty());
    }

    @Test
    void tierOneIsSlownessOnly() {
        ledger.charge(player.getUniqueId(), 30000);
        task.run();
        assertEquals(0, effect(PotionEffectType.SLOWNESS).getAmplifier());
        assertNull(effect(PotionEffectType.MINING_FATIGUE));
    }

    @Test
    void tierFourAppliesAllFourWithItsOwnLevels() {
        ledger.charge(player.getUniqueId(), 120000);
        task.run();
        assertEquals(1, effect(PotionEffectType.SLOWNESS).getAmplifier());
        assertEquals(1, effect(PotionEffectType.MINING_FATIGUE).getAmplifier());
        assertEquals(0, effect(PotionEffectType.WEAKNESS).getAmplifier());
        assertEquals(0, effect(PotionEffectType.HUNGER).getAmplifier());
    }

    @Test
    void tierThreeDoesNotCarryHunger() {
        ledger.charge(player.getUniqueId(), 95000);
        task.run();
        assertEquals(1, effect(PotionEffectType.SLOWNESS).getAmplifier());
        assertNotNull(effect(PotionEffectType.WEAKNESS));
        assertNull(effect(PotionEffectType.HUNGER));
    }

    @Test
    void effectsAreShortSoTheyOutlastARefreshButNotByMuch() {
        ledger.charge(player.getUniqueId(), 30000);
        task.run();
        assertEquals(400, effect(PotionEffectType.SLOWNESS).getDuration());
        assertEquals(200, config.debtCurse().refreshTicks());
    }

    @Test
    void payingDownBelowTheThresholdStopsRenewingSoTheEffectCanLapse() {
        ledger.charge(player.getUniqueId(), 60000);
        task.run();
        ledger.payDown(player.getUniqueId(), 40000);
        player.removePotionEffect(PotionEffectType.SLOWNESS);
        player.removePotionEffect(PotionEffectType.MINING_FATIGUE);
        task.run();
        assertTrue(player.getActivePotionEffects().isEmpty());
    }

    @Test
    void droppingATierRenewsOnlyTheLowerTiersEffects() {
        ledger.charge(player.getUniqueId(), 60000);
        task.run();
        ledger.payDown(player.getUniqueId(), 20000);
        player.removePotionEffect(PotionEffectType.SLOWNESS);
        player.removePotionEffect(PotionEffectType.MINING_FATIGUE);
        task.run();
        assertNotNull(effect(PotionEffectType.SLOWNESS));
        assertNull(effect(PotionEffectType.MINING_FATIGUE));
    }

    @Test
    void creativeAndSpectatorAreNeverCursed() {
        ledger.charge(player.getUniqueId(), 120000);
        player.setGameMode(GameMode.CREATIVE);
        task.run();
        assertTrue(player.getActivePotionEffects().isEmpty());
        player.setGameMode(GameMode.SPECTATOR);
        task.run();
        assertTrue(player.getActivePotionEffects().isEmpty());
        player.setGameMode(GameMode.SURVIVAL);
        task.run();
        assertFalse(player.getActivePotionEffects().isEmpty());
    }

    @Test
    void onlyOnlineDebtorsAreVisited() {
        PlayerMock bystander = server.addPlayer();
        ledger.charge(player.getUniqueId(), 30000);
        ledger.charge(UUID.randomUUID(), 200000);
        task.run();
        assertEquals(1, task.lastVisitCount());
        assertTrue(bystander.getActivePotionEffects().isEmpty());
    }

    @Test
    void theCurseSurvivesARelogBecauseItComesFromTheLedger() {
        UUID id = player.getUniqueId();
        ledger.charge(id, 90000);
        task.run();
        player.disconnect();
        player.clearActivePotionEffects();
        DebtLedger reloaded = new DebtLedger(debtFile, Logger.getLogger("curse-test"));
        DebtCurseTask freshTask = new DebtCurseTask(reloaded, () -> config);
        player.reconnect();
        freshTask.run();
        assertEquals(1, player.getPotionEffect(PotionEffectType.SLOWNESS).getAmplifier());
        assertEquals(90000, reloaded.debtOf(id));
    }

    @Test
    void crossingTiersSendsOneNoticePerChange() {
        UUID id = player.getUniqueId();
        ledger.charge(id, 30000);
        task.run();
        task.run();
        player.nextMessage();
        assertNull(player.nextMessage());

        ledger.charge(id, 30000);
        task.run();
        assertTrue(player.nextMessage().startsWith("up 2"));

        ledger.payDown(id, 30000);
        task.run();
        assertTrue(player.nextMessage().startsWith("down 1"));

        ledger.payDown(id, 30000);
        task.run();
        assertEquals("lifted", player.nextMessage());
        task.run();
        assertNull(player.nextMessage());
    }

    @Test
    void describeNamesTheTierAndItsEffects() {
        assertEquals("no curse", config.debtCurse().describe(10));
        assertEquals("curse tier 2 of 4: Slowness I, Mining Fatigue I", config.debtCurse().describe(60000));
    }

    @Test
    void anUnknownEffectNameIsSkippedNotFatal() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("debt-curse:\n  tiers:\n    - { debt: 1000, effects: { slowness: 1, bogus: 1 } }\n");
        var curse = new DragonBallsConfig(yaml).debtCurse();
        assertEquals(1, curse.tierCount());
        assertEquals("curse tier 1 of 1: Slowness I", curse.describe(1000));
    }
}
