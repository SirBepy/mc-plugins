package dev.sirbepy.mc.almanac.listener;

import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.almanac.Announcer;
import dev.sirbepy.mc.almanac.drop.DropContext;
import dev.sirbepy.mc.almanac.drop.DropEngine;
import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.almanac.model.SetIds;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;

import java.util.Set;

/** Fishing: a catch rolls a piece, and Angler's Instinct shortens the bite timer at the cast. */
public final class FishingListener implements Listener {

    /** The fishing source keys sets.yml may name: what {@link #catchKey} returns, lowercased. */
    public static final Set<String> CATCH_KEYS = Set.of("cod", "salmon", "tropical_fish", "pufferfish", "junk");

    private final AlmanacService service;
    private final DropEngine engine;
    private final Announcer announcer;

    public FishingListener(AlmanacService service, DropEngine engine, Announcer announcer) {
        this.service = service;
        this.engine = engine;
        this.announcer = announcer;
    }

    // HIGHEST so a plugin that sets the hook's wait to an absolute value at NORMAL has already done so: scaling
    // runs last and shortens whatever the final value is, instead of being overwritten.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCast(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.FISHING
                || !service.hasSet(event.getPlayer().getUniqueId(), SetIds.ANGLERS_INSTINCT)) {
            return;
        }
        FishHook hook = event.getHook();
        double factor = service.config().anglerWaitMultiplier();
        // The hook's own timer is what bites, so scaling its bounds is a real shorter wait (not a faster
        // reel-in); Lure and the weather apply on top of these in vanilla.
        hook.setMinWaitTime((int) Math.max(1, Math.round(hook.getMinWaitTime() * factor)));
        hook.setMaxWaitTime((int) Math.max(1, Math.round(hook.getMaxWaitTime() * factor)));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCatch(PlayerFishEvent event) {
        boolean caught = event.getState() == PlayerFishEvent.State.CAUGHT_FISH
                || event.getState() == PlayerFishEvent.State.CAUGHT_ENTITY && event.getCaught() instanceof Item;
        if (!caught) {
            return;
        }
        var player = event.getPlayer();
        DropContext context = DropContext.of(player.getLocation(), catchKey(event.getCaught()));
        engine.roll(player.getUniqueId(), Category.FISHING, context).ifPresent(grant -> announcer.announce(player, grant));
    }

    /** The four fish name themselves; anything else pulled out of the water (treasure, junk) is "junk". */
    private static String catchKey(Entity caught) {
        if (caught instanceof Item item) {
            Material type = item.getItemStack().getType();
            if (type == Material.COD || type == Material.SALMON || type == Material.TROPICAL_FISH || type == Material.PUFFERFISH) {
                return type.name();
            }
        }
        return "junk";
    }
}
