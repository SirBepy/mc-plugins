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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Tyrant's phase plans, and the engine moving a real Tyrant through them. */
class TyrantPlansTest extends TyrantKitTestBase {

    private static List<String> ids(PhasePlan plan, int phase) {
        return plan.phase(phase).pool().stream().map(e -> e.attack().id()).collect(Collectors.toList());
    }

    private static int weightOf(PhasePlan plan, int phase, String id) {
        return plan.phase(phase).pool().stream().filter(e -> e.attack().id().equals(id)).findFirst().orElseThrow().weight();
    }

    // --- the plans ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void everyTierHasThreePhasesAtTheSharedThresholdsEachWithAnAttackToPick(Tier tier) {
        PhasePlan plan = TyrantPlans.forTier(tier);

        assertEquals(3, plan.phaseCount());
        assertEquals(0, plan.phaseFor(1.0));
        assertEquals(1, plan.phaseFor(0.70), "70 percent opens the second phase");
        assertEquals(2, plan.phaseFor(0.35), "35 percent opens the third");
        for (int phase = 0; phase < plan.phaseCount(); phase++) {
            assertTrue(ids(plan, phase).contains(CinderCleave.ID), tier + " phase " + phase + " can swing a cleave");
            assertEquals(TyrantTuning.gapTicks(tier, phase), plan.phase(phase).gapTicks());
        }
    }

    @Test
    void eachTierHasItsOwnPoolsAndEachPhaseAddsToTheLast() {
        String cleave = CinderCleave.ID;
        String barrage = FlameBarrage.ID;
        String pillars = InfernalPillars.ID;
        String combo = CleaveStompCombo.ID;
        String summons = AshenSummons.ID;
        String overload = FurnaceOverload.ID;
        PhasePlan normal = TyrantPlans.forTier(Tier.NORMAL);
        PhasePlan heroic = TyrantPlans.forTier(Tier.HEROIC);
        PhasePlan mythic = TyrantPlans.forTier(Tier.MYTHIC);

        assertEquals(List.of(cleave, barrage), ids(normal, 0));
        assertEquals(List.of(cleave, barrage, pillars), ids(normal, 1));
        assertEquals(List.of(cleave, barrage, pillars, overload, summons), ids(normal, 2));

        assertEquals(List.of(cleave, barrage, summons), ids(heroic, 0));
        assertEquals(List.of(cleave, barrage, pillars, combo, summons), ids(heroic, 1));
        assertEquals(List.of(cleave, barrage, pillars, combo, overload, summons), ids(heroic, 2));

        assertEquals(ids(heroic, 0), ids(mythic, 0), "Mythic gets everything Heroic does");
        assertEquals(ids(heroic, 1), ids(mythic, 1));
        assertEquals(ids(heroic, 2), ids(mythic, 2));
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void noPhaseIsEmptyAndFurnaceOverloadIsOnlyEverInTheLastPhase(Tier tier) {
        PhasePlan plan = TyrantPlans.forTier(tier);

        for (int phase = 0; phase < plan.phaseCount(); phase++) {
            assertFalse(plan.phase(phase).pool().isEmpty(), tier + " phase " + phase);
            assertEquals(phase == 2, ids(plan, phase).contains(FurnaceOverload.ID), tier + " overload in phase " + phase);
            assertEquals(phase >= 1, ids(plan, phase).contains(InfernalPillars.ID), tier + " pillars from phase 1");
            assertEquals(phase >= 1 && tier != Tier.NORMAL, ids(plan, phase).contains(CleaveStompCombo.ID), tier + " combo");
            assertEquals(ids(plan, phase).size(), ids(plan, phase).stream().distinct().count(), "no attack twice in a pool");
        }
    }

    @Test
    void summonsComeFromHeroicOnInTheEarlyPhasesAndFromNormalInTheLastAndGetHeavierWithTheTier() {
        assertFalse(ids(TyrantPlans.forTier(Tier.NORMAL), 0).contains(AshenSummons.ID));
        assertFalse(ids(TyrantPlans.forTier(Tier.NORMAL), 1).contains(AshenSummons.ID));
        assertTrue(ids(TyrantPlans.forTier(Tier.HEROIC), 0).contains(AshenSummons.ID));
        assertEquals(1, weightOf(TyrantPlans.forTier(Tier.NORMAL), 2, AshenSummons.ID));
        assertEquals(2, weightOf(TyrantPlans.forTier(Tier.HEROIC), 2, AshenSummons.ID));
        assertEquals(3, weightOf(TyrantPlans.forTier(Tier.MYTHIC), 2, AshenSummons.ID));
        assertTrue(weightOf(TyrantPlans.forTier(Tier.MYTHIC), 2, AshenSummons.ID)
                > weightOf(TyrantPlans.forTier(Tier.MYTHIC), 0, AshenSummons.ID));
    }

    @Test
    void pillarsAndCombosWeighUpInTheLastPhase() {
        PhasePlan heroic = TyrantPlans.forTier(Tier.HEROIC);

        assertTrue(weightOf(heroic, 2, InfernalPillars.ID) > weightOf(heroic, 1, InfernalPillars.ID));
        assertTrue(weightOf(heroic, 2, CleaveStompCombo.ID) > weightOf(heroic, 1, CleaveStompCombo.ID));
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
    void everyAttacksWarningGetsShorterWithTheTier() {
        for (Tier from : new Tier[] {Tier.NORMAL, Tier.HEROIC}) {
            Tier to = from == Tier.NORMAL ? Tier.HEROIC : Tier.MYTHIC;
            assertTrue(TyrantTuning.cleaveWarnTicks(to) < TyrantTuning.cleaveWarnTicks(from));
            assertTrue(TyrantTuning.barrageWarnTicks(to) < TyrantTuning.barrageWarnTicks(from));
            assertTrue(TyrantTuning.pillarWarnTicks(to) < TyrantTuning.pillarWarnTicks(from));
            assertTrue(TyrantTuning.overloadWarnTicks(to) < TyrantTuning.overloadWarnTicks(from));
        }
    }

    // --- the engine running them ---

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
    void theRealFightOpensWithAnAttackOfItsFirstPhaseAfterTheOpeningPauseNotBefore() {
        BossBrain brain = runtime.get(spawn(Tier.NORMAL).getUniqueId()).orElseThrow();

        tickRuntime(PhasePlan.DEFAULT_OPENING_GAP_TICKS);
        assertTrue(brain.currentAttackId().isEmpty(), "players get the opening pause to read the boss");
        tickRuntime(2);

        assertTrue(ids(TyrantPlans.forTier(Tier.NORMAL), 0).contains(brain.currentAttackId().orElseThrow()));
    }

    @Test
    void theRealFightOfEachTierAndPhaseStartsOnlyAttacksOfThatPhaseAndEventuallyAllOfThem() throws ReflectiveOperationException {
        for (Tier tier : Tier.values()) {
            for (int phase = 0; phase < 3; phase++) {
                LivingEntity boss = spawn(tier);
                tough(alice);
                if (boss.getAttribute(Attribute.MAX_HEALTH) == null) {
                    MockAttributes.give(boss, Attribute.MAX_HEALTH, 100.0);
                }
                boss.setHealth(boss.getAttribute(Attribute.MAX_HEALTH).getValue() * new double[] {1.0, 0.5, 0.2}[phase]);
                BossBrain brain = runtime.get(boss.getUniqueId()).orElseThrow();

                Set<String> started = new HashSet<>();
                for (int tick = 0; tick < 6000; tick++) {
                    alice.setHealth(alice.getAttribute(Attribute.MAX_HEALTH).getValue());
                    runtime.tick();
                    brain.currentAttackId().ifPresent(started::add);
                }

                assertEquals(phase, brain.phase());
                assertEquals(new HashSet<>(ids(TyrantPlans.forTier(tier), phase)), started,
                        tier + " phase " + phase + " uses its whole pool and nothing else");
                clearWorld();
            }
        }
    }

    @Test
    void furnaceOverloadAndSummonsAreNeverStartedWithinTheirCooldowns() throws ReflectiveOperationException {
        LivingEntity boss = spawn(Tier.MYTHIC);
        tough(alice);
        if (boss.getAttribute(Attribute.MAX_HEALTH) == null) {
            MockAttributes.give(boss, Attribute.MAX_HEALTH, 100.0);
        }
        boss.setHealth(1.0);
        BossBrain brain = runtime.get(boss.getUniqueId()).orElseThrow();
        Map<String, List<Integer>> starts = new HashMap<>();
        String previous = null;
        for (int tick = 1; tick <= 8000; tick++) {
            alice.setHealth(alice.getAttribute(Attribute.MAX_HEALTH).getValue());
            runtime.tick();
            String now = brain.currentAttackId().orElse(null);
            if (now != null && !now.equals(previous)) {
                starts.computeIfAbsent(now, k -> new ArrayList<>()).add(tick);
            }
            previous = now;
        }

        assertTrue(starts.getOrDefault(FurnaceOverload.ID, List.of()).size() >= 2, starts.toString());
        assertTrue(starts.getOrDefault(AshenSummons.ID, List.of()).size() >= 2, starts.toString());
        for (Map.Entry<String, List<Integer>> entry : starts.entrySet()) {
            int cooldown = entry.getKey().equals(FurnaceOverload.ID) ? TyrantTuning.OVERLOAD_COOLDOWN_TICKS
                    : entry.getKey().equals(AshenSummons.ID) ? TyrantTuning.SUMMON_COOLDOWN_TICKS : 0;
            for (int i = 1; i < entry.getValue().size(); i++) {
                assertTrue(entry.getValue().get(i) - entry.getValue().get(i - 1) >= cooldown,
                        entry.getKey() + " restarted too soon: " + entry.getValue());
            }
        }
    }
}
