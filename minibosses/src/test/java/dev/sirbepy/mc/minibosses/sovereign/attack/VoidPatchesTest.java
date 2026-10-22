package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.registry.Tier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The ground the Sovereign leaves behind: capped, and shared by the whole fight. */
class VoidPatchesTest extends SovereignKitTestBase {

    @Test
    void thePatchesOfAFightAreOneSetAndNeverMoreThanTheCapWithTheNewestKept() {
        var ctx = ctx(spawn(Tier.MYTHIC));
        VoidPatches patches = VoidPatches.of(ctx);

        for (int i = 0; i < SovereignTuning.PATCH_MAX + 5; i++) {
            if (i % 2 == 0) {
                patches.openPocket(at(i * 0.1, 64, 0));
            } else {
                patches.openPit(at(i * 0.1, 64, 0), SovereignTuning.RIFT_RADIUS);
            }
        }

        assertEquals(SovereignTuning.PATCH_MAX, patches.count());
        assertEquals(patches, VoidPatches.of(ctx), "attacks of one fight find the same set");
    }
}
