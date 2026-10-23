package dev.sirbepy.mc.core.npc;

import org.bukkit.entity.Entity;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.entity.VillagerAcquireTradeEvent;
import org.bukkit.event.entity.VillagerCareerChangeEvent;
import org.bukkit.event.entity.VillagerReplenishTradeEvent;

import java.util.function.Predicate;

/**
 * Nothing hurts, burns, converts (lightning witch, zombie villager), leashes or re-skills an NPC
 * body, and its trade list never changes. The villager-bodied NPCs share this one rule set; each
 * plugin registers an instance with its own "is this one of mine" test and keeps its click handling
 * (talking, opening menus) separately. LOWEST so a later plugin sees the event already cancelled.
 */
public final class NpcProtectionListener implements Listener {

    private final Predicate<Entity> isNpc;

    public NpcProtectionListener(Predicate<Entity> isNpc) {
        this.isNpc = isNpc;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        cancelIfNpc(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCombust(EntityCombustEvent event) {
        cancelIfNpc(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onTransform(EntityTransformEvent event) {
        cancelIfNpc(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onLeash(PlayerLeashEntityEvent event) {
        cancelIfNpc(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCareerChange(VillagerCareerChangeEvent event) {
        cancelIfNpc(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAcquireTrade(VillagerAcquireTradeEvent event) {
        cancelIfNpc(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onReplenish(VillagerReplenishTradeEvent event) {
        cancelIfNpc(event.getEntity(), event);
    }

    private void cancelIfNpc(Entity entity, Cancellable event) {
        if (isNpc.test(entity)) {
            event.setCancelled(true);
        }
    }
}
