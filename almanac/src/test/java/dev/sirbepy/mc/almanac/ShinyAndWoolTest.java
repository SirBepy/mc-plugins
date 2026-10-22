package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.listener.BreedingListener;
import dev.sirbepy.mc.almanac.listener.ShearListener;
import dev.sirbepy.mc.almanac.listener.ShinyListener;
import dev.sirbepy.mc.almanac.reward.RewardItems;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Sheep;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Gentle Hand's shiny babies (2.8) and Keeper of the Herd's wool bonus (2.7). */
class ShinyAndWoolTest extends AlmanacTestBase {

    private ShinyListener shinies;

    @BeforeEach
    void register() {
        Plugin plugin = MockBukkit.createMockPlugin();
        shinies = new ShinyListener(service, dice);
        var pm = server.getPluginManager();
        // Breeding first, as in the plugin: it draws the collectible dice before the shiny roll does.
        pm.registerEvents(new BreedingListener(engine, announcer), plugin);
        pm.registerEvents(shinies, plugin);
        pm.registerEvents(new ShearListener(service), plugin);
    }

    private static void markShiny(org.bukkit.entity.Entity entity) {
        entity.getPersistentDataContainer().set(RewardItems.SHINY, PersistentDataType.BYTE, (byte) 1);
    }

    private Cow breed(boolean motherShiny, boolean fatherShiny, org.bukkit.entity.LivingEntity breeder) {
        Cow mother = world.spawn(new Location(world, 1, 64, 1), Cow.class);
        Cow father = world.spawn(new Location(world, 2, 64, 1), Cow.class);
        Cow baby = world.spawn(new Location(world, 1, 64, 2), Cow.class);
        if (motherShiny) {
            markShiny(mother);
        }
        if (fatherShiny) {
            markShiny(father);
        }
        server.getPluginManager().callEvent(new EntityBreedEvent(baby, mother, father, breeder, new ItemStack(Material.WHEAT), 1));
        return baby;
    }

    /**
     * The breeding listener rolls first, then the shiny roll gets {@code roll}. A cow calf at world time 0 (dawn)
     * has pieces only in the uncommon and common tiers, so a miss is two dice.
     */
    private void shinyRoll(double roll) {
        dice.queueDoubles(0.99, 0.99, roll);
    }

    // ---- chance ----

    @Test
    void theBaseChanceIsTwoPercent() {
        assertEquals(0.02, service.shinyChance(alice.getUniqueId(), false), 1e-9);
    }

    @Test
    void gentleHandAddsTenPoints() {
        giveSet(alice, "gentle_hand");
        assertEquals(0.12, service.shinyChance(alice.getUniqueId(), false), 1e-9);
    }

    @Test
    void aShinyParentMultipliesTheChanceOnceNoMatterHowManyParentsAreShiny() {
        giveSet(alice, "gentle_hand");
        assertEquals(0.12 * 1.10, service.shinyChance(alice.getUniqueId(), true), 1e-9);
    }

    @Test
    void theCapIsTheCeilingEvenWithTheInheritanceMultiplier() {
        giveSet(alice, "gentle_hand");
        var raised = new dev.sirbepy.mc.almanac.config.AlmanacConfig(withShiny(0.20));
        service.reload(catalog, raised);
        assertEquals(0.25, service.shinyChance(alice.getUniqueId(), true), 1e-9);
    }

    private org.bukkit.configuration.file.YamlConfiguration withShiny(double base) {
        var yaml = resource("config.yml");
        yaml.set("shiny.base", base);
        return yaml;
    }

    @Test
    void aBreederlessBirthGetsOnlyTheBaseChance() {
        assertEquals(0.02, service.shinyChance(null, false), 1e-9);
    }

    // ---- the listener ----

    @Test
    void aWinningRollMarksTheBabyShinyWithAPrefix() {
        shinyRoll(0.01);
        Cow baby = breed(false, false, alice);
        assertTrue(RewardItems.isShiny(baby));
        assertNotNull(baby.customName());
        assertEquals(1, shinies.tracked());
    }

    @Test
    void aLosingRollLeavesTheBabyPlain() {
        shinyRoll(0.5);
        Cow baby = breed(false, false, alice);
        assertFalse(RewardItems.isShiny(baby));
        assertNull(baby.customName());
    }

    @Test
    void aShinyParentLetsARollJustAboveTheBaseChanceWin() {
        shinyRoll(0.021);
        assertTrue(RewardItems.isShiny(breed(true, false, alice)), "0.02 * 1.10 = 0.022");
    }

    @Test
    void withoutAShinyParentTheSameRollLoses() {
        shinyRoll(0.021);
        assertFalse(RewardItems.isShiny(breed(false, false, alice)));
    }

    @Test
    void twoShinyParentsGetTheSameBoostAsOne() {
        shinyRoll(0.0225);
        assertFalse(RewardItems.isShiny(breed(true, true, alice)), "0.0225 is above 0.022, so no runaway");
    }

    @Test
    void aShinyBirthWithNoPlayerBreederStillRollsAtTheBaseChance() {
        dice.queueDoubles(0.01);
        assertTrue(RewardItems.isShiny(breed(false, false, null)));
    }

    @Test
    void shinyNeverGrantsACollectiblePiece() {
        // The breeding roll consumes the first doubles (uncommon, common); the shiny roll is its own.
        dice.queueDoubles(0.99, 0.99, 0.01);
        Cow baby = breed(false, false, alice);
        assertTrue(RewardItems.isShiny(baby));
        assertEquals(0, totalOwned(alice));
    }

    @Test
    void aCollectibleDropNeverMakesTheBabyShiny() {
        dice.queueDoubles(0.99, 0.01, 0.99);
        Cow baby = breed(false, false, alice);
        assertEquals(1, totalOwned(alice));
        assertFalse(RewardItems.isShiny(baby));
    }

    // ---- wool ----

    private Sheep sheep() {
        return world.spawn(new Location(world, 4, 64, 4), Sheep.class);
    }

    private List<ItemStack> shear(Sheep sheep, int wool) {
        List<ItemStack> drops = new ArrayList<>(List.of(new ItemStack(Material.WHITE_WOOL, wool)));
        var event = new PlayerShearEntityEvent(alice, sheep, new ItemStack(Material.SHEARS), EquipmentSlot.HAND, drops);
        server.getPluginManager().callEvent(event);
        return event.getDrops();
    }

    private static int woolIn(List<ItemStack> drops) {
        return drops.stream().mapToInt(ItemStack::getAmount).sum();
    }

    @Test
    void keeperOfTheHerdGetsHalfAgainRoundedAndMinZero() {
        giveSet(alice, "keeper_of_the_herd");
        assertEquals(2, woolIn(shear(sheep(), 1)), "1 + round(0.5)");
        assertEquals(3, woolIn(shear(sheep(), 2)), "2 + 1");
        assertEquals(5, woolIn(shear(sheep(), 3)), "3 + round(1.5)");
    }

    @Test
    void withoutTheSetShearingIsUntouched() {
        assertEquals(2, woolIn(shear(sheep(), 2)));
    }

    @Test
    void shearingAnythingButASheepIsUntouched() {
        giveSet(alice, "keeper_of_the_herd");
        List<ItemStack> drops = new ArrayList<>(List.of(new ItemStack(Material.WHITE_WOOL, 2)));
        var event = new PlayerShearEntityEvent(alice, world.spawn(new Location(world, 4, 64, 4), Cow.class),
                new ItemStack(Material.SHEARS), EquipmentSlot.HAND, drops);
        server.getPluginManager().callEvent(event);
        assertEquals(2, woolIn(event.getDrops()));
    }

    @Test
    void theExtraWoolKeepsTheSheepsColour() {
        giveSet(alice, "keeper_of_the_herd");
        Sheep red = sheep();
        red.setColor(DyeColor.RED);
        List<ItemStack> drops = new ArrayList<>(List.of(new ItemStack(Material.RED_WOOL, 2)));
        var event = new PlayerShearEntityEvent(alice, red, new ItemStack(Material.SHEARS), EquipmentSlot.HAND, drops);
        server.getPluginManager().callEvent(event);
        assertTrue(event.getDrops().stream().allMatch(drop -> drop.getType() == Material.RED_WOOL));
    }
}
