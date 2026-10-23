package dev.sirbepy.mc.haru.npc;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;

/**
 * Cleans up around Haru when his chunk loads. The cancels that keep the world from hurting, burning,
 * converting or leashing him are core's {@code NpcProtectionListener}; anything that slips past (a
 * /kill) is undone by {@link HaruNpc#ensure} re-creating him.
 */
public final class HaruProtectionListener implements Listener {

    private final HaruNpc npc;

    public HaruProtectionListener(HaruNpc npc) {
        this.npc = npc;
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        npc.removeStrayCopies(event.getEntities());
        if (event.getEntities().stream().anyMatch(npc::isHaru)) {
            npc.applyVisibilityToAll();
        }
    }
}
