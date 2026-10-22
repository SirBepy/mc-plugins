package dev.sirbepy.mc.almanac.listener;

import dev.sirbepy.mc.almanac.reward.RewardItems;
import org.bukkit.block.Crafter;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockCookEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.inventory.ItemStack;

/**
 * A Golden Egg is a gold nugget underneath, so vanilla would happily craft nine of them into an ingot (or a
 * golden carrot) and the player would lose a sellable egg. Any recipe that takes an egg as an ingredient is
 * refused; the only use of an egg is {@code /almanac sell eggs}.
 */
public final class GoldenEggListener implements Listener {

    /** True when any slot holds a Golden Egg. */
    public static boolean holdsEgg(ItemStack[] contents) {
        if (contents == null) {
            return false;
        }
        for (ItemStack stack : contents) {
            if (RewardItems.isGoldenEgg(stack)) {
                return true;
            }
        }
        return false;
    }

    // Workbench and the 2x2 grid; clearing the result is what makes the output slot empty.
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepare(PrepareItemCraftEvent event) {
        if (holdsEgg(event.getInventory().getMatrix())) {
            event.getInventory().setResult(null);
        }
    }

    // A Crafter block fires its own event and takes its ingredients from the block's inventory.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent event) {
        if (event.getBlock().getState() instanceof Crafter crafter && holdsEgg(crafter.getInventory().getContents())) {
            event.setCancelled(true);
        }
    }

    // No vanilla recipe smelts a nugget today; this keeps a later datapack or plugin recipe from eating eggs.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCook(BlockCookEvent event) {
        if (RewardItems.isGoldenEgg(event.getSource())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSmithing(PrepareSmithingEvent event) {
        if (holdsEgg(event.getInventory().getContents())) {
            event.setResult(null);
        }
    }
}
