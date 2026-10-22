package dev.sirbepy.mc.almanac.listener;

import dev.sirbepy.mc.almanac.Announcer;
import dev.sirbepy.mc.almanac.drop.DropContext;
import dev.sirbepy.mc.almanac.drop.DropEngine;
import dev.sirbepy.mc.almanac.model.Category;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityBreedEvent;

/** Breeding: a baby born from a player's breeding rolls a piece, at most once per cooldown. */
public final class BreedingListener implements Listener {

    private final DropEngine engine;
    private final Announcer announcer;

    public BreedingListener(DropEngine engine, Announcer announcer) {
        this.engine = engine;
        this.announcer = announcer;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreed(EntityBreedEvent event) {
        if (event.getBreeder() instanceof Player player) {
            DropContext context = DropContext.of(event.getEntity().getLocation(), event.getEntityType().name());
            engine.roll(player.getUniqueId(), Category.BREEDING, context).ifPresent(grant -> announcer.announce(player, grant));
        }
    }
}
