package dev.sirbepy.mc.minibosses.relic;

import io.papermc.paper.event.player.CartographyItemEvent;
import io.papermc.paper.event.player.PlayerPurchaseEvent;
import org.bukkit.block.Crafter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantInventory;

import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Keeps protected paper (sigils and Chronicle fragments: plain {@code PAPER} with a marker) out of
 * every recipe except the relic upgrade. Without this they would craft books and maps, rename in an
 * anvil, extend a map in a cartography table, feed a Crafter, or be sold to a villager as paper.
 * The smithing table is {@link RelicUpgradeListener}'s job. What counts as protected is the caller's
 * predicate, so the guard stays on whether or not the Chronicles run.
 */
public final class SigilGuardListener implements Listener {

    private final Predicate<ItemStack> isProtected;
    private final Function<Player, Inventory> openTop;

    public SigilGuardListener(Predicate<ItemStack> isProtected) {
        this(isProtected,player -> player.getOpenInventory().getTopInventory());
    }

    // MockBukkit cannot open a merchant view, so tests hand in the merchant inventory directly.
    SigilGuardListener(Predicate<ItemStack> isProtected, Function<Player, Inventory> openTop) {
        this.isProtected = isProtected;
        this.openTop = openTop;
    }

    @EventHandler
    public void onCraft(PrepareItemCraftEvent event) {
        for (ItemStack ingredient : event.getInventory().getMatrix()) {
            if (isProtected.test(ingredient)) {
                event.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler
    public void onAnvil(PrepareAnvilEvent event) {
        if (isProtected.test(event.getInventory().getFirstItem()) || isProtected.test(event.getInventory().getSecondItem())) {
            event.setResult(null);
        }
    }

    // The cartography table has no prepare event, so the take is what gets refused.
    @EventHandler(ignoreCancelled = true)
    public void onCartography(CartographyItemEvent event) {
        for (ItemStack input : event.getInventory().getContents()) {
            if (isProtected.test(input)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // A Crafter fires no prepare event and has no player to refuse, so the craft itself is cancelled.
    @EventHandler(ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent event) {
        if (event.getBlock().getState() instanceof Crafter crafter && holdsProtected(crafter.getInventory().getContents())) {
            event.setCancelled(true);
        }
    }

    // A trade that asks for paper accepts a sigil, so the purchase is refused while one is in the input slots.
    @EventHandler(ignoreCancelled = true)
    public void onPurchase(PlayerPurchaseEvent event) {
        if (openTop.apply(event.getPlayer()) instanceof MerchantInventory merchant
                && (isProtected.test(merchant.getItem(0)) || isProtected.test(merchant.getItem(1)))) {
            event.setCancelled(true);
        }
    }

    private boolean holdsProtected(ItemStack[] contents) {
        for (ItemStack item : contents) {
            if (isProtected.test(item)) {
                return true;
            }
        }
        return false;
    }
}
