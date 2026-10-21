package dev.sirbepy.mc.almanac.listener;

import dev.sirbepy.mc.almanac.data.AlmanacStore;
import dev.sirbepy.mc.almanac.drop.DropEngine;
import dev.sirbepy.mc.almanac.reward.AuraService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/** Frees a player's cached collection, breeding cooldown and aura when they leave. */
public final class SessionListener implements Listener {

    private final AlmanacStore store;
    private final DropEngine engine;
    private final AuraService auras;

    public SessionListener(AlmanacStore store, DropEngine engine, AuraService auras) {
        this.store = store;
        this.engine = engine;
        this.auras = auras;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        store.unload(event.getPlayer().getUniqueId());
        engine.forget(event.getPlayer().getUniqueId());
        auras.forget(event.getPlayer().getUniqueId());
    }
}
