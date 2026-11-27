package dev.sirbepy.mc.dragonballs.command;

import dev.sirbepy.mc.dragonballs.config.DragonBallsConfig;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** What {@code /debt} tells a player at each point of the curse ladder. */
class DebtCommandTest {

    private static final String CONFIG = """
            debt-curse:
              tiers:
                - { debt: 30000, effects: { slowness: 1 } }
                - { debt: 60000, effects: { slowness: 1, mining_fatigue: 1 } }
            messages:
              debt-none: "none"
              debt-below-curse: "below <debt> next <next>"
              debt-no-curse: "nocurse <debt>"
              debt-curse-status: "tier <tier>/<tiers> <debt> <effects> next <next>"
              debt-curse-max: "max <tier>/<tiers> <debt> <effects>"
            """;

    private PlayerMock player;
    private DragonBallsConfig config;

    @BeforeEach
    void setUp() throws Exception {
        player = MockBukkit.mock().addPlayer();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(CONFIG);
        config = new DragonBallsConfig(yaml);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private String said(double owed) {
        DebtCommand.report(player, config, owed);
        var message = player.nextComponentMessage();
        return message == null ? null : PlainTextComponentSerializer.plainText().serialize(message);
    }

    @Test
    void noDebtSaysYouOweNothing() {
        assertEquals("none", said(0));
    }

    @Test
    void belowTheFirstTierNamesTheAmountAndWhereTheCurseStarts() {
        assertEquals("below 12500 next 30000", said(12500));
    }

    @Test
    void inATierShowsItsEffectsAndTheNextThreshold() {
        assertEquals("tier 1/2 45000 Slowness I next 60000", said(45000));
    }

    @Test
    void inTheTopTierThereIsNoNextThreshold() {
        assertEquals("max 2/2 96763.16 Slowness I, Mining Fatigue I", said(96763.16));
        assertNull(player.nextComponentMessage());
    }
}
