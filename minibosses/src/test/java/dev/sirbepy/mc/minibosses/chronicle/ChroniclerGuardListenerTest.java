package dev.sirbepy.mc.minibosses.chronicle;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Villager;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The NPC protections, with no story listener registered: the keyless-server case. */
class ChroniclerGuardListenerTest {

    private ServerMock server;
    private PluginMock plugin;
    private World world;
    private PlayerMock alice;
    private Villager body;
    private Villager bystander;

    @BeforeEach
    void setUp(@TempDir Path dir) {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        world = server.addSimpleWorld("world");
        alice = server.addPlayer("Alice");
        ChroniclerNpc npc = new ChroniclerNpc(plugin, dir.toFile(), Logger.getLogger("guard-test"), id -> false);
        server.getPluginManager().registerEvents(new dev.sirbepy.mc.core.npc.NpcProtectionListener(npc::isChronicler), plugin);
        server.getPluginManager().registerEvents(new ChroniclerGuardListener(npc), plugin);
        body = world.spawn(new Location(world, 0, 64, 0), Villager.class);
        body.getPersistentDataContainer().set(new NamespacedKey(plugin, "chronicler"), PersistentDataType.STRING, "body");
        bystander = world.spawn(new Location(world, 4, 64, 0), Villager.class);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void rightClickingHerBodyIsCancelledSoNoTradeScreenOpens() {
        PlayerInteractEntityEvent click = new PlayerInteractEntityEvent(alice, body, EquipmentSlot.HAND);
        server.getPluginManager().callEvent(click);
        assertTrue(click.isCancelled());

        PlayerInteractEntityEvent other = new PlayerInteractEntityEvent(alice, bystander, EquipmentSlot.HAND);
        server.getPluginManager().callEvent(other);
        assertFalse(other.isCancelled(), "other villagers still trade");
    }

    @Test
    void damageToHerBodyIsCancelled() {
        EntityDamageEvent hit = new EntityDamageEvent(body, EntityDamageEvent.DamageCause.FALL,
                DamageSource.builder(DamageType.FALL).build(), 3.0);
        server.getPluginManager().callEvent(hit);
        assertTrue(hit.isCancelled());
    }
}
