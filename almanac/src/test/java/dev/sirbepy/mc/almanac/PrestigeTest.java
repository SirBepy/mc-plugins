package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.data.AlmanacStore;
import dev.sirbepy.mc.almanac.data.RewardState;
import dev.sirbepy.mc.almanac.gui.AlmanacMenus;
import dev.sirbepy.mc.almanac.gui.PrestigeMenus;
import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.almanac.pet.PetSkin;
import dev.sirbepy.mc.almanac.pet.PetSkins;
import dev.sirbepy.mc.almanac.reward.Aura;
import dev.sirbepy.mc.almanac.reward.Blessing;
import dev.sirbepy.mc.almanac.reward.Reward;
import dev.sirbepy.mc.almanac.reward.RewardItems;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Cat;
import org.bukkit.entity.Parrot;
import org.bukkit.entity.Wolf;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Archivist's Blessing: titles, auras, the cosmetic headpieces and the one-time pet-skin pick. */
class PrestigeTest extends AlmanacTestBase {

    private static final List<String> FARMING_SETS = List.of("green_thumb", "master_botanist", "harvesting_arts", "bountiful_harvest");
    private static final List<String> FISHING_SETS = List.of("anglers_instinct", "merchants_eye", "tidecallers_hoard", "hearthwater_angler");
    private static final List<String> BREEDING_SETS = List.of("gentle_hand", "master_breeder", "keeper_of_the_flock", "keeper_of_the_herd");

    private final List<Blessing> blessed = new ArrayList<>();

    private void giveSets(PlayerMock player, List<String> sets) {
        sets.forEach(id -> giveSet(player, id));
    }

    private RewardState state(PlayerMock player) {
        return service.collection(player.getUniqueId()).rewards();
    }

    private static String plain(ItemStack item) {
        return PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());
    }

    private static long hats(PlayerMock player) {
        return java.util.Arrays.stream(player.getInventory().getContents()).filter(i -> RewardItems.isCosmetic(i, Reward.MARITIME_HAT)).count();
    }

    private Wolf wolfOwnedBy(PlayerMock owner) {
        Wolf wolf = world.spawn(new Location(world, 2, 64, 2), Wolf.class);
        wolf.setTamed(true);
        wolf.setOwner(owner);
        return wolf;
    }

    // ---- the blessing itself ----

    @Test
    void finishingEveryFarmingSetGrantsTheFarmingBlessingOnce() {
        service.onBlessing((id, blessing) -> blessed.add(blessing));
        giveSets(alice, FARMING_SETS.subList(0, 3));
        assertFalse(state(alice).hasBlessing("farming"), "three of four sets is not the whole activity");

        giveSet(alice, "bountiful_harvest");
        assertTrue(state(alice).hasBlessing("farming"));
        assertEquals(List.of(Blessing.FARMING), blessed);

        service.syncRewards(alice.getUniqueId());
        service.grant(alice.getUniqueId(), set("bountiful_harvest").pieces().get(0));
        assertEquals(List.of(Blessing.FARMING), blessed, "re-syncing or finding a duplicate never grants it again");
    }

    @Test
    void fishingIsDoneOnlyWithAllFourSets() {
        giveSets(alice, FISHING_SETS.subList(0, 2));
        assertFalse(state(alice).hasBlessing("fishing"), "the two original sets are no longer enough");
        giveSets(alice, FISHING_SETS);
        assertTrue(state(alice).hasBlessing("fishing"));
        assertFalse(state(alice).hasBlessing("farming"));
        assertFalse(state(alice).hasBlessing("breeding"));
    }

    @Test
    void theBlessingAndItsChoicesSurviveAnAdminResetAndARestart() {
        giveSets(alice, FISHING_SETS);
        titles.equip(alice.getUniqueId(), "master_of_the_deep");
        service.reset(alice.getUniqueId());
        assertTrue(state(alice).hasBlessing("fishing"), "a reset must not take the title back");

        store.unload(alice.getUniqueId());
        AlmanacStore reopened = new AlmanacStore(new File(dataDir.toFile(), "players"), Logger.getLogger("almanac-test"));
        RewardState again = reopened.get(alice.getUniqueId()).rewards();
        assertTrue(again.hasBlessing("fishing"));
        assertEquals("master_of_the_deep", again.equippedTitle());
        assertEquals("deep", again.equippedAura());
    }

    @Test
    void theFirstBlessingEquipsItsTitleAndAuraButALaterOneDoesNot() {
        giveSets(alice, FISHING_SETS);
        assertEquals("master_of_the_deep", state(alice).equippedTitle());
        assertEquals("deep", state(alice).equippedAura());

        giveSets(alice, FARMING_SETS);
        assertEquals("master_of_the_deep", state(alice).equippedTitle(), "a new blessing never overrides a chosen look");
        assertEquals("deep", state(alice).equippedAura());
    }

    // ---- cosmetics through /almanac claim ----

    @Test
    void theHeadpieceIsQueuedAndClaimedOnce() {
        // Fishing, not breeding: claiming the breeding set's Golden Goose spawns an entity MockBukkit can't.
        giveSets(alice, FISHING_SETS);
        assertTrue(state(alice).isPending("maritime_hat"));

        var first = claims.claim(alice);
        assertTrue(first.stream().anyMatch(d -> d.reward() == Reward.MARITIME_HAT && d.given()));
        assertEquals(1, hats(alice));
        assertTrue(state(alice).isDelivered("maritime_hat"));

        claims.claim(alice);
        assertEquals(1, hats(alice), "a second claim hands over nothing");
    }

    @Test
    void aCosmeticIsAPaperHeadItemWithTheLiteralCosmeticKeyAndNoArmour() {
        for (Reward reward : new Reward[] {Reward.VERDANT_WREATH, Reward.MARITIME_HAT, Reward.PASTORAL_HEADPIECE}) {
            ItemStack item = RewardItems.cosmetic(reward);
            var meta = item.getItemMeta();
            assertEquals(Material.PAPER, item.getType());
            assertEquals(List.of("cosmetic_almanac_" + reward.id()), meta.getCustomModelDataComponent().getStrings());
            assertEquals(EquipmentSlot.HEAD, meta.getEquippable().getSlot());
            assertNull(meta.getEquippable().getModel(), "no asset id, so it is drawn as the item's own 3D model");
            assertTrue(meta.getAttributeModifiers() == null || meta.getAttributeModifiers().isEmpty(), "no stat buffs");
        }
    }

    // ---- titles ----

    @Test
    void aTitleCanOnlyBeWornOnceEarnedAndNoneHidesIt() {
        assertFalse(titles.equip(alice.getUniqueId(), "verdant_sovereign"));
        giveSets(alice, FARMING_SETS);
        assertTrue(titles.equip(alice.getUniqueId(), "verdant_sovereign"));
        assertEquals("[Verdant Sovereign]", shownTitles.get(shownTitles.size() - 1));

        titles.equip(alice.getUniqueId(), RewardState.NONE);
        assertEquals("-", shownTitles.get(shownTitles.size() - 1));
        assertTrue(titles.equipped(alice.getUniqueId()).isEmpty());
    }

    @Test
    void masterBreederStillShowsByDefaultAndCanBeSwappedForABlessingTitle() {
        giveSet(alice, "master_breeder");
        titles.refresh(alice.getUniqueId());
        assertEquals("[Master Breeder]", shownTitles.get(shownTitles.size() - 1));

        giveSets(alice, FISHING_SETS);
        titles.equip(alice.getUniqueId(), "master_of_the_deep");
        assertEquals("[Master of the Deep]", shownTitles.get(shownTitles.size() - 1));
        assertEquals(List.of("master_breeder", "master_of_the_deep"),
                titles.available(alice.getUniqueId()).stream().map(t -> t.id()).toList());
    }

    // ---- auras ----

    @Test
    void anAuraNeedsItsBlessingAndPersistsAcrossRelog() {
        assertFalse(auras.equip(alice.getUniqueId(), "verdant"));
        giveSets(alice, FARMING_SETS);
        assertTrue(auras.equip(alice.getUniqueId(), "verdant"));

        store.unload(alice.getUniqueId());
        auras.forget(alice.getUniqueId());
        auras.refresh(alice.getUniqueId());
        assertEquals(Aura.VERDANT, auras.equipped(alice.getUniqueId()));
    }

    @Test
    void theAuraTaskVisitsOnlyWearersAndStopsWhenTheyLeaveOrTurnItOff() {
        PlayerMock bob = server.addPlayer("Bob");
        giveSets(alice, FARMING_SETS);
        auras.refresh(alice.getUniqueId());
        auras.refresh(bob.getUniqueId());
        assertEquals(1, auras.wearers());

        auras.tick();
        assertEquals(List.of("Alice:verdant"), puffs, "Bob wears nothing, so he is never visited");

        auras.equip(alice.getUniqueId(), RewardState.NONE);
        puffs.clear();
        auras.tick();
        assertTrue(puffs.isEmpty());

        auras.equip(alice.getUniqueId(), "verdant");
        auras.forget(alice.getUniqueId());
        auras.tick();
        assertTrue(puffs.isEmpty(), "a player who quit is dropped");
    }

    @Test
    void auraParticlesReallyReachTheWorld() {
        // The default emitter draws with World.spawnParticle; every aura must be drawable.
        AuraEmit.draw(alice);
    }

    // ---- menu ----

    @Test
    void thePrestigeButtonAppearsOnlyOnceThereIsSomethingToChoose() {
        assertEquals(Material.BLACK_STAINED_GLASS_PANE, menus.main(alice).getInventory().getItem(AlmanacMenus.PRESTIGE_SLOT).getType());
        giveSets(alice, FISHING_SETS);
        assertEquals(Material.NETHER_STAR, menus.main(alice).getInventory().getItem(AlmanacMenus.PRESTIGE_SLOT).getType());
    }

    @Test
    void clickingATitleAndAnAuraInTheMenuEquipsThem() {
        giveSets(alice, FARMING_SETS);
        giveSets(alice, FISHING_SETS);
        auras.equip(alice.getUniqueId(), RewardState.NONE);
        var menu = prestige.prestige(alice);
        menu.click(PrestigeMenus.TITLE_SLOTS[1], ClickType.LEFT);
        menu.click(PrestigeMenus.AURA_SLOTS[1], ClickType.LEFT);
        assertEquals("master_of_the_deep", state(alice).equippedTitle());
        assertEquals("deep", state(alice).equippedAura());
        assertEquals(Aura.DEEP, auras.equipped(alice.getUniqueId()));

        menu.click(PrestigeMenus.HIDE_TITLE_SLOT, ClickType.LEFT);
        menu.click(PrestigeMenus.NO_AURA_SLOT, ClickType.LEFT);
        assertEquals(RewardState.NONE, state(alice).equippedTitle());
        assertNull(auras.equipped(alice.getUniqueId()));
    }

    // ---- pet skin ----

    @Test
    void thePetSkinPickNeedsTheBreedingBlessing() {
        assertFalse(pets.canPick(alice.getUniqueId()));
        assertFalse(pets.arm(alice.getUniqueId(), PetSkin.byId("wolf_ashen").orElseThrow()));
        giveSets(alice, FARMING_SETS);
        assertFalse(pets.canPick(alice.getUniqueId()), "only the breeding blessing gives it");
        giveSets(alice, BREEDING_SETS);
        assertTrue(pets.canPick(alice.getUniqueId()));
    }

    @Test
    void aSkinChangesTheVariantOfOneOwnedPetAndSpendsThePick() {
        giveSets(alice, BREEDING_SETS);
        Wolf wolf = wolfOwnedBy(alice);
        Wolf.Variant before = wolf.getVariant();
        PetSkin target = PetSkin.byId(before == Wolf.Variant.ASHEN ? "wolf_snowy" : "wolf_ashen").orElseThrow();
        assertTrue(pets.arm(alice.getUniqueId(), target));

        assertEquals(PetSkins.Result.APPLIED, pets.apply(alice, wolf));
        assertEquals(target.id().equals("wolf_snowy") ? Wolf.Variant.SNOWY : Wolf.Variant.ASHEN, wolf.getVariant());
        assertEquals(alice.getUniqueId().toString(), wolf.getPersistentDataContainer().get(PetSkins.SKINNED, org.bukkit.persistence.PersistentDataType.STRING));
        assertTrue(state(alice).petSkinUsed());
        assertFalse(pets.canPick(alice.getUniqueId()));

        Wolf second = wolfOwnedBy(alice);
        assertFalse(pets.arm(alice.getUniqueId(), target), "the pick is spent");
        assertEquals(PetSkins.Result.NOT_ARMED, pets.apply(alice, second));
    }

    @Test
    void theSpentPickSurvivesRelogAndAnAdminReset() {
        giveSets(alice, BREEDING_SETS);
        pets.arm(alice.getUniqueId(), PetSkin.byId("wolf_ashen").orElseThrow());
        pets.apply(alice, wolfOwnedBy(alice));

        service.reset(alice.getUniqueId());
        store.unload(alice.getUniqueId());
        assertTrue(state(alice).petSkinUsed(), "reloaded from disk");
        assertFalse(pets.canPick(alice.getUniqueId()));

        giveSets(alice, BREEDING_SETS);
        assertFalse(pets.canPick(alice.getUniqueId()), "finishing the sets again does not re-arm it");
    }

    @Test
    void aPetThatIsNotYoursOrTheWrongKindIsRefusedAndTheArmedPickStays() {
        giveSets(alice, BREEDING_SETS);
        PlayerMock bob = server.addPlayer("Bob");
        Wolf bobsWolf = wolfOwnedBy(bob);
        Wolf wild = world.spawn(new Location(world, 4, 64, 4), Wolf.class);
        Cat cat = world.spawn(new Location(world, 6, 64, 6), Cat.class);
        cat.setTamed(true);
        cat.setOwner(alice);
        pets.arm(alice.getUniqueId(), PetSkin.byId("wolf_ashen").orElseThrow());

        assertEquals(PetSkins.Result.NOT_YOURS, pets.apply(alice, bobsWolf));
        assertEquals(PetSkins.Result.NOT_YOURS, pets.apply(alice, wild));
        assertEquals(PetSkins.Result.WRONG_KIND, pets.apply(alice, cat));
        assertFalse(state(alice).petSkinUsed());
        assertNotNull(pets.armed(alice.getUniqueId()));
    }

    @Test
    void catsAndParrotsHaveSkinsToo() {
        giveSets(alice, BREEDING_SETS);
        Cat cat = world.spawn(new Location(world, 6, 64, 6), Cat.class);
        cat.setTamed(true);
        cat.setOwner(alice);
        pets.arm(alice.getUniqueId(), PetSkin.byId("cat_ragdoll").orElseThrow());
        assertEquals(PetSkins.Result.APPLIED, pets.apply(alice, cat));
        assertEquals(Cat.Type.RAGDOLL, cat.getCatType());

        assertFalse(PetSkin.of(org.bukkit.entity.EntityType.PARROT).isEmpty());
        assertEquals(5, PetSkin.of(org.bukkit.entity.EntityType.PARROT).size());
        Parrot parrot = world.spawn(new Location(world, 8, 64, 8), Parrot.class);
        PetSkin.byId("parrot_cyan").orElseThrow().apply(parrot);
        assertEquals(Parrot.Variant.CYAN, parrot.getVariant());
    }

    @Test
    void theMenuArmsAPickFromTheSkinList() {
        giveSets(alice, BREEDING_SETS);
        assertNotNull(prestige.prestige(alice).getInventory().getItem(PrestigeMenus.PET_SKIN_SLOT));
        prestige.prestige(alice).click(PrestigeMenus.PET_SKIN_SLOT, ClickType.LEFT);
        var kinds = (dev.sirbepy.mc.core.gui.Menu) alice.getOpenInventory().getTopInventory().getHolder();
        kinds.click(PrestigeMenus.KIND_SLOTS[0], ClickType.LEFT);
        var skins = (dev.sirbepy.mc.core.gui.Menu) alice.getOpenInventory().getTopInventory().getHolder();
        skins.click(PrestigeMenus.SKIN_SLOTS[0], ClickType.LEFT);
        assertEquals("wolf_ashen", pets.armed(alice.getUniqueId()).id());
        assertEquals(Category.BREEDING, Blessing.BREEDING.category());
    }

    /** The default emitter, run against a world that supports particles. */
    private static final class AuraEmit {
        static void draw(PlayerMock player) {
            for (Aura aura : Aura.values()) {
                aura.emit(player.getWorld(), player.getLocation());
            }
        }
    }
}
