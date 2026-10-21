package dev.sirbepy.mc.almanac.listener;

import dev.sirbepy.mc.almanac.reward.GooseKeeper;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;

/** Feeds chunk load and unload to whatever tracks shinies and Golden Geese. */
public final class AnimalListener implements Listener {

    private final GooseKeeper geese;
    private final ShinyListener shinies;

    public AnimalListener(GooseKeeper geese, ShinyListener shinies) {
        this.geese = geese;
        this.shinies = shinies;
    }

    @EventHandler
    public void onLoad(EntitiesLoadEvent event) {
        geese.onLoad(event.getEntities());
        shinies.onLoad(event.getEntities());
    }

    @EventHandler
    public void onUnload(EntitiesUnloadEvent event) {
        geese.onUnload(event.getEntities());
        shinies.onUnload(event.getEntities());
    }
}
