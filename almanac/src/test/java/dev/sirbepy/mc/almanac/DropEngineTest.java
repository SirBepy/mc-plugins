package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.config.AlmanacConfig;
import dev.sirbepy.mc.almanac.drop.DropContext;
import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.almanac.model.Condition;
import dev.sirbepy.mc.almanac.model.Piece;
import dev.sirbepy.mc.almanac.model.Tier;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DropEngineTest extends AlmanacTestBase {

    private static final long LOCK = 10 * 60_000L;

    private java.util.Optional<AlmanacService.Grant> farm() {
        return engine.roll(alice.getUniqueId(), Category.FARMING, DropContext.any());
    }

    /** With every piece eligible all five tiers roll, rarest first: a miss for each tier above {@code hit}, then {@code value}. */
    private void queueHit(Tier hit, double value) {
        for (Tier tier : Tier.values()) {
            if (tier == hit) {
                dice.queueDoubles(value);
                return;
            }
            dice.queueDoubles(0.99);
        }
    }

    private static DropContext at(String source, Condition... active) {
        return at(source, "inland", active);
    }

    private static DropContext at(String source, String biome, Condition... active) {
        Set<Condition> now = EnumSet.noneOf(Condition.class);
        now.addAll(java.util.List.of(active));
        return new DropContext(source, biome, now, false);
    }

    @Test
    void aMissedRollDropsNothing() {
        assertTrue(farm().isEmpty());
        assertEquals(0, totalOwned(alice));
    }

    @Test
    void aCommonRollBelowTheBaseChanceDropsACommonPiece() {
        queueHit(Tier.COMMON, 0.003);
        Piece dropped = farm().orElseThrow().piece();
        assertEquals(Tier.COMMON, dropped.tier());
        assertEquals(Category.FARMING, dropped.category());
        assertTrue(owns(alice, dropped.id()));
    }

    @Test
    void aCommonRollAboveTheBaseChanceDropsNothing() {
        queueHit(Tier.COMMON, 0.005);
        assertTrue(farm().isEmpty());
    }

    @Test
    void theRarestTierRollsFirstAndOnlyOnePieceDrops() {
        // Legendary and epic miss, rare hits, then the missing-bias draw; the last value would have been the uncommon roll.
        dice.queueDoubles(0.99, 0.99, 0.0001, 0.5, 0.0001);
        Piece dropped = farm().orElseThrow().piece();
        assertEquals(Tier.RARE, dropped.tier());
        assertEquals(1, totalOwned(alice));
        assertEquals(1, dice.leftover().size());
    }

    @Test
    void aLegendaryHitBeatsEveryLowerTier() {
        dice.queueDoubles(0.00001);
        assertEquals(Tier.LEGENDARY, farm().orElseThrow().piece().tier());
    }

    @Test
    void fishingDropsFishingPiecesOnly() {
        queueHit(Tier.COMMON, 0.001);
        assertEquals(Category.FISHING, engine.roll(alice.getUniqueId(), Category.FISHING, DropContext.any()).orElseThrow().piece().category());
    }

    @Test
    void breedingUsesItsOwnHigherBaseChances() {
        // 0.02 misses farming common (0.004) but hits breeding common (0.03).
        queueHit(Tier.COMMON, 0.02);
        assertTrue(engine.roll(alice.getUniqueId(), Category.BREEDING, DropContext.any()).isPresent());
        now += LOCK + 60_000;
        queueHit(Tier.COMMON, 0.02);
        assertTrue(farm().isEmpty());
    }

    @Test
    void theFinalChanceIsCappedNoMatterTheMultiplier() {
        var yaml = resource("config.yml");
        yaml.set("drops.max-final-chance", 0.05);
        service.reload(catalog, new AlmanacConfig(yaml));
        giveSet(alice, "harvesting_arts");
        giveSet(alice, "bountiful_harvest");
        double multiplier = service.dropMultiplier(alice.getUniqueId());
        assertEquals(2.5, multiplier);
        // Breeding common is 0.03 * 2.5 = 0.075 raw.
        assertEquals(0.05, engine.chance(Category.BREEDING, Tier.COMMON, multiplier), 1e-9);
        assertEquals(0.0006 * 2.5, engine.chance(Category.FARMING, Tier.RARE, multiplier), 1e-9);
    }

    @Test
    void theMultiplierRaisesTheChanceActuallyRolled() {
        // 0.005 misses the base farming common 0.004 but hits it with Bountiful Harvest (0.008).
        queueHit(Tier.COMMON, 0.005);
        assertTrue(farm().isEmpty());

        giveSet(alice, "bountiful_harvest");
        queueHit(Tier.COMMON, 0.005);
        assertTrue(farm().isPresent());
    }

    @Test
    void aPieceTheTierLacksIsPreferredByTheMissingBias() {
        var commons = catalog.piecesOf(Category.FARMING, Tier.COMMON);
        commons.stream().skip(1).forEach(piece -> service.grant(alice.getUniqueId(), piece));
        Piece missing = commons.get(0);

        // 0.5 is under the 0.7 bias: the draw is among the one missing piece.
        queueHit(Tier.COMMON, 0.001);
        dice.queueDoubles(0.5);
        assertEquals(missing, farm().orElseThrow().piece());
    }

    @Test
    void aRollAboveTheBiasDrawsFromTheWholeTier() {
        var commons = catalog.piecesOf(Category.FARMING, Tier.COMMON);
        commons.stream().skip(1).forEach(piece -> service.grant(alice.getUniqueId(), piece));

        // 0.9 is over the bias, and index 1 of the full tier is a piece the player already owns.
        queueHit(Tier.COMMON, 0.001);
        dice.queueDoubles(0.9);
        dice.queueInts(1);
        assertEquals(commons.get(1), farm().orElseThrow().piece());
    }

    @Test
    void withNothingMissingTheBiasDoesNotConsumeAnotherRoll() {
        catalog.piecesOf(Category.FARMING, Tier.COMMON).forEach(piece -> service.grant(alice.getUniqueId(), piece));
        queueHit(Tier.COMMON, 0.001);
        dice.queueDoubles(0.123);
        farm();
        assertEquals(1, dice.leftover().size(), "the bias draw was skipped, so its value is still queued");
    }

    @Test
    void breedingRollsOncePerCooldownWindowEvenWhenTheFirstMisses() {
        dice.queueDoubles(0.99, 0.99, 0.99, 0.99, 0.99);
        assertTrue(engine.roll(alice.getUniqueId(), Category.BREEDING, DropContext.any()).isEmpty());

        // Inside the 30 s window the dice are not touched at all, so these five (a common hit last) are still queued.
        now += 29_000;
        dice.queueDoubles(0.99, 0.99, 0.99, 0.99, 0.001);
        assertTrue(engine.roll(alice.getUniqueId(), Category.BREEDING, DropContext.any()).isEmpty());
        assertEquals(5, dice.leftover().size());

        now += 1_000;
        assertTrue(engine.roll(alice.getUniqueId(), Category.BREEDING, DropContext.any()).isPresent());
    }

    @Test
    void theBreedingCooldownIsPerPlayer() {
        var bob = server.addPlayer("Bob");
        dice.queueDoubles(0.99, 0.99, 0.99, 0.99, 0.99);
        engine.roll(alice.getUniqueId(), Category.BREEDING, DropContext.any());
        queueHit(Tier.COMMON, 0.01);
        assertTrue(engine.roll(bob.getUniqueId(), Category.BREEDING, DropContext.any()).isPresent());
    }

    // ---- the drop lock ----

    @Test
    void aDropLocksEveryCategoryForTenMinutes() {
        queueHit(Tier.COMMON, 0.001);
        assertTrue(farm().isPresent());

        queueHit(Tier.COMMON, 0.001);
        assertTrue(engine.roll(alice.getUniqueId(), Category.FISHING, DropContext.any()).isEmpty(), "another category is locked too");
        now += LOCK - 1;
        assertTrue(farm().isEmpty());
        assertEquals(5, dice.leftover().size(), "a locked roll never touches the dice");

        now += 1;
        assertTrue(farm().isPresent());
    }

    @Test
    void aMissDoesNotStartTheLock() {
        assertTrue(farm().isEmpty());
        queueHit(Tier.COMMON, 0.001);
        assertTrue(farm().isPresent());
    }

    @Test
    void theLockIsPerPlayer() {
        var bob = server.addPlayer("Bob");
        queueHit(Tier.COMMON, 0.001);
        farm();
        queueHit(Tier.COMMON, 0.001);
        assertTrue(engine.roll(bob.getUniqueId(), Category.FARMING, DropContext.any()).isPresent());
    }

    @Test
    void loggingOutDoesNotCutTheLockShort() {
        queueHit(Tier.COMMON, 0.001);
        farm();
        engine.forget(alice.getUniqueId());
        queueHit(Tier.COMMON, 0.001);
        assertTrue(farm().isEmpty());
    }

    // ---- sources and conditions ----

    @Test
    void aTierWithNoFittingPieceIsNotRolled() {
        // Wheat at night fits an uncommon (Binding Twine) and a common (Reaper's Scythe) and nothing rarer.
        dice.queueDoubles(0.99, 0.001);
        Piece dropped = engine.roll(alice.getUniqueId(), Category.FARMING, at("wheat", Condition.NIGHT)).orElseThrow().piece();
        assertEquals("ha_scythe", dropped.id());
        assertEquals(0, dice.leftover().size());
    }

    @Test
    void aPieceNeedsItsOwnCropNotJustTheRightTime() {
        // Carrots at night: the Scythe wants wheat, potatoes, nether wart or pitcher plants, so only the Twine fits.
        dice.queueDoubles(0.001);
        assertEquals("ha_binding_twine",
                engine.roll(alice.getUniqueId(), Category.FARMING, at("carrots", Condition.NIGHT)).orElseThrow().piece().id());
    }

    @Test
    void anEpicPieceOnlyDropsInItsStorm() {
        // Potatoes by day in a thunderstorm fit two epics (Golden Sickle, Orchard Key) and no legendary, so the
        // epic roll is the first die; the draw within the tier takes the first piece in sets.yml order.
        dice.queueDoubles(0.0001);
        assertEquals("ha_golden_sickle",
                engine.roll(alice.getUniqueId(), Category.FARMING,
                        at("potatoes", Condition.DAY, Condition.RAIN, Condition.THUNDER)).orElseThrow().piece().id());
    }

    @Test
    void nothingDropsWhenNoPieceFitsTheMoment() {
        // A cocoa pod in plain daylight fits no piece at all.
        assertTrue(engine.roll(alice.getUniqueId(), Category.FARMING, at("cocoa", Condition.DAY)).isEmpty());
        assertEquals(0, dice.leftover().size());
    }

    @Test
    void aFishingPieceNeedsItsBiomeToo() {
        // A cod in a thunderstorm over deep ocean fits only the Kraken's Tooth (epic); over plains it fits nothing.
        dice.queueDoubles(0.0003);
        assertEquals("tc_kraken_tooth",
                engine.roll(alice.getUniqueId(), Category.FISHING, at("cod", "deep_ocean", Condition.RAIN, Condition.THUNDER)).orElseThrow().piece().id());

        now += LOCK;
        assertTrue(engine.roll(alice.getUniqueId(), Category.FISHING, at("cod", "inland", Condition.THUNDER)).isEmpty());
        assertEquals(0, dice.leftover().size());
    }

    @Test
    void biomeKeysFoldIntoTheirGroupByName() {
        assertEquals("deep_ocean", DropContext.biomeGroup("minecraft:deep_lukewarm_ocean"));
        assertEquals("warm_ocean", DropContext.biomeGroup("minecraft:warm_ocean"));
        assertEquals("ocean", DropContext.biomeGroup("minecraft:lukewarm_ocean"));
        assertEquals("cold", DropContext.biomeGroup("minecraft:frozen_river"));
        assertEquals("cold", DropContext.biomeGroup("terralith:ice_marsh"));
        assertEquals("river", DropContext.biomeGroup("minecraft:river"));
        assertEquals("swamp", DropContext.biomeGroup("minecraft:mangrove_swamp"));
        assertEquals("jungle", DropContext.biomeGroup("minecraft:bamboo_jungle"));
        assertEquals("caves", DropContext.biomeGroup("minecraft:lush_caves"));
        assertEquals("arid", DropContext.biomeGroup("minecraft:wooded_badlands"));
        assertEquals("inland", DropContext.biomeGroup("minecraft:plains"));
    }

    @Test
    void theTestServerSwitchLetsAnyPieceDropWhateverTheMoment() {
        var yaml = resource("config.yml");
        yaml.set("drops.ignore-restrictions", true);
        service.reload(catalog, new AlmanacConfig(yaml));
        queueHit(Tier.COMMON, 0.001);
        assertTrue(engine.roll(alice.getUniqueId(), Category.FARMING, at("cocoa", Condition.DAY)).isPresent());
    }

    @Test
    void theTimeOfDayBandsMatchTheVanillaClock() {
        assertEquals(Set.of(Condition.DAWN), DropContext.conditions(0, false, false));
        assertEquals(Set.of(Condition.DAWN), DropContext.conditions(23_500, false, false));
        assertEquals(Set.of(Condition.DAY), DropContext.conditions(6_000, false, false));
        assertEquals(Set.of(Condition.DUSK), DropContext.conditions(12_500, false, false));
        assertEquals(Set.of(Condition.NIGHT), DropContext.conditions(18_000, false, false));
        assertEquals(Set.of(Condition.NIGHT), DropContext.conditions(18_000 + 24_000 * 3, false, false));
    }

    @Test
    void aThunderstormIsAlsoRain() {
        assertEquals(Set.of(Condition.DAY, Condition.RAIN), DropContext.conditions(6_000, true, false));
        assertEquals(Set.of(Condition.DAY, Condition.RAIN, Condition.THUNDER), DropContext.conditions(6_000, true, true));
        assertEquals(Set.of(Condition.DAY, Condition.RAIN, Condition.THUNDER), DropContext.conditions(6_000, false, true));
    }
}
