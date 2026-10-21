package dev.sirbepy.mc.almanac.listener;

import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.almanac.reward.RewardItems;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Particle;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.Collection;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/**
 * Shiny babies. A shiny is a name prefix and a sparkle and nothing else; the roll has its own dice and
 * never touches the collectible drop engine, so neither can cause the other.
 */
public final class ShinyListener implements Listener {

    private final AlmanacService service;
    private final Random random;
    private final Set<LivingEntity> shinies = new HashSet<>();

    public ShinyListener(AlmanacService service, Random random) {
        this.service = service;
        this.random = random;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreed(EntityBreedEvent event) {
        Entity baby = event.getEntity();
        var breeder = event.getBreeder() instanceof Player player ? player.getUniqueId() : null;
        boolean parentShiny = RewardItems.isShiny(event.getMother()) || RewardItems.isShiny(event.getFather());
        if (random.nextDouble() >= service.shinyChance(breeder, parentShiny)) {
            return;
        }
        baby.getPersistentDataContainer().set(RewardItems.SHINY, PersistentDataType.BYTE, (byte) 1);
        baby.customName(Component.text("Shiny ", NamedTextColor.GOLD)
                .append(Component.translatable(baby.getType().translationKey()))
                .decoration(TextDecoration.ITALIC, false));
        if (baby instanceof LivingEntity living) {
            shinies.add(living);
        }
    }

    /** Chunk loads: shinies already in the world start sparkling again after a restart. */
    public void onLoad(Collection<? extends Entity> entities) {
        for (Entity entity : entities) {
            if (entity instanceof LivingEntity living && RewardItems.isShiny(living)) {
                shinies.add(living);
            }
        }
    }

    public void onUnload(Collection<? extends Entity> entities) {
        shinies.removeIf(entities::contains);
    }

    public void tick() {
        shinies.removeIf(shiny -> !shiny.isValid());
        for (LivingEntity shiny : shinies) {
            shiny.getWorld().spawnParticle(Particle.END_ROD, shiny.getLocation().add(0, shiny.getHeight() * 0.8, 0),
                    2, shiny.getWidth() * 0.4, shiny.getHeight() * 0.3, shiny.getWidth() * 0.4, 0.01);
        }
    }

    public int tracked() {
        return shinies.size();
    }
}
