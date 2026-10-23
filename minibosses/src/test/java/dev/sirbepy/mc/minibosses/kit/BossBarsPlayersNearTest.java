package dev.sirbepy.mc.minibosses.kit;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The one radius test every Guardian fight counts its fighters with. */
class BossBarsPlayersNearTest {

    private ServerMock server;
    private WorldMock world;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        world = server.addSimpleWorld("world");
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private PlayerMock playerAt(String name, WorldMock in, double x) {
        PlayerMock player = server.addPlayer(name);
        player.teleport(new Location(in, x, 64, 0));
        return player;
    }

    @Test
    void countsPlayersOnTheRadiusButNotPastItOrInAnotherWorld() {
        PlayerMock edge = playerAt("Edge", world, BossBars.VIEW_RADIUS);
        playerAt("Past", world, BossBars.VIEW_RADIUS + 1);
        playerAt("Elsewhere", server.addSimpleWorld("other"), 0);

        List<Player> near = BossBars.playersNear(new Location(world, 0, 64, 0));

        assertEquals(List.of(edge), near);
    }
}
