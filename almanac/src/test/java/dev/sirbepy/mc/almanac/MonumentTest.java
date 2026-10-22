package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.listener.MonumentListener;
import dev.sirbepy.mc.almanac.reward.RewardItems;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Breeding Monument: placed as a display plus a hitbox, removable only by its owner or an admin. */
class MonumentTest extends AlmanacTestBase {

    private Plugin plugin;

    @BeforeEach
    void register() {
        plugin = MockBukkit.createMockPlugin();
        // MockBukkit's BlockMock.isPassable is unimplemented; air above the grass is what passable means here.
        server.getPluginManager().registerEvents(new MonumentListener(announcer, block -> block.getType().isAir()), plugin);
    }

    private Block ground() {
        Block block = world.getBlockAt(10, 63, 10);
        block.setType(Material.GRASS_BLOCK);
        return block;
    }

    private void place(PlayerMock player, Block against, BlockFace face) {
        player.getInventory().setItemInMainHand(RewardItems.monument());
        server.getPluginManager().callEvent(new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK,
                player.getInventory().getItemInMainHand(), against, face, EquipmentSlot.HAND));
    }

    private Interaction hitbox() {
        return world.getEntitiesByClass(Interaction.class).stream().findFirst().orElse(null);
    }

    private void hit(Player player, Interaction hitbox) {
        server.getPluginManager().callEvent(new PrePlayerAttackEntityEvent(player, hitbox, false));
    }

    private int monuments(PlayerMock player) {
        int n = 0;
        for (ItemStack stack : player.getInventory().getContents()) {
            if (RewardItems.isMonumentItem(stack)) {
                n++;
            }
        }
        return n;
    }

    @Test
    void placingSpawnsADisplayAndAHitboxTaggedWithTheOwnerAndUsesTheItem() {
        place(alice, ground(), BlockFace.UP);
        Interaction hitbox = hitbox();
        assertEquals(alice.getUniqueId(), RewardItems.ownerOf(hitbox, RewardItems.MONUMENT));
        var displays = world.getEntitiesByClass(ItemDisplay.class);
        assertEquals(1, displays.size());
        assertEquals(alice.getUniqueId(), RewardItems.ownerOf(displays.iterator().next(), RewardItems.MONUMENT));
        assertEquals(0, monuments(alice), "the placed item is consumed");
    }

    @Test
    void theSideOfABlockIsNotAPlace() {
        place(alice, ground(), BlockFace.NORTH);
        assertEquals(null, hitbox());
    }

    @Test
    void noSpaceAboveMeansNoMonument() {
        Block ground = ground();
        world.getBlockAt(10, 65, 10).setType(Material.STONE);
        place(alice, ground, BlockFace.UP);
        assertEquals(null, hitbox());
        assertEquals(1, monuments(alice), "nothing was taken");
    }

    @Test
    void aProtectionPluginThatCancelsThePlaceStopsIt() {
        server.getPluginManager().registerEvents(new org.bukkit.event.Listener() {
            @org.bukkit.event.EventHandler
            public void deny(BlockPlaceEvent event) {
                event.setCancelled(true);
            }
        }, plugin);
        place(alice, ground(), BlockFace.UP);
        assertEquals(null, hitbox());
        assertEquals(1, monuments(alice));
    }

    @Test
    void theOwnerHittingItTakesItDownAndGetsTheItemBack() {
        place(alice, ground(), BlockFace.UP);
        hit(alice, hitbox());
        assertEquals(null, hitbox());
        assertTrue(world.getEntitiesByClass(ItemDisplay.class).isEmpty(), "the display goes with the hitbox");
        assertEquals(1, monuments(alice));
    }

    @Test
    void anotherPlayerCannotTakeItDown() {
        place(alice, ground(), BlockFace.UP);
        PlayerMock bob = server.addPlayer("Bob");
        hit(bob, hitbox());
        assertFalse(hitbox() == null);
        assertEquals(0, monuments(bob));
    }

    @Test
    void anAdminCanTakeAnyMonumentDown() {
        place(alice, ground(), BlockFace.UP);
        PlayerMock op = server.addPlayer("Op");
        op.addAttachment(plugin, "almanac.admin", true);
        hit(op, hitbox());
        assertEquals(null, hitbox());
        assertEquals(1, monuments(op));
    }

    @Test
    void thePlacedMonumentCannotBeDuplicatedByRepeatedHits() {
        place(alice, ground(), BlockFace.UP);
        Interaction box = hitbox();
        hit(alice, box);
        hit(alice, box);
        assertEquals(1, monuments(alice));
    }
}
