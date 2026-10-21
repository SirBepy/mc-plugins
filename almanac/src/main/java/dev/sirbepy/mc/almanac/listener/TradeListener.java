package dev.sirbepy.mc.almanac.listener;

import dev.sirbepy.mc.almanac.trade.TradeManager;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** A player who leaves or closes the trade window cancels the trade, so nothing is ever left half done. */
public final class TradeListener implements Listener {

    private final TradeManager trades;

    public TradeListener(TradeManager trades) {
        this.trades = trades;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        trades.onQuit(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) {
            trades.onClose(player.getUniqueId(), event.getInventory());
        }
    }
}
