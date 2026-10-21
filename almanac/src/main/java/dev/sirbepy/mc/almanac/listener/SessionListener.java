package dev.sirbepy.mc.almanac.listener;

import dev.sirbepy.mc.almanac.data.AlmanacStore;
import dev.sirbepy.mc.almanac.drop.DropEngine;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/** Frees a player's cached collection and breeding cooldown when they leave. */
public final class SessionListener implements Listener {

    private final AlmanacStore store;
    private final DropEngine engine;

    public SessionListener(AlmanacStore store, DropEngine engine) {
        this.store = store;
        this.engine = engine;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        store.unload(event.getPlayer().getUniqueId());
        engine.forget(event.getPlayer().getUniqueId());
    }
}
