package dev.sirbepy.mc.minibosses.tyrant;

import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.relic.RelicRanks;
import dev.sirbepy.mc.minibosses.relic.RelicUpgrades;
import dev.sirbepy.mc.minibosses.relic.Relics;
import dev.sirbepy.mc.minibosses.relic.Sigils;
import dev.sirbepy.mc.minibosses.sentinel.HeartOfTheWild;
import dev.sirbepy.mc.minibosses.sentinel.SentinelFight;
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

/** What an Ashen Tyrant kill drops, the Ashen Sigils among it, and the smithing path that ranks the Core up. */
class TyrantLootTest {

    private static final String TYRANT = TyrantFight.GUARDIAN_ID;

    private PluginMock plugin;
    private AshenCore core;
    private HeartOfTheWild heart;
    private RelicRanks ranks;
    private Sigils sigils;
    private TyrantLoot loot;
    private RelicUpgrades upgrades;

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        core = new AshenCore(plugin);
        heart = new HeartOfTheWild(plugin);
        ranks = new RelicRanks(plugin);
        sigils = new Sigils(plugin);
        loot = new TyrantLoot(core, ranks, sigils);
        Relics relics = new Relics();
        relics.register(SentinelFight.GUARDIAN_ID, Material.HEART_OF_THE_SEA, heart::isHeartOfTheWild);
        relics.register(TYRANT, Material.NETHER_STAR, core::isAshenCore);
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
        return drops.stream().filter(drop -> sigils.is(drop, TYRANT, tier)).mapToInt(ItemStack::getAmount).sum();
    }

    private ItemStack heroic() {
        return sigils.create(TYRANT, Tier.HEROIC, 1);
    }

    private ItemStack mythic() {
        return sigils.create(TYRANT, Tier.MYTHIC, 1);
    }

    // --- the drops ---

    @Test
    void normalDropsNoSigilsHeroicOneAshenSigilMythicTwoPlusOneMythicAshenSigil() {
        assertEquals(0, count(loot.forTier(Tier.NORMAL), Tier.HEROIC) + count(loot.forTier(Tier.NORMAL), Tier.MYTHIC));
        assertEquals(1, count(loot.forTier(Tier.HEROIC), Tier.HEROIC));
        assertEquals(0, count(loot.forTier(Tier.HEROIC), Tier.MYTHIC));
        assertEquals(2, count(loot.forTier(Tier.MYTHIC), Tier.HEROIC));
        assertEquals(1, count(loot.forTier(Tier.MYTHIC), Tier.MYTHIC));
    }

    @Test
    void theCoreStillDropsOnEveryTierAtRankIWithTheFillerOfBefore() {
        for (Tier tier : Tier.values()) {
            List<ItemStack> drops = loot.forTier(tier);
            List<ItemStack> cores = drops.stream().filter(core::isAshenCore).toList();
            assertEquals(1, cores.size(), tier + " must drop exactly one Ashen Core");
            assertEquals(1, ranks.rankOf(cores.get(0)));
            assertEquals("Rank I", plain(cores.get(0).getItemMeta().lore().getLast()));
            int scale = tier.ordinal() + 1;
            assertEquals(4 * scale, drops.stream().filter(d -> d.getType() == Material.GOLD_INGOT).mapToInt(ItemStack::getAmount).sum());
            assertEquals(8 * scale, drops.stream().filter(d -> d.getType() == Material.NETHER_BRICK).mapToInt(ItemStack::getAmount).sum());
        }
    }

    @Test
    void theSigilsAreNamedAndStyledLikeTheSentinelsAndSayWhoShedThem() {
        ItemStack heroic = heroic();
        ItemStack mythic = mythic();

        assertEquals(Material.PAPER, heroic.getType());
        assertEquals("Ashen Sigil", plain(heroic.getItemMeta().displayName()));
        assertEquals("Mythic Ashen Sigil", plain(mythic.getItemMeta().displayName()));
        assertEquals(Optional.of(TYRANT), sigils.guardianOf(heroic));
        assertEquals(Optional.of(Tier.HEROIC), sigils.tierOf(heroic));
        assertEquals(Optional.of(Tier.MYTHIC), sigils.tierOf(mythic));
        assertEquals("Shed by the Ashen Tyrant.", plain(heroic.getItemMeta().lore().get(0)));
        assertEquals("At a smithing table, two raise an Ashen Core to rank II.", plain(heroic.getItemMeta().lore().get(1)));
        assertEquals("At a smithing table, two raise a Heart of the Wild to rank II.",
                plain(sigils.create(SentinelFight.GUARDIAN_ID, Tier.HEROIC, 1).getItemMeta().lore().get(1)));
        assertEquals("At a smithing table, raises a rank II Ashen Core to rank III.", plain(mythic.getItemMeta().lore().get(1)));
        assertEquals(NamespacedKey.minecraft("charcoal"), heroic.getItemMeta().getItemModel());
        assertEquals(NamespacedKey.minecraft("blaze_powder"), mythic.getItemMeta().getItemModel());
        assertEquals(Boolean.TRUE, mythic.getItemMeta().getEnchantmentGlintOverride());
        assertFalse(heroic.getItemMeta().hasEnchantmentGlintOverride());
    }

    @Test
    void anAshenSigilIsNotASentinelSigil() {
        ItemStack ashen = heroic();
        ItemStack verdant = sigils.create(SentinelFight.GUARDIAN_ID, Tier.HEROIC, 1);

        assertTrue(sigils.is(ashen, TYRANT, Tier.HEROIC));
        assertFalse(sigils.is(ashen, SentinelFight.GUARDIAN_ID, Tier.HEROIC));
        assertFalse(sigils.is(verdant, TYRANT, Tier.HEROIC));
        assertFalse(plain(ashen.getItemMeta().displayName()).equals(plain(verdant.getItemMeta().displayName())));
    }

    // --- ranking the Core up ---

    @Test
    void aHeroicAndAMythicKillTogetherRankTheCoreFromIToIIIThroughTheSmithingRules() {
        List<ItemStack> haul = new ArrayList<>(loot.forTier(Tier.HEROIC));
        haul.addAll(loot.forTier(Tier.MYTHIC));
        ItemStack coreDrop = haul.stream().filter(core::isAshenCore).findFirst().orElseThrow();
        assertEquals(3, count(haul, Tier.HEROIC));
        assertEquals(1, count(haul, Tier.MYTHIC));

        // Rank I to II: a Heroic sigil as template, the Core as base, a Heroic sigil as addition.
        Optional<ItemStack> two = upgrades.result(heroic(), coreDrop, heroic());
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
    void theRankedCoreIsTheSameItemSoItKeepsWorking() {
        ItemStack three = upgrades.result(mythic(), upgrades.result(heroic(), core.create(), heroic()).orElseThrow(), heroic())
                .orElseThrow();

        assertEquals(Material.NETHER_STAR, three.getType());
        assertTrue(core.isAshenCore(three), "the identifying marker survives every upgrade");
        assertEquals(1, three.getAmount());
    }

    @Test
    void anAshenCoreSavedBeforeRanksExistedStillReadsAsRankIAndCanBeRankedUp() {
        ItemStack saved = core.create(); // no rank PDC, no rank line: as every Core dropped before this change

        assertTrue(core.isAshenCore(saved));
        assertEquals(1, ranks.rankOf(saved));
        Optional<ItemStack> two = upgrades.result(heroic(), saved, heroic());
        assertTrue(two.isPresent());
        assertEquals(2, ranks.rankOf(two.get()));
        assertEquals(1, ranks.rankOf(saved), "the saved Core itself is untouched");
    }

    @Test
    void aSentinelSigilCannotRankTheCoreAndAnAshenSigilCannotRankTheHeart() {
        ItemStack verdant = sigils.create(SentinelFight.GUARDIAN_ID, Tier.HEROIC, 1);

        assertTrue(upgrades.result(verdant, core.create(), verdant).isEmpty());
        assertTrue(upgrades.result(verdant, core.create(), heroic()).isEmpty());
        assertTrue(upgrades.result(heroic(), heart.create(), heroic()).isEmpty());
        assertTrue(upgrades.result(heroic(), new ItemStack(Material.NETHER_STAR), heroic()).isEmpty(), "a vanilla nether star");
    }
}
