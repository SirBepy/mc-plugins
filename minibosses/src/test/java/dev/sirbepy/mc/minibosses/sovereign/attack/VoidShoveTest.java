package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Void Shove, run on its own against the real fight's context: the boss at the origin, Alice stood in or out of the circle. */
class VoidShoveTest extends SovereignKitTestBase {

    private static final VoidShove SHOVE = new VoidShove();
    private static final double HIT = BASE * SovereignTuning.SHOVE_DAMAGE_MULTIPLE;

    @ParameterizedTest
    @EnumSource(Tier.class)
    void aFighterNextToTheBossIsHurtAndThrownOutwardOnlyWhenTheWarningEnds(Tier tier) {
        LivingEntity boss = spawn(tier);
        alice.teleport(at(0, 64, 2));
        tough(alice);
        Location before = alice.getLocation();
        RunningAttack shove = SHOVE.start(ctx(boss));

        int warn = SovereignTuning.shoveWarnTicks(tier);
        ticks(shove, warn - 1);
        assertEquals(0.0, lost(alice), tier + ": nothing lands during the warning");
        assertEquals(before.getZ(), alice.getLocation().getZ(), 1e-9);
        shove.tick();

        assertEquals(HIT, lost(alice), 1e-6, tier + ": hurt once on the tick it lands");
        double moved = flat(before.getX(), before.getZ(), alice.getLocation().getX(), alice.getLocation().getZ());
        assertTrue(moved > 1.0, tier + ": thrown outward, moved " + moved);
        assertTrue(alice.getLocation().getZ() > before.getZ(), "and away from the boss, not toward it");
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void aFighterWhoLeftTheCircleDuringTheWarningIsNeitherHurtNorMoved(Tier tier) {
        LivingEntity boss = spawn(tier);
        alice.teleport(at(0, 64, 2));
        tough(alice);
        RunningAttack shove = SHOVE.start(ctx(boss));
        ticks(shove, 2);

        alice.teleport(at(0, 64, SovereignTuning.SHOVE_RADIUS + 3));
        Location out = alice.getLocation();
        ticks(shove, SovereignTuning.shoveWarnTicks(tier) + 5);

        assertEquals(0.0, lost(alice), tier.toString());
        assertEquals(out.getZ(), alice.getLocation().getZ(), 1e-9);
    }

    @Test
    void theWarningIsLongEnoughToSprintOutOfTheCircleAtEveryTier() {
        for (Tier tier : Tier.values()) {
            assertTrue(SovereignTuning.shoveWarnTicks(tier) * 0.28 > SovereignTuning.SHOVE_RADIUS, tier.toString());
        }
    }

    @Test
    void everyPhaseOfEveryTierCanPickIt() {
        for (Tier tier : Tier.values()) {
            for (int phase = 0; phase < 3; phase++) {
                assertTrue(SovereignPlans.forTier(tier).phase(phase).pool().stream()
                        .anyMatch(e -> e.attack().id().equals(VoidShove.ID)), tier + " phase " + phase);
            }
        }
    }
}
