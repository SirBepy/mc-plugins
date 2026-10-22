package dev.sirbepy.mc.minibosses.kit;

import org.bukkit.Location;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScriptedTeleportTest {

    private PluginMock plugin;
    private Enderman boss;
    private Enderman other;

    @BeforeEach
    void setUp() {
        ServerMock server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        WorldMock world = server.addSimpleWorld("world");
        boss = (Enderman) world.spawnEntity(new Location(world, 0, 64, 0), EntityType.ENDERMAN);
        other = (Enderman) world.spawnEntity(new Location(world, 5, 64, 0), EntityType.ENDERMAN);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void onlyTheEntityBeingTeleportedIsMarkedAndOnlyWhileTheTeleportRuns() {
        assertFalse(ScriptedTeleport.is(plugin, boss));
        boolean[] seen = new boolean[3];

        ScriptedTeleport.run(plugin, boss, () -> {
            seen[0] = ScriptedTeleport.is(plugin, boss);
            seen[1] = ScriptedTeleport.is(plugin, other);
        });
        seen[2] = ScriptedTeleport.is(plugin, boss);

        assertTrue(seen[0], "marked during");
        assertFalse(seen[1], "another entity is not");
        assertFalse(seen[2], "cleared after");
    }

    @Test
    void theMarkIsClearedEvenWhenTheTeleportThrows() {
        assertThrows(IllegalStateException.class, () -> ScriptedTeleport.run(plugin, boss, () -> {
            throw new IllegalStateException("teleport refused");
        }));

        assertFalse(ScriptedTeleport.is(plugin, boss));
        assertEquals(0, boss.getPersistentDataContainer().getKeys().stream()
                .filter(key -> key.getKey().equals("scripted_teleport")).count(), "nothing is left in the saved data");
    }
}
