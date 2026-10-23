package dev.sirbepy.mc.minibosses.chronicle;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;

/**
 * Clicking the Chronicler never opens the librarian's trade screen. Registered, together with core's
 * {@code NpcProtectionListener} (damage, fire, conversion, leash, trades), whether or not the story
 * could be unlocked: {@code /chronicle admin place} spawns her bodies on a keyless server too.
 */
public final class ChroniclerGuardListener implements Listener {

    private final ChroniclerNpc npc;

    public ChroniclerGuardListener(ChroniclerNpc npc) {
        this.npc = npc;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEntityEvent event) {
        if (npc.isChronicler(event.getRightClicked())) {
            event.setCancelled(true);
        }
    }

    /** Armor-stand style clicks arrive as this subclass first. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractAt(PlayerInteractAtEntityEvent event) {
        if (npc.isChronicler(event.getRightClicked())) {
            event.setCancelled(true);
        }
    }
}
