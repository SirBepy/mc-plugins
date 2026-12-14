package dev.sirbepy.mc.minibosses.kit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GuardianBalanceTest {

    @Test
    void aShotCountsForLessThanAMeleeBlowAndBothForLessThanFull() {
        double melee = GuardianBalance.factorFor(false);
        double ranged = GuardianBalance.factorFor(true);
        assertEquals(GuardianBalance.DAMAGE_TAKEN, melee, 1e-9);
        assertTrue(ranged < melee, "a bow must not out-damage a sword against a Guardian");
        assertTrue(melee < 1.0, "Guardians take less than the raw blow");
        assertEquals(melee * GuardianBalance.RANGED_DAMAGE_TAKEN, ranged, 1e-9);
    }
}
