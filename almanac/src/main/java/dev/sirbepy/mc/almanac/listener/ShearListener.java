package dev.sirbepy.mc.almanac.listener;

import dev.sirbepy.mc.almanac.AlmanacService;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.entity.Sheep;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeper of the Herd's wool bonus. PlayerShearEntityEvent is a player's own shears only; a dispenser
 * fires BlockShearEntityEvent, so a machine can't farm the bonus.
 */
public final class ShearListener implements Listener {

    private final AlmanacService service;

    public ShearListener(AlmanacService service) {
        this.service = service;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShear(PlayerShearEntityEvent event) {
        if (!(event.getEntity() instanceof Sheep)) {
            return;
        }
        List<ItemStack> drops = new ArrayList<>(event.getDrops());
        int wool = drops.stream().filter(drop -> Tag.WOOL.isTagged(drop.getType())).mapToInt(ItemStack::getAmount).sum();
        int extra = service.extraWool(event.getPlayer().getUniqueId(), wool);
        if (extra <= 0) {
            return;
        }
        Material type = drops.stream().map(ItemStack::getType).filter(Tag.WOOL::isTagged).findFirst().orElseThrow();
        drops.add(new ItemStack(type, extra));
        event.setDrops(drops);
    }
}
