package dev.sirbepy.mc.almanac;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServiceTest extends AlmanacTestBase {

    @Test
    void theLastMissingPieceCompletesTheSetExactlyOnce() {
        var pieces = set("green_thumb").pieces();
        for (int i = 0; i < pieces.size() - 1; i++) {
            assertTrue(service.grant(alice.getUniqueId(), pieces.get(i)).completed().isEmpty());
        }
        assertFalse(service.hasSet(alice.getUniqueId(), "green_thumb"));

        var last = service.grant(alice.getUniqueId(), pieces.get(pieces.size() - 1));
        assertEquals("green_thumb", last.completed().orElseThrow().id());
        assertTrue(service.hasSet(alice.getUniqueId(), "green_thumb"));

        // A duplicate of an already complete set must not announce completion again.
        assertTrue(service.grant(alice.getUniqueId(), pieces.get(0)).completed().isEmpty());
    }

    @Test
    void duplicatesCountAndAreNotNew() {
        assertTrue(service.grant(alice.getUniqueId(), piece("gt_trowel")).isNew());
        var again = service.grant(alice.getUniqueId(), piece("gt_trowel"));
        assertFalse(again.isNew());
        assertEquals(2, again.count());
    }

    @Test
    void ownedPiecesOfAnotherSetDoNotCountTowardThisOne() {
        giveSet(alice, "master_botanist");
        assertFalse(service.hasSet(alice.getUniqueId(), "green_thumb"));
        assertEquals(1, service.completedSets(alice.getUniqueId()).size());
    }

    @Test
    void harvestingArtsAndBountifulHarvestAddUpInsteadOfCompounding() {
        var id = alice.getUniqueId();
        assertEquals(1.0, service.dropMultiplier(id));
        giveSet(alice, "harvesting_arts");
        assertEquals(1.5, service.dropMultiplier(id));
        giveSet(alice, "bountiful_harvest");
        assertEquals(2.5, service.dropMultiplier(id));
    }

    @Test
    void bountifulHarvestAloneDoublesTheChance() {
        giveSet(alice, "bountiful_harvest");
        assertEquals(2.0, service.dropMultiplier(alice.getUniqueId()));
    }

    @Test
    void masterBotanistOnlyBoostsGreenThumb() {
        var id = alice.getUniqueId();
        giveSet(alice, "master_botanist");
        assertEquals(0.0, service.greenThumbChance(id), "inert without Green Thumb");

        giveSet(alice, "green_thumb");
        assertEquals(0.20, service.greenThumbChance(id), 1e-9);
    }

    @Test
    void greenThumbAloneIsTenPercent() {
        giveSet(alice, "green_thumb");
        assertEquals(0.10, service.greenThumbChance(alice.getUniqueId()), 1e-9);
    }

    @Test
    void resetRemovesTheBonuses() {
        giveSet(alice, "harvesting_arts");
        service.reset(alice.getUniqueId());
        assertEquals(1.0, service.dropMultiplier(alice.getUniqueId()));
    }

    @Test
    void merchantBonusFollowsTheSet() {
        assertEquals(0.0, service.merchantBonus(alice.getUniqueId()));
        giveSet(alice, "merchants_eye");
        assertEquals(0.10, service.merchantBonus(alice.getUniqueId()), 1e-9);
    }

    @Test
    void anUnknownSetIsNeverOwned() {
        assertFalse(service.hasSet(alice.getUniqueId(), "no_such_set"));
    }
}
