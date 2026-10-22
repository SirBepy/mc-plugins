package dev.sirbepy.mc.almanac.listener;

import dev.sirbepy.mc.almanac.Announcer;
import dev.sirbepy.mc.almanac.reward.RewardItems;
import dev.sirbepy.mc.core.Inventories;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * The Breeding Monument: an ItemDisplay for the look and an Interaction for the hitbox, both saved with
 * the chunk. Placing needs the build check a normal block would pass; hitting it takes it down, for its
 * owner or an admin only, and hands the item back.
 */
public final class MonumentListener implements Listener {

    /** The model is 24 pixels tall (1.5 blocks), so two clear blocks are needed. */
    private static final float HEIGHT = 1.5f;

    private final Announcer announcer;
    // The one world query behind the "room above" guard, injectable because MockBukkit's blocks cannot answer it.
    private final Predicate<Block> passable;

    public MonumentListener(Announcer announcer) {
        this(announcer, Block::isPassable);
    }

    public MonumentListener(Announcer announcer, Predicate<Block> passable) {
        this.announcer = announcer;
        this.passable = passable;
    }

    // Not ignoreCancelled: a right-click on a block can arrive pre-cancelled (see merfolk's KelpBedListener).
    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null || event.getHand() == null) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItem(event.getHand());
        if (!RewardItems.isMonumentItem(held)) {
            return;
        }
        event.setCancelled(true);
        Block against = event.getClickedBlock();
        Block target = against.getRelative(BlockFace.UP);
        if (event.getBlockFace() != BlockFace.UP || !against.getType().isSolid()
                || !passable.test(target) || !passable.test(target.getRelative(BlockFace.UP))) {
            announcer.send(player, "monument-no-room");
            return;
        }
        var check = new BlockPlaceEvent(target, target.getState(), against, held, player, true, event.getHand());
        if (!check.callEvent() || !check.canBuild()) {
            announcer.send(player, "monument-cannot-build");
            return;
        }
        spawn(target, player.getUniqueId());
        if (player.getGameMode() != GameMode.CREATIVE) {
            held.subtract();
        }
        target.getWorld().playSound(target.getLocation().add(0.5, 0.5, 0.5), Sound.BLOCK_WOOD_PLACE, 1f, 0.8f);
        announcer.send(player, "monument-placed");
    }

    private static void spawn(Block target, UUID owner) {
        var world = target.getWorld();
        // The model spans pixels 0..16 around the entity position, so its centre is half a block up.
        Location centre = target.getLocation().add(0.5, 0.5, 0.5);
        ItemDisplay display = world.spawn(centre, ItemDisplay.class, shown -> {
            shown.setItemStack(RewardItems.monument());
            shown.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            shown.getPersistentDataContainer().set(RewardItems.MONUMENT, PersistentDataType.STRING, owner.toString());
        });
        world.spawn(target.getLocation().add(0.5, 0, 0.5), Interaction.class, hitbox -> {
            hitbox.setInteractionWidth(1.0f);
            hitbox.setInteractionHeight(HEIGHT);
            hitbox.setResponsive(true);
            hitbox.getPersistentDataContainer().set(RewardItems.MONUMENT, PersistentDataType.STRING, owner.toString());
            hitbox.getPersistentDataContainer().set(RewardItems.MONUMENT_DISPLAY, PersistentDataType.STRING, display.getUniqueId().toString());
        });
    }

    // Not ignoreCancelled: Paper hands an attack on an Interaction over already cancelled.
    @EventHandler(priority = EventPriority.HIGH)
    public void onHit(PrePlayerAttackEntityEvent event) {
        Entity hit = event.getAttacked();
        UUID owner = RewardItems.ownerOf(hit, RewardItems.MONUMENT);
        if (owner == null) {
            return;
        }
        event.setCancelled(true);
        // A second hit that lands after the first already took it down must not hand the item out again.
        if (!hit.isValid()) {
            return;
        }
        Player player = event.getPlayer();
        if (!owner.equals(player.getUniqueId()) && !player.hasPermission("almanac.admin")) {
            announcer.send(player, "monument-denied");
            return;
        }
        String displayId = hit.getPersistentDataContainer().get(RewardItems.MONUMENT_DISPLAY, PersistentDataType.STRING);
        if (displayId != null) {
            Entity display = hit.getWorld().getEntity(UUID.fromString(displayId));
            if (display != null) {
                display.remove();
            }
        }
        hit.remove();
        Inventories.giveOrDrop(player, RewardItems.monument());
        hit.getWorld().playSound(hit.getLocation(), Sound.BLOCK_WOOD_BREAK, 1f, 0.8f);
        announcer.send(player, "monument-taken");
    }
}
