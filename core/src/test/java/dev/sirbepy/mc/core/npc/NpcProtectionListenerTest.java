package dev.sirbepy.mc.core.npc;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Villager;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Event;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.entity.VillagerAcquireTradeEvent;
import org.bukkit.event.entity.VillagerCareerChangeEvent;
import org.bukkit.event.entity.VillagerReplenishTradeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.Material;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NpcProtectionListenerTest {

    private ServerMock server;
    private PlayerMock alice;
    private Villager npc;
    private Villager bystander;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        PluginMock plugin = MockBukkit.createMockPlugin();
        World world = server.addSimpleWorld("world");
        alice = server.addPlayer("Alice");
        npc = world.spawn(new Location(world, 0, 64, 0), Villager.class);
        bystander = world.spawn(new Location(world, 4, 64, 0), Villager.class);
        server.getPluginManager().registerEvents(new NpcProtectionListener(entity -> entity.equals(npc)), plugin);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    /** Fires the event built for the NPC and for a bystander; only the NPC's may come back cancelled. */
    private void assertOnlyTheNpcIsProtected(Function<Entity, Event> build) {
        Event hitNpc = build.apply(npc);
        Event hitOther = build.apply(bystander);
        server.getPluginManager().callEvent(hitNpc);
        server.getPluginManager().callEvent(hitOther);
        assertTrue(((org.bukkit.event.Cancellable) hitNpc).isCancelled(), "the NPC is protected");
        assertFalse(((org.bukkit.event.Cancellable) hitOther).isCancelled(), "everyone else is untouched");
    }

    @Test
    void damageIsCancelled() {
        assertOnlyTheNpcIsProtected(e -> new EntityDamageEvent(e, EntityDamageEvent.DamageCause.FALL,
                DamageSource.builder(DamageType.FALL).build(), 3.0));
    }

    @Test
    void combustionIsCancelled() {
        assertOnlyTheNpcIsProtected(e -> new EntityCombustEvent(e, 5));
    }

    @Test
    void transformationIsCancelled() {
        assertOnlyTheNpcIsProtected(e -> new EntityTransformEvent(e, List.<Entity>of(e.getWorld().spawn(e.getLocation(), Zombie.class)),
                EntityTransformEvent.TransformReason.INFECTION));
    }

    @Test
    void leashingIsCancelled() {
        assertOnlyTheNpcIsProtected(e -> new PlayerLeashEntityEvent(e, alice, alice));
    }

    @Test
    void aCareerChangeIsCancelled() {
        assertOnlyTheNpcIsProtected(e -> new VillagerCareerChangeEvent((Villager) e, Villager.Profession.LIBRARIAN,
                VillagerCareerChangeEvent.ChangeReason.EMPLOYED));
    }

    @Test
    void acquiringATradeIsCancelled() {
        assertOnlyTheNpcIsProtected(e -> new VillagerAcquireTradeEvent((Villager) e, trade()));
    }

    @Test
    void replenishingATradeIsCancelled() {
        assertOnlyTheNpcIsProtected(e -> new VillagerReplenishTradeEvent((Villager) e, trade()));
    }

    private static MerchantRecipe trade() {
        return new MerchantRecipe(new ItemStack(Material.EMERALD), 4);
    }
}
