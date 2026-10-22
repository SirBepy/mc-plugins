package dev.sirbepy.mc.minibosses.sovereign;

import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.relic.RelicRanks;
import dev.sirbepy.mc.minibosses.relic.RelicUpgrades;
import dev.sirbepy.mc.minibosses.relic.Relics;
import dev.sirbepy.mc.minibosses.relic.Sigils;
import dev.sirbepy.mc.minibosses.sentinel.HeartOfTheWild;
import dev.sirbepy.mc.minibosses.sentinel.SentinelFight;
import dev.sirbepy.mc.minibosses.tyrant.AshenCore;
import dev.sirbepy.mc.minibosses.tyrant.TyrantFight;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a Void Sovereign kill drops, the Void Sigils among it, and the smithing path that ranks the Hollow Crown up. */
class SovereignLootTest {

    private static final String SOVEREIGN = SovereignFight.GUARDIAN_ID;

    private PluginMock plugin;
    private HollowCrown crown;
    private HeartOfTheWild heart;
    private AshenCore core;
    private RelicRanks ranks;
    private Sigils sigils;
    private SovereignLoot loot;
    private RelicUpgrades upgrades;

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        crown = new HollowCrown(plugin);
        heart = new HeartOfTheWild(plugin);
        core = new AshenCore(plugin);
        ranks = new RelicRanks(plugin);
        sigils = new Sigils(plugin);
        loot = new SovereignLoot(crown, ranks, sigils);
        Relics relics = new Relics();
        relics.register(SentinelFight.GUARDIAN_ID, Material.HEART_OF_THE_SEA, heart::isHeartOfTheWild);
        relics.register(TyrantFight.GUARDIAN_ID, Material.NETHER_STAR, core::isAshenCore);
        relics.register(SOVEREIGN, Material.SHULKER_SHELL, crown::isHollowCrown);
        upgrades = new RelicUpgrades(relics, ranks, sigils);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private int count(List<ItemStack> drops, Tier tier) {
        return drops.stream().filter(drop -> sigils.is(drop, SOVEREIGN, tier)).mapToInt(ItemStack::getAmount).sum();
    }

    private ItemStack heroic() {
        return sigils.create(SOVEREIGN, Tier.HEROIC, 1);
    }

    private ItemStack mythic() {
        return sigils.create(SOVEREIGN, Tier.MYTHIC, 1);
    }

    // --- the drops ---

    @Test
    void normalDropsNoSigilsHeroicOneVoidSigilMythicTwoPlusOneMythicVoidSigil() {
        assertEquals(0, count(loot.forTier(Tier.NORMAL), Tier.HEROIC) + count(loot.forTier(Tier.NORMAL), Tier.MYTHIC));
        assertEquals(1, count(loot.forTier(Tier.HEROIC), Tier.HEROIC));
        assertEquals(0, count(loot.forTier(Tier.HEROIC), Tier.MYTHIC));
        assertEquals(2, count(loot.forTier(Tier.MYTHIC), Tier.HEROIC));
        assertEquals(1, count(loot.forTier(Tier.MYTHIC), Tier.MYTHIC));
    }

    @Test
    void theCrownStillDropsOnEveryTierAtRankIWithTheFillerOfBefore() {
        for (Tier tier : Tier.values()) {
            List<ItemStack> drops = loot.forTier(tier);
            List<ItemStack> crowns = drops.stream().filter(crown::isHollowCrown).toList();
            assertEquals(1, crowns.size(), tier + " must drop exactly one Hollow Crown");
            assertEquals(1, ranks.rankOf(crowns.get(0)));
            assertEquals("Rank I", plain(crowns.get(0).getItemMeta().lore().getLast()));
            int scale = tier.ordinal() + 1;
            assertEquals(4 * scale, drops.stream().filter(d -> d.getType() == Material.ENDER_PEARL).mapToInt(ItemStack::getAmount).sum());
            assertEquals(8 * scale, drops.stream().filter(d -> d.getType() == Material.END_STONE).mapToInt(ItemStack::getAmount).sum());
        }
    }

    @Test
    void theSigilsAreNamedAndStyledLikeTheOtherGuardiansAndSayWhoShedThem() {
        ItemStack heroic = heroic();
        ItemStack mythic = mythic();

        assertEquals(Material.PAPER, heroic.getType());
        assertEquals("Void Sigil", plain(heroic.getItemMeta().displayName()));
        assertEquals("Mythic Void Sigil", plain(mythic.getItemMeta().displayName()));
        assertEquals(Optional.of(SOVEREIGN), sigils.guardianOf(heroic));
        assertEquals(Optional.of(Tier.HEROIC), sigils.tierOf(heroic));
        assertEquals(Optional.of(Tier.MYTHIC), sigils.tierOf(mythic));
        assertEquals("Shed by the Void Sovereign.", plain(heroic.getItemMeta().lore().get(0)));
        assertEquals("At a smithing table, two raise a Hollow Crown to rank II.", plain(heroic.getItemMeta().lore().get(1)));
        assertEquals("At a smithing table, raises a rank II Hollow Crown to rank III.", plain(mythic.getItemMeta().lore().get(1)));
        assertEquals(NamespacedKey.minecraft("amethyst_shard"), heroic.getItemMeta().getItemModel());
        assertEquals(NamespacedKey.minecraft("echo_shard"), mythic.getItemMeta().getItemModel());
        assertEquals(Boolean.TRUE, mythic.getItemMeta().getEnchantmentGlintOverride());
        assertFalse(heroic.getItemMeta().hasEnchantmentGlintOverride());
    }

    @Test
    void aVoidSigilIsNotAnotherGuardiansSigilAndTheirNamesDiffer() {
        ItemStack voidSigil = heroic();
        ItemStack ashen = sigils.create(TyrantFight.GUARDIAN_ID, Tier.HEROIC, 1);
        ItemStack verdant = sigils.create(SentinelFight.GUARDIAN_ID, Tier.HEROIC, 1);

        assertTrue(sigils.is(voidSigil, SOVEREIGN, Tier.HEROIC));
        assertFalse(sigils.is(voidSigil, TyrantFight.GUARDIAN_ID, Tier.HEROIC));
        assertFalse(sigils.is(ashen, SOVEREIGN, Tier.HEROIC));
        assertFalse(sigils.is(verdant, SOVEREIGN, Tier.HEROIC));
        assertNotEqualNames(voidSigil, ashen, verdant);
    }

    private static void assertNotEqualNames(ItemStack... stacks) {
        long distinct = List.of(stacks).stream().map(s -> plain(s.getItemMeta().displayName())).distinct().count();
        assertEquals(stacks.length, distinct);
    }

    // --- ranking the Crown up ---

    @Test
    void aHeroicAndAMythicKillTogetherRankTheCrownFromIToIIIThroughTheSmithingRules() {
        List<ItemStack> haul = new ArrayList<>(loot.forTier(Tier.HEROIC));
        haul.addAll(loot.forTier(Tier.MYTHIC));
        ItemStack crownDrop = haul.stream().filter(crown::isHollowCrown).findFirst().orElseThrow();
        assertEquals(3, count(haul, Tier.HEROIC));
        assertEquals(1, count(haul, Tier.MYTHIC));

        // Rank I to II: a Heroic sigil as template, the Crown as base, a Heroic sigil as addition.
        Optional<ItemStack> two = upgrades.result(heroic(), crownDrop, heroic());
        assertTrue(two.isPresent());
        assertEquals(2, ranks.rankOf(two.get()));
        assertEquals("Rank II", plain(two.get().getItemMeta().lore().getLast()));
        // Rank II to III: the Mythic sigil as template and a Heroic one as addition.
        assertTrue(upgrades.result(heroic(), two.get(), heroic()).isEmpty(), "a Heroic template cannot reach rank III");
        Optional<ItemStack> three = upgrades.result(mythic(), two.get(), heroic());
        assertTrue(three.isPresent());
        assertEquals(3, ranks.rankOf(three.get()));
        assertEquals("Rank III", plain(three.get().getItemMeta().lore().getLast()));
        assertTrue(upgrades.result(heroic(), three.get(), heroic()).isEmpty(), "rank III is the cap");
    }

    @Test
    void theRankedCrownIsTheSameItemSoItKeepsWorking() {
        ItemStack three = upgrades.result(mythic(), upgrades.result(heroic(), crown.create(), heroic()).orElseThrow(), heroic())
                .orElseThrow();

        assertEquals(Material.SHULKER_SHELL, three.getType());
        assertTrue(crown.isHollowCrown(three), "the identifying marker survives every upgrade");
        assertEquals(1, three.getAmount());
    }

    @Test
    void aHollowCrownSavedBeforeRanksExistedStillReadsAsRankIAndCanBeRankedUp() {
        ItemStack saved = crown.create(); // no rank PDC, no rank line: as every Crown dropped before this change

        assertTrue(crown.isHollowCrown(saved));
        assertEquals(1, ranks.rankOf(saved));
        Optional<ItemStack> two = upgrades.result(heroic(), saved, heroic());
        assertTrue(two.isPresent());
        assertEquals(2, ranks.rankOf(two.get()));
        assertEquals(1, ranks.rankOf(saved), "the saved Crown itself is untouched");
    }

    @Test
    void anotherGuardiansSigilCannotRankTheCrownAndAVoidSigilCannotRankTheirRelics() {
        ItemStack ashen = sigils.create(TyrantFight.GUARDIAN_ID, Tier.HEROIC, 1);

        assertTrue(upgrades.result(ashen, crown.create(), ashen).isEmpty());
        assertTrue(upgrades.result(ashen, crown.create(), heroic()).isEmpty());
        assertTrue(upgrades.result(heroic(), core.create(), heroic()).isEmpty());
        assertTrue(upgrades.result(heroic(), heart.create(), heroic()).isEmpty());
        assertTrue(upgrades.result(heroic(), new ItemStack(Material.SHULKER_SHELL), heroic()).isEmpty(), "a vanilla shulker shell");
    }
}
