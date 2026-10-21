package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.listener.PetSkinListener;
import dev.sirbepy.mc.almanac.pet.PetSkin;
import org.bukkit.Location;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Wolf;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** An armed pet-skin pick takes over only clicks on the animals a skin exists for. */
class PetSkinListenerTest extends AlmanacTestBase {

    private void breedingBlessing() {
        for (String id : new String[] {"gentle_hand", "master_breeder", "keeper_of_the_flock", "keeper_of_the_herd"}) {
            giveSet(alice, id);
        }
    }

    @Test
    void anArmedPickDoesNotStealAClickOnAHorse() {
        breedingBlessing();
        pets.arm(alice.getUniqueId(), PetSkin.byId("wolf_ashen").orElseThrow());
        Horse horse = world.spawn(new Location(world, 3, 64, 3), Horse.class);

        var event = new PlayerInteractEntityEvent(alice, horse, EquipmentSlot.HAND);
        new PetSkinListener(pets, announcer).onClick(event);

        assertFalse(event.isCancelled(), "mounting a horse still works while a pick is armed");
        assertTrue(pets.armed(alice.getUniqueId()) != null, "and the pick stays armed");
    }

    @Test
    void anArmedPickDoesTakeTheClickOnAWolf() {
        breedingBlessing();
        pets.arm(alice.getUniqueId(), PetSkin.byId("wolf_ashen").orElseThrow());
        Wolf wolf = world.spawn(new Location(world, 3, 64, 3), Wolf.class);

        var event = new PlayerInteractEntityEvent(alice, wolf, EquipmentSlot.HAND);
        new PetSkinListener(pets, announcer).onClick(event);

        assertTrue(event.isCancelled());
    }
}
