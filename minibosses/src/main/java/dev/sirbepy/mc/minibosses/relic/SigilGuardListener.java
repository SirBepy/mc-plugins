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

/**
 * Keeps sigils out of every recipe except the relic upgrade. They are plain {@code PAPER}, so
 * without this they would craft books and maps, rename in an anvil, or extend a map in a
 * cartography table, feed a Crafter, or be sold to a villager as paper. The smithing table is
 * {@link RelicUpgradeListener}'s job.
 */
public final class SigilGuardListener implements Listener {

    private final Sigils sigils;
    private final Function<Player, Inventory> openTop;

    public SigilGuardListener(Sigils sigils) {
        this(sigils, player -> player.getOpenInventory().getTopInventory());
    }

    // MockBukkit cannot open a merchant view, so tests hand in the merchant inventory directly.
    SigilGuardListener(Sigils sigils, Function<Player, Inventory> openTop) {
        this.sigils = sigils;
        this.openTop = openTop;
    }

    @EventHandler
    public void onCraft(PrepareItemCraftEvent event) {
        for (ItemStack ingredient : event.getInventory().getMatrix()) {
            if (sigils.isSigil(ingredient)) {
                event.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler
    public void onAnvil(PrepareAnvilEvent event) {
        if (sigils.isSigil(event.getInventory().getFirstItem()) || sigils.isSigil(event.getInventory().getSecondItem())) {
            event.setResult(null);
        }
    }

    // The cartography table has no prepare event, so the take is what gets refused.
    @EventHandler(ignoreCancelled = true)
    public void onCartography(CartographyItemEvent event) {
        for (ItemStack input : event.getInventory().getContents()) {
            if (sigils.isSigil(input)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // A Crafter fires no prepare event and has no player to refuse, so the craft itself is cancelled.
    @EventHandler(ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent event) {
        if (event.getBlock().getState() instanceof Crafter crafter && holdsSigil(crafter.getInventory().getContents())) {
            event.setCancelled(true);
        }
    }

    // A trade that asks for paper accepts a sigil, so the purchase is refused while one is in the input slots.
    @EventHandler(ignoreCancelled = true)
    public void onPurchase(PlayerPurchaseEvent event) {
        if (openTop.apply(event.getPlayer()) instanceof MerchantInventory merchant
                && (sigils.isSigil(merchant.getItem(0)) || sigils.isSigil(merchant.getItem(1)))) {
            event.setCancelled(true);
        }
    }

    private boolean holdsSigil(ItemStack[] contents) {
        for (ItemStack item : contents) {
            if (sigils.isSigil(item)) {
                return true;
            }
        }
        return false;
    }
}
