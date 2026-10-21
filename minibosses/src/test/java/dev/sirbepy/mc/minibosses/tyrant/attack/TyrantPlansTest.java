package dev.sirbepy.mc.minibosses.tyrant.attack;

import dev.sirbepy.mc.minibosses.engine.BossBrain;
import dev.sirbepy.mc.minibosses.engine.PhasePlan;
import dev.sirbepy.mc.minibosses.kit.MockAttributes;
import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Tyrant's phase plans, and the engine moving a real Tyrant through them. */
class TyrantPlansTest extends TyrantKitTestBase {

    @ParameterizedTest
    @EnumSource(Tier.class)
    void everyTierHasThreePhasesAtTheSharedThresholdsEachWithAnAttackToPick(Tier tier) {
        PhasePlan plan = TyrantPlans.forTier(tier);

        assertEquals(3, plan.phaseCount());
        assertEquals(0, plan.phaseFor(1.0));
        assertEquals(1, plan.phaseFor(0.70), "70 percent opens the second phase");
        assertEquals(2, plan.phaseFor(0.35), "35 percent opens the third");
        for (int phase = 0; phase < plan.phaseCount(); phase++) {
            assertTrue(plan.phase(phase).pool().stream().anyMatch(e -> e.attack().id().equals(CinderCleave.ID)),
                    tier + " phase " + phase + " can swing a cleave");
            assertEquals(TyrantTuning.gapTicks(tier, phase), plan.phase(phase).gapTicks());
        }
    }

    @Test
    void theBlowsComeFasterAsTheTierAndThePhaseRise() {
        for (Tier tier : Tier.values()) {
            for (int phase = 1; phase < 3; phase++) {
                assertTrue(TyrantTuning.gapTicks(tier, phase) < TyrantTuning.gapTicks(tier, phase - 1),
                        tier + " phase " + phase);
            }
        }
        for (int phase = 0; phase < 3; phase++) {
            assertTrue(TyrantTuning.gapTicks(Tier.HEROIC, phase) < TyrantTuning.gapTicks(Tier.NORMAL, phase));
            assertTrue(TyrantTuning.gapTicks(Tier.MYTHIC, phase) < TyrantTuning.gapTicks(Tier.HEROIC, phase));
        }
    }

    @Test
    void aPhaseWithOnlyTheCleaveInItRepeatsTheCleave() {
        PhasePlan plan = TyrantPlans.forTier(Tier.NORMAL);

        for (int phase = 0; phase < plan.phaseCount(); phase++) {
            Optional<?> picked = plan.pick(phase, new Random(1), CinderCleave.ID, attack -> false);
            assertTrue(picked.isPresent(), "phase " + phase + " picks the cleave again after the cleave");
        }
    }

    @Test
    void eachPhaseChangeStaggersTheBodyWithAnExtinguishingHiss() throws ReflectiveOperationException {
        LivingEntity boss = spawn(Tier.NORMAL);
        if (boss.getAttribute(Attribute.MAX_HEALTH) == null) {
            MockAttributes.give(boss, Attribute.MAX_HEALTH, 140.0);
        }
        BossBrain brain = runtime.get(boss.getUniqueId()).orElseThrow();
        assertEquals(0, brain.phase());

        boss.setHealth(boss.getAttribute(Attribute.MAX_HEALTH).getValue() * 0.6);
        runtime.tick();

        assertEquals(1, brain.phase());
        assertEquals("stagger", body(boss).rig().pose());
        assertTrue(effects.sounds.contains(Sound.ENTITY_GENERIC_EXTINGUISH_FIRE));

        effects.sounds.clear();
        boss.setHealth(boss.getAttribute(Attribute.MAX_HEALTH).getValue() * 0.3);
        runtime.tick();

        assertEquals(2, brain.phase());
        assertTrue(effects.sounds.contains(Sound.ENTITY_GENERIC_EXTINGUISH_FIRE), "the third phase staggers too");
    }

    @Test
    void theRealFightOpensWithItsFirstSwingAfterTheOpeningPauseNotBefore() {
        BossBrain brain = runtime.get(spawn(Tier.NORMAL).getUniqueId()).orElseThrow();

        tickRuntime(PhasePlan.DEFAULT_OPENING_GAP_TICKS);
        assertTrue(brain.currentAttackId().isEmpty(), "players get the opening pause to read the boss");
        tickRuntime(2);

        assertEquals(Optional.of(CinderCleave.ID), brain.currentAttackId());
    }
}
