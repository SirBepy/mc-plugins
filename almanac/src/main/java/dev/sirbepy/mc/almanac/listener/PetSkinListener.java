package dev.sirbepy.mc.almanac.listener;

import dev.sirbepy.mc.almanac.Announcer;
import dev.sirbepy.mc.almanac.pet.PetSkins;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Applies an armed pet skin to the pet the player right-clicks; the pick is forgotten on quit. */
public final class PetSkinListener implements Listener {

    private final PetSkins skins;
    private final Announcer announcer;

    public PetSkinListener(PetSkins skins, Announcer announcer) {
        this.skins = skins;
        this.announcer = announcer;
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        var skin = skins.armed(player.getUniqueId());
        // Only tameables are ours; clicking a villager or a chest minecart with a pick armed does what it always did.
        if (skin == null || event.getHand() != EquipmentSlot.HAND || !(event.getRightClicked() instanceof Tameable)) {
            return;
        }
        // The player meant this click for the pet, not to sit it down or feed it.
        event.setCancelled(true);
        switch (skins.apply(player, event.getRightClicked())) {
            case APPLIED -> announcer.send(player, "pet-skin-applied", Placeholder.unparsed("skin", skin.name()));
            case WRONG_KIND -> announcer.send(player, "pet-skin-wrong-kind", Placeholder.unparsed("skin", skin.name()));
            case NOT_YOURS -> announcer.send(player, "pet-skin-not-yours");
            case NOT_ARMED -> { }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        skins.disarm(event.getPlayer().getUniqueId());
    }
}
