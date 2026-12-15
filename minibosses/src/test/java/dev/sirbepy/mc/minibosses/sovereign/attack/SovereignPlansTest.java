package dev.sirbepy.mc.minibosses.sovereign.attack;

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

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Sovereign's phase plans, and the engine moving a real Sovereign through them. */
class SovereignPlansTest extends SovereignKitTestBase {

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
        PhasePlan plan = SovereignPlans.forTier(tier);

        assertEquals(3, plan.phaseCount());
        assertEquals(0, plan.phaseFor(1.0));
        assertEquals(1, plan.phaseFor(0.70), "70 percent opens the second phase");
        assertEquals(2, plan.phaseFor(0.35), "35 percent opens the third");
        for (int phase = 0; phase < plan.phaseCount(); phase++) {
            assertTrue(ids(plan, phase).contains(VoidMark.ID), tier + " phase " + phase + " can throw a mark");
            assertEquals(SovereignTuning.gapTicks(tier, phase), plan.phase(phase).gapTicks());
        }
    }

    @Test
    void eachTierHasItsOwnPoolsPhaseByPhase() {
        String mark = VoidMark.ID;
        String collapse = RiftCollapse.ID;
        String combo = MarkCollapseCombo.ID;
        String well = GravityWell.ID;
        String decoys = FalseSovereigns.ID;
        String fracture = DimensionalFracture.ID;
        String shove = VoidShove.ID;
        PhasePlan normal = SovereignPlans.forTier(Tier.NORMAL);
        PhasePlan heroic = SovereignPlans.forTier(Tier.HEROIC);
        PhasePlan mythic = SovereignPlans.forTier(Tier.MYTHIC);

        assertEquals(List.of(mark, shove), ids(normal, 0), "Normal opens with the mark and the shove");
        assertEquals(List.of(mark, collapse, well, decoys, shove), ids(normal, 1));
        assertEquals(List.of(mark, collapse, well, decoys, fracture, shove), ids(normal, 2));

        assertEquals(List.of(mark, collapse, shove), ids(heroic, 0), "the rifts join from Heroic");
        assertEquals(List.of(mark, collapse, combo, well, decoys, shove), ids(heroic, 1));
        assertEquals(List.of(mark, collapse, combo, well, decoys, fracture, shove), ids(heroic, 2));

        for (int phase = 0; phase < 3; phase++) {
            assertEquals(ids(heroic, phase), ids(mythic, phase), "Mythic gets everything Heroic does, harder");
        }
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void theWellAndTheFalseSovereignsComeFromTheSecondPhaseAndTheFractureOnlyInTheThird(Tier tier) {
        PhasePlan plan = SovereignPlans.forTier(tier);

        assertFalse(ids(plan, 0).contains(GravityWell.ID) || ids(plan, 0).contains(FalseSovereigns.ID)
                || ids(plan, 0).contains(DimensionalFracture.ID), tier + ": the first phase has none of the three");
        assertTrue(ids(plan, 1).contains(GravityWell.ID) && ids(plan, 1).contains(FalseSovereigns.ID));
        assertFalse(ids(plan, 1).contains(DimensionalFracture.ID), tier + ": the fracture waits for the third phase");
        assertTrue(ids(plan, 2).containsAll(List.of(GravityWell.ID, FalseSovereigns.ID, DimensionalFracture.ID)));
        for (int phase = 0; phase < 3; phase++) {
            assertEquals(phase == 2 ? 1 : 0, ids(plan, phase).stream().filter(DimensionalFracture.ID::equals).count());
        }
    }

    @Test
    void theNewAttacksAreWeighedPerTierAndTheFalseSovereignsAreRareOnNormal() {
        for (Tier tier : Tier.values()) {
            PhasePlan plan = SovereignPlans.forTier(tier);
            assertEquals(SovereignTuning.wellWeight(tier), weightOf(plan, 1, GravityWell.ID));
            assertEquals(SovereignTuning.falseSovereignsWeight(tier), weightOf(plan, 1, FalseSovereigns.ID));
            assertEquals(SovereignTuning.fractureWeight(tier), weightOf(plan, 2, DimensionalFracture.ID));
        }
        PhasePlan normal = SovereignPlans.forTier(Tier.NORMAL);
        assertTrue(weightOf(normal, 1, FalseSovereigns.ID) < weightOf(normal, 1, GravityWell.ID), "low weight on Normal");
        assertTrue(weightOf(normal, 1, FalseSovereigns.ID) < weightOf(normal, 1, VoidMark.ID));
        assertTrue(SovereignTuning.fractureWeight(Tier.NORMAL) <= SovereignTuning.fractureWeight(Tier.HEROIC));
        assertTrue(SovereignTuning.falseSovereignsWeight(Tier.NORMAL) < SovereignTuning.falseSovereignsWeight(Tier.HEROIC));
    }

    @Test
    void theFractureHasACooldownAndTheFalseSovereignsOneToo() {
        assertEquals(SovereignTuning.FRACTURE_COOLDOWN_TICKS, new DimensionalFracture().cooldownTicks());
        assertEquals(SovereignTuning.FALSE_COOLDOWN_TICKS, new FalseSovereigns().cooldownTicks());
        assertTrue(SovereignTuning.FRACTURE_COOLDOWN_TICKS > 600, "a long cooldown, as Furnace Overload's");
        assertEquals(0, new GravityWell().cooldownTicks());
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void noPhaseIsEmptyAndNoAttackIsInAPoolTwice(Tier tier) {
        PhasePlan plan = SovereignPlans.forTier(tier);

        for (int phase = 0; phase < plan.phaseCount(); phase++) {
            assertFalse(plan.phase(phase).pool().isEmpty(), tier + " phase " + phase);
            assertEquals(ids(plan, phase).size(), ids(plan, phase).stream().distinct().count(), "no attack twice in a pool");
        }
    }

    @Test
    void theComboWeighsUpInTheLastPhase() {
        PhasePlan heroic = SovereignPlans.forTier(Tier.HEROIC);

        assertTrue(weightOf(heroic, 2, MarkCollapseCombo.ID) > weightOf(heroic, 1, MarkCollapseCombo.ID));
    }

    @Test
    void theBlowsComeFasterAsTheTierAndThePhaseRise() {
        for (Tier tier : Tier.values()) {
            for (int phase = 1; phase < 3; phase++) {
                assertTrue(SovereignTuning.gapTicks(tier, phase) < SovereignTuning.gapTicks(tier, phase - 1),
                        tier + " phase " + phase);
            }
        }
        for (int phase = 0; phase < 3; phase++) {
            assertTrue(SovereignTuning.gapTicks(Tier.HEROIC, phase) < SovereignTuning.gapTicks(Tier.NORMAL, phase));
            assertTrue(SovereignTuning.gapTicks(Tier.MYTHIC, phase) < SovereignTuning.gapTicks(Tier.HEROIC, phase));
        }
    }

    @Test
    void everyAttacksWarningGetsShorterWithTheTier() {
        for (Tier from : new Tier[] {Tier.NORMAL, Tier.HEROIC}) {
            Tier to = from == Tier.NORMAL ? Tier.HEROIC : Tier.MYTHIC;
            assertTrue(SovereignTuning.markFollowTicks(to) < SovereignTuning.markFollowTicks(from));
            assertTrue(SovereignTuning.markLockTicks(to) < SovereignTuning.markLockTicks(from));
            assertTrue(SovereignTuning.riftWarnTicks(to) < SovereignTuning.riftWarnTicks(from));
            assertTrue(SovereignTuning.wellWarnTicks(to) < SovereignTuning.wellWarnTicks(from));
            assertTrue(SovereignTuning.falseSplitTicks(to) < SovereignTuning.falseSplitTicks(from));
            assertTrue(SovereignTuning.fractureWarnTicks(to) < SovereignTuning.fractureWarnTicks(from));
            assertTrue(SovereignTuning.blinkGapTicks(to) < SovereignTuning.blinkGapTicks(from));
        }
    }

    @Test
    void theFinalBeatOfAMarkIsLongEnoughToWalkOutOfItAtEveryTier() {
        for (Tier tier : Tier.values()) {
            // A sprint covers about 0.28 blocks a tick: the beat must carry a fighter out of the circle.
            assertTrue(SovereignTuning.markLockTicks(tier) * 0.28 > SovereignTuning.MARK_RADIUS, tier.toString());
        }
    }

    // --- the engine running them ---

    @Test
    void eachPhaseChangeStaggersTheBodyWithAScream() throws ReflectiveOperationException {
        LivingEntity boss = spawn(Tier.NORMAL);
        if (boss.getAttribute(Attribute.MAX_HEALTH) == null) {
            MockAttributes.give(boss, Attribute.MAX_HEALTH, 130.0);
        }
        BossBrain brain = runtime.get(boss.getUniqueId()).orElseThrow();
        assertEquals(0, brain.phase());

        boss.setHealth(boss.getAttribute(Attribute.MAX_HEALTH).getValue() * 0.6);
        runtime.tick();

        assertEquals(1, brain.phase());
        assertEquals("stagger", body(boss).rig().pose());
        assertTrue(effects.sounds.contains(Sound.ENTITY_ENDERMAN_DEATH));

        effects.sounds.clear();
        boss.setHealth(boss.getAttribute(Attribute.MAX_HEALTH).getValue() * 0.3);
        runtime.tick();

        assertEquals(2, brain.phase());
        assertTrue(effects.sounds.contains(Sound.ENTITY_ENDERMAN_DEATH), "the third phase staggers too");
    }

    @Test
    void theRealFightOpensWithAnAttackOfItsFirstPhaseAfterTheOpeningPauseNotBefore() {
        BossBrain brain = runtime.get(spawn(Tier.NORMAL).getUniqueId()).orElseThrow();

        tickRuntime(PhasePlan.DEFAULT_OPENING_GAP_TICKS);
        assertTrue(brain.currentAttackId().isEmpty(), "players get the opening pause to read the boss");
        tickRuntime(2);

        assertTrue(ids(SovereignPlans.forTier(Tier.NORMAL), 0).contains(brain.currentAttackId().orElseThrow()));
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
                assertEquals(new HashSet<>(ids(SovereignPlans.forTier(tier), phase)), started,
                        tier + " phase " + phase + " uses its whole pool and nothing else");
                clearWorld();
                alice.teleport(at(0, 64, 5));
            }
        }
    }

    @Test
    void aLongFightNeverLeavesAFighterOverTheVoidOrOutsideTheAreaAndSpawnsNothingButDecoysWithinTheCap() throws ReflectiveOperationException {
        dig(-20, 20, -20, 20);
        floor(-9, 9, -9, 9);
        alice.teleport(at(7.5, 64, 7.5));
        LivingEntity boss = spawn(Tier.MYTHIC);
        MockAttributes.give(boss, Attribute.MAX_HEALTH, 100.0);
        boss.setHealth(20.0);
        tough(alice);
        int entities = ctx(boss).entities().count();
        int decoyEntities = SovereignTuning.decoyCap(Tier.MYTHIC) * (def.partsFor(Tier.MYTHIC).size() + 1);

        for (int tick = 0; tick < 6000; tick++) {
            alice.setHealth(alice.getAttribute(Attribute.MAX_HEALTH).getValue());
            runtime.tick();
            assertTrue(hasFloorUnder(alice.getLocation().getX(), alice.getLocation().getZ()), "tick " + tick + ": " + alice.getLocation());
            assertTrue(ctx(boss).area().contains(alice.getLocation()));
            assertTrue(ctx(boss).entities().count() <= entities + decoyEntities, "tick " + tick + ": nothing but capped decoys");
        }
    }
}
