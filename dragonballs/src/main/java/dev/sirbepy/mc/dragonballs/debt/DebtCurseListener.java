package dev.sirbepy.mc.dragonballs.debt;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** Re-applies the curse right away on join and respawn instead of waiting for the next task run. */
public final class DebtCurseListener implements Listener {

    private final JavaPlugin plugin;
    private final DebtLedger ledger;
    private final DebtCurseTask task;

    public DebtCurseListener(JavaPlugin plugin, DebtLedger ledger, DebtCurseTask task) {
        this.plugin = plugin;
        this.ledger = ledger;
        this.task = task;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        schedule(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        schedule(event.getPlayer());
    }

    /** Next tick: a respawning player's old effects are cleared only after the event finishes. */
    private void schedule(Player player) {
        if (!ledger.isInDebt(player.getUniqueId())) {
            return;
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                task.check(player);
            }
        });
    }
}
