package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.almanac.model.Piece;
import dev.sirbepy.mc.almanac.model.Tier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DropEngineTest extends AlmanacTestBase {

    private java.util.Optional<AlmanacService.Grant> farm() {
        return engine.roll(alice.getUniqueId(), Category.FARMING);
    }

    @Test
    void aMissedRollDropsNothing() {
        assertTrue(farm().isEmpty());
        assertEquals(0, totalOwned(alice));
    }

    @Test
    void aCommonRollBelowTheBaseChanceDropsACommonPiece() {
        dice.queueDoubles(0.99, 0.99, 0.11);
        Piece dropped = farm().orElseThrow().piece();
        assertEquals(Tier.COMMON, dropped.tier());
        assertEquals(Category.FARMING, dropped.category());
        assertTrue(owns(alice, dropped.id()));
    }

    @Test
    void aCommonRollAboveTheBaseChanceDropsNothing() {
        dice.queueDoubles(0.99, 0.99, 0.13);
        assertTrue(farm().isEmpty());
    }

    @Test
    void theRarestTierRollsFirstAndOnlyOnePieceDrops() {
        // Rare, then the missing-bias draw; the third value would have been the uncommon roll, never made.
        dice.queueDoubles(0.01, 0.5, 0.01);
        Piece dropped = farm().orElseThrow().piece();
        assertEquals(Tier.RARE, dropped.tier());
        assertEquals(1, totalOwned(alice));
        assertEquals(1, dice.leftover().size());
    }

    @Test
    void fishingDropsFishingPiecesOnly() {
        dice.queueDoubles(0.99, 0.99, 0.01);
        assertEquals(Category.FISHING, engine.roll(alice.getUniqueId(), Category.FISHING).orElseThrow().piece().category());
    }

    @Test
    void breedingUsesItsOwnHigherBaseChances() {
        // 0.25 misses farming common (0.12) but hits breeding common (0.30).
        dice.queueDoubles(0.99, 0.99, 0.25);
        assertTrue(engine.roll(alice.getUniqueId(), Category.BREEDING).isPresent());
        now += 60_000;
        dice.queueDoubles(0.99, 0.99, 0.25);
        assertTrue(farm().isEmpty());
    }

    @Test
    void theFinalChanceIsCappedNoMatterTheMultiplier() {
        giveSet(alice, "harvesting_arts");
        giveSet(alice, "bountiful_harvest");
        double multiplier = service.dropMultiplier(alice.getUniqueId());
        assertEquals(2.5, multiplier);
        // Breeding common is 0.30 * 2.5 = 0.75 raw.
        assertEquals(0.40, engine.chance(Category.BREEDING, Tier.COMMON, multiplier), 1e-9);
        assertEquals(0.05, engine.chance(Category.FARMING, Tier.RARE, multiplier), 1e-9);
    }

    @Test
    void theMultiplierRaisesTheChanceActuallyRolled() {
        // 0.15 misses the base farming common 0.12 but hits it with Bountiful Harvest (0.24).
        dice.queueDoubles(0.99, 0.99, 0.15);
        assertTrue(farm().isEmpty());

        giveSet(alice, "bountiful_harvest");
        dice.queueDoubles(0.99, 0.99, 0.15);
        assertTrue(farm().isPresent());
    }

    @Test
    void aPieceTheTierLacksIsPreferredByTheMissingBias() {
        var commons = catalog.piecesOf(Category.FARMING, Tier.COMMON);
        commons.stream().skip(1).forEach(piece -> service.grant(alice.getUniqueId(), piece));
        Piece missing = commons.get(0);

        // 0.5 is under the 0.7 bias: the draw is among the one missing piece.
        dice.queueDoubles(0.99, 0.99, 0.01, 0.5);
        assertEquals(missing, farm().orElseThrow().piece());
    }

    @Test
    void aRollAboveTheBiasDrawsFromTheWholeTier() {
        var commons = catalog.piecesOf(Category.FARMING, Tier.COMMON);
        commons.stream().skip(1).forEach(piece -> service.grant(alice.getUniqueId(), piece));

        // 0.9 is over the bias, and index 1 of the full tier is a piece the player already owns.
        dice.queueDoubles(0.99, 0.99, 0.01, 0.9);
        dice.queueInts(1);
        assertEquals(commons.get(1), farm().orElseThrow().piece());
    }

    @Test
    void withNothingMissingTheBiasDoesNotConsumeAnotherRoll() {
        catalog.piecesOf(Category.FARMING, Tier.COMMON).forEach(piece -> service.grant(alice.getUniqueId(), piece));
        dice.queueDoubles(0.99, 0.99, 0.01, 0.123);
        farm();
        assertEquals(1, dice.leftover().size(), "the bias draw was skipped, so its value is still queued");
    }

    @Test
    void breedingRollsOncePerCooldownWindowEvenWhenTheFirstMisses() {
        dice.queueDoubles(0.99, 0.99, 0.99);
        assertTrue(engine.roll(alice.getUniqueId(), Category.BREEDING).isEmpty());

        // Inside the 30 s window the dice are not touched at all.
        now += 29_000;
        dice.queueDoubles(0.01);
        assertTrue(engine.roll(alice.getUniqueId(), Category.BREEDING).isEmpty());
        assertEquals(1, dice.leftover().size());

        now += 1_000;
        assertTrue(engine.roll(alice.getUniqueId(), Category.BREEDING).isPresent());
    }

    @Test
    void theBreedingCooldownIsPerPlayer() {
        var bob = server.addPlayer("Bob");
        dice.queueDoubles(0.99, 0.99, 0.99);
        engine.roll(alice.getUniqueId(), Category.BREEDING);
        dice.queueDoubles(0.99, 0.99, 0.01);
        assertTrue(engine.roll(bob.getUniqueId(), Category.BREEDING).isPresent());
    }

    @Test
    void farmingAndFishingHaveNoCooldown() {
        dice.queueDoubles(0.99, 0.99, 0.01);
        assertTrue(farm().isPresent());
        dice.queueDoubles(0.99, 0.99, 0.01);
        assertTrue(farm().isPresent());
    }
}
