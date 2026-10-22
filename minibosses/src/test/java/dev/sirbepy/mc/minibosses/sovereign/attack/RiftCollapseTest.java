package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.kit.MockAttributes;
import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rift Collapse, run on its own against the real fight's context. */
class RiftCollapseTest extends SovereignKitTestBase {

    private static final double HIT = BASE * SovereignTuning.RIFT_DAMAGE_MULTIPLE;
    /** Past the last line rift being marked (two steps of five ticks), so every first-wave and line centre has been drawn. */
    private static final int ALL_MARKED = 24;

    /** The rift centres drawn so far: the swirl over each unlanded rift is the only {@code REVERSE_PORTAL} before a collapse. */
    private List<double[]> centres() {
        return spotsOf(Particle.REVERSE_PORTAL);
    }

    /** The point inside the area farthest from every centre, so a fighter standing there is in no rift. */
    private Location clearGround(List<double[]> centres) {
        Location best = at(0, 64, 0);
        double bestGap = -1;
        for (int x = -14; x <= 14; x++) {
            for (int z = -14; z <= 14; z++) {
                double gap = Double.MAX_VALUE;
                for (double[] c : centres) {
                    gap = Math.min(gap, flat(x + 0.5, z + 0.5, c[0], c[1]));
                }
                if (gap > bestGap) {
                    bestGap = gap;
                    best = at(x + 0.5, 64, z + 0.5);
                }
            }
        }
        return best;
    }

    private static Location towardTheMiddle(double[] centre, double distance) {
        double length = Math.hypot(centre[0], centre[1]);
        double ux = length < 0.1 ? 1 : -centre[0] / length;
        double uz = length < 0.1 ? 0 : -centre[1] / length;
        return new Location(null, centre[0] + ux * distance, 64, centre[1] + uz * distance);
    }

    private void standAt(PlayerMock player, double[] centre, double distance) {
        Location l = towardTheMiddle(centre, distance);
        player.teleport(at(l.getX(), 64, l.getZ()));
    }

    // --- the warning and the collapse ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void nothingHurtsOrMovesAnyoneUntilTheWholeWarningHasRunThenTheRiftCollapsesOnTheTick(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack rift = COLLAPSE.start(ctx(boss));
        ticks(rift, 4);
        double[] centre = centres().get(0);
        standAt(alice, centre, 1.0);
        Location where = alice.getLocation();

        tough(alice);

        int landed = runUntil(rift, () -> lost(alice) > 0, 300);

        assertEquals(SovereignTuning.riftWarnTicks(tier) - 4, landed, tier + " lands when the arms have been up for the whole warning");
        // A line rift can overlap the first-wave rift she stands in, and each hurts once.
        assertEquals(0.0, lost(alice) % HIT, 1e-6);
        assertTrue(lost(alice) >= HIT - 1e-6);
        assertTrue(flat(where.getX(), where.getZ(), centre[0], centre[1]) > 0.9);
    }

    @Test
    void theArmsStayRaisedForTheWholeWarningThenSlamDown() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack rift = COLLAPSE.start(ctx(boss));
        assertEquals("collapse_windup", body(boss).rig().pose());

        ticks(rift, SovereignTuning.riftWarnTicks(Tier.NORMAL) - 1);
        assertEquals("collapse_windup", body(boss).rig().pose(), "up until the last tick of the warning");
        rift.tick();

        assertEquals("collapse_hit", body(boss).rig().pose());
        assertTrue(effects.sounds.contains(Sound.ENTITY_GENERIC_EXPLODE));
    }

    @Test
    void everyRiftIsDrawnInVoidVioletForTheWholeWarning() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack rift = COLLAPSE.start(ctx(boss));

        for (int tick = 1; tick < SovereignTuning.riftWarnTicks(Tier.NORMAL); tick++) {
            int before = effects.dust.size();
            rift.tick();
            if (tick % 2 == 0) {
                assertTrue(effects.dust.size() > before, "a frame is drawn on tick " + tick);
            }
        }
        assertTrue(effects.dust.stream().anyMatch(d -> d.color().getRed() == 110 && d.color().getBlue() == 190),
                "the rift circles are void violet");
    }

    // --- the pull ---

    @Test
    void aFighterInARiftIsDraggedTowardItsCentreByAtMostTheCapAndNeverPastIt() {
        tough(alice);
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack rift = COLLAPSE.start(ctx(boss));
        ticks(rift, 4);
        double[] c = centres().get(0);

        standAt(alice, c, 3.2);
        run(rift, 300);
        assertEquals(3.2 - SovereignTuning.PULL_STEP_MAX, flat(alice.getLocation().getX(), alice.getLocation().getZ(), c[0], c[1]), 1e-6,
                "the full capped step");
        assertEquals(HIT, lost(alice), 1e-6);

        clearWorld();
        LivingEntity second = spawn(Tier.NORMAL);
        alice.teleport(at(0, 64, 5));
        effects.clear();
        RunningAttack again = COLLAPSE.start(ctx(second));
        ticks(again, 4);
        double[] c2 = centres().get(0);
        standAt(alice, c2, 1.5);
        run(again, 300);
        assertEquals(0.0, flat(alice.getLocation().getX(), alice.getLocation().getZ(), c2[0], c2[1]), 1e-6,
                "closer than a step: the centre, not past it");
    }

    @Test
    void theStepIsTakenAlongTheFloorAndTheFighterStaysAtTheirHeightOnTheGround() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack rift = COLLAPSE.start(ctx(boss));
        ticks(rift, 4);
        standAt(alice, centres().get(0), 3.0);

        run(rift, 300);

        assertEquals(64.0, alice.getLocation().getY(), 1e-6);
    }

    @Test
    void aFighterOutsideEveryRiftIsNeitherHurtNorMoved() {
        LivingEntity boss = spawn(Tier.HEROIC); // Mythic's second wave is aimed at the fighters, so it is tested apart
        RunningAttack rift = COLLAPSE.start(ctx(boss));
        ticks(rift, ALL_MARKED);
        Location safe = clearGround(centres());
        alice.teleport(safe);

        run(rift, 400);

        assertEquals(20.0, alice.getHealth());
        assertEquals(safe.getX(), alice.getLocation().getX(), 1e-9);
        assertEquals(safe.getZ(), alice.getLocation().getZ(), 1e-9);
    }

    @Test
    void theCollapseIsTheBossDamageScaledNotAFixedNumber() throws ReflectiveOperationException {
        LivingEntity boss = spawn(Tier.NORMAL);
        MockAttributes.give(boss, Attribute.ATTACK_DAMAGE, 16.0);
        RunningAttack rift = COLLAPSE.start(ctx(boss));
        ticks(rift, 4);
        standAt(alice, centres().get(0), 1.0);

        run(rift, 300);

        assertEquals(20.0 - 16.0 * SovereignTuning.RIFT_DAMAGE_MULTIPLE, alice.getHealth(), 1e-6);
    }

    // --- where the rifts go ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void everyRiftIsOnGroundInsideTheAreaAndApartFromTheOthers(Tier tier) {
        for (double[] corner : new double[][] {{-10, -10}, {10, -10}, {-10, 10}, {10, 10}}) {
            player("P" + corner[0] + corner[1], corner[0], 64, corner[1]);
        }
        LivingEntity boss = spawn(tier);
        FightContext ctx = ctx(boss);
        RunningAttack rift = COLLAPSE.start(ctx);
        ticks(rift, ALL_MARKED);

        List<double[]> found = centres();

        assertFalse(found.isEmpty());
        int cap = SovereignTuning.riftCount(tier) + SovereignTuning.lineRifts(tier);
        assertTrue(found.size() <= cap, tier + ": " + found.size() + " rifts, the most it marks is " + cap);
        for (double[] c : found) {
            assertTrue(ctx.area().contains(at(c[0], 64, c[1])), "inside the area");
            assertTrue(hasFloorUnder(c[0], c[1]), "over floor");
        }
    }

    @Test
    void heroicAndMythicMarkMoreRiftsThanNormal() {
        for (double[] corner : new double[][] {{-10, -10}, {10, -10}, {-10, 10}, {10, 10}}) {
            player("P" + corner[0] + corner[1], corner[0], 64, corner[1]);
        }
        int[] counts = new int[3];
        for (Tier tier : Tier.values()) {
            LivingEntity boss = spawn(tier);
            RunningAttack rift = COLLAPSE.start(ctx(boss));
            ticks(rift, ALL_MARKED);
            counts[tier.ordinal()] = centres().size();
            clearWorld();
        }

        assertTrue(counts[0] <= SovereignTuning.riftCount(Tier.NORMAL), "Normal marks few: " + counts[0]);
        assertTrue(counts[1] > counts[0], "Heroic marks more than Normal: " + List.of(counts[0], counts[1], counts[2]));
        assertTrue(counts[2] >= counts[1], "and Mythic at least as many as Heroic");
    }

    @Test
    void theHeroicLineRunsStraightOutFromTheBossAtItsSpacingUntilTheAreaEnds() {
        LivingEntity boss = spawn(Tier.HEROIC); // Alice is dead ahead, so the heading is +Z
        RunningAttack rift = COLLAPSE.start(ctx(boss));
        ticks(rift, ALL_MARKED);

        List<double[]> onTheLine = centres().stream().filter(c -> Math.abs(c[0]) < 1e-6).toList();

        assertTrue(onTheLine.stream().anyMatch(c -> Math.abs(c[1] - SovereignTuning.LINE_FIRST_DISTANCE) < 1e-6));
        assertTrue(onTheLine.stream().anyMatch(c -> Math.abs(c[1] - (SovereignTuning.LINE_FIRST_DISTANCE
                + SovereignTuning.LINE_SPACING)) < 1e-6));
        assertTrue(onTheLine.stream().allMatch(c -> c[1] < 15.0), "none past the 15 block edge");
    }

    @Test
    void lineRiftsAreMarkedOneAfterAnotherSoTheLineRunsOutward() {
        LivingEntity boss = spawn(Tier.HEROIC);
        RunningAttack rift = COLLAPSE.start(ctx(boss));
        double third = SovereignTuning.LINE_FIRST_DISTANCE + 2 * SovereignTuning.LINE_SPACING;

        ticks(rift, 2 * SovereignTuning.LINE_STEP_TICKS - 1);
        boolean early = centres().stream().anyMatch(c -> Math.abs(c[0]) < 1e-6 && Math.abs(c[1] - third) < 1e-6);
        ticks(rift, 2 * SovereignTuning.LINE_STEP_TICKS + 4);
        boolean later = centres().stream().anyMatch(c -> Math.abs(c[0]) < 1e-6 && Math.abs(c[1] - third) < 1e-6);

        assertFalse(early, "the third rift is not marked until the second step");
        assertTrue(later);
    }

    // --- Mythic's second wave and the pits ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void onlyMythicMarksAFreshRiftUnderTheFightersAsTheFirstCollapses(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack rift = COLLAPSE.start(ctx(boss));
        ticks(rift, ALL_MARKED);
        List<double[]> marked = centres();
        // Far from every first-wave and line rift, so only a rift marked afterwards can find her there.
        Location spot = clearGround(marked);
        alice.teleport(spot);
        int warn = SovereignTuning.riftWarnTicks(tier);
        ticks(rift, warn - ALL_MARKED);
        assertEquals(20.0, alice.getHealth(), "the first wave and the line have collapsed around her");

        int landed = runUntil(rift, () -> alice.getHealth() < 20.0, 200);

        if (tier == Tier.MYTHIC) {
            assertEquals(SovereignTuning.WAVE_WARN_TICKS, landed, "warned for its whole time, starting as the first wave collapses");
            assertEquals(20.0 - HIT, alice.getHealth(), 1e-6);
        } else {
            assertEquals(-1, landed, tier + " has no second wave");
        }
    }

    @Test
    void aCollapsedRiftLingersAsAHarmlessPitThatEndsOnItsOwn() {
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        RunningAttack rift = COLLAPSE.start(ctx);
        ticks(rift, 4);
        double[] c = centres().get(0);
        standAt(alice, c, 0.0);
        run(rift, 300);
        VoidPatches pits = VoidPatches.of(ctx);
        double afterCollapse = alice.getHealth();
        assertTrue(pits.count() >= 1);
        effects.clear();

        for (int tick = 0; tick < SovereignTuning.RIFT_PIT_TICKS - 1; tick++) {
            pits.tick();
        }

        assertTrue(pits.count() >= 1, "still there almost until its time");
        assertTrue(effects.drew(Particle.REVERSE_PORTAL), "drawn while it lingers");
        assertEquals(afterCollapse, alice.getHealth(), "and it hurts no one standing in it");
        pits.tick();
        pits.tick();
        assertEquals(0, pits.count(), "gone on its own");
    }

    // --- never over the void ---

    @Test
    void onAPlatformWithExposedEdgesNoRiftIsEverMarkedOverTheVoidAndNoOneIsDraggedOffIt() {
        dig(-20, 20, -20, 20);
        floor(-6, 6, -6, 6);
        alice.teleport(at(5.5, 64, 0.5));
        tough(alice);
        for (Tier tier : Tier.values()) {
            LivingEntity boss = fight.spawn(at(0, 64, 0), tier).orElseThrow();
            FightContext ctx = ctx(boss);
            RunningAttack rift = COLLAPSE.start(ctx);
            ticks(rift, 4);
            for (double[] c : centres()) {
                assertTrue(hasFloorUnder(c[0], c[1]), tier + ": rift over the void at " + c[0] + "," + c[1]);
            }
            // Three blocks from the first rift, kept on the platform, which ends at 7: a pull is about the edge, not the start.
            standAt(alice, centres().get(0), 3.0);
            alice.teleport(at(Math.clamp(alice.getLocation().getX(), -6.0, 6.0), 64, Math.clamp(alice.getLocation().getZ(), -6.0, 6.0)));

            run(rift, 400);

            assertTrue(hasFloorUnder(alice.getLocation().getX(), alice.getLocation().getZ()), tier + ": still over floor");
            clearWorld();
        }
    }

    @Test
    void withNoFloorAtAllNothingIsMarked() {
        dig(-20, 20, -20, 20);
        LivingEntity boss = fight.spawn(at(0, 64, 0), Tier.HEROIC).orElseThrow();
        RunningAttack rift = COLLAPSE.start(ctx(boss));

        ticks(rift, ALL_MARKED);
        run(rift, 400);

        assertTrue(centres().isEmpty());
        assertEquals(20.0, alice.getHealth());
    }

    // --- the body, cleanup ---

    @Test
    void theBodyIsHeldThroughTheWholeAttackAndLetGoWhenItIsDone() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack rift = COLLAPSE.start(ctx(boss));
        assertTrue(isHeld(boss));

        int ticks = run(rift, 400);

        assertTrue(ticks > SovereignTuning.riftWarnTicks(Tier.NORMAL), "the recovery is part of the attack");
        assertFalse(isHeld(boss));
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void cancellingWhileTheRiftsWarnStopsEverythingAndLeavesNothingBehind(Tier tier) {
        LivingEntity boss = spawn(tier);
        FightContext ctx = ctx(boss);
        int entities = ctx.entities().count();
        RunningAttack rift = COLLAPSE.start(ctx);
        ticks(rift, 4);
        standAt(alice, centres().get(0), 1.0);
        ticks(rift, 10);

        rift.cancel();
        ticks(rift, 400);

        assertEquals(20.0, alice.getHealth(), tier + ": a cancelled warning lands nothing");
        assertEquals(entities, ctx.entities().count(), "the attack spawns no entities");
        assertEquals(0, VoidPatches.of(ctx).count());
        assertFalse(isHeld(boss));
    }

    @Test
    void theFightEndingClearsThePits() {
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        run(COLLAPSE.start(ctx), 400);
        VoidPatches pits = VoidPatches.of(ctx);
        assertTrue(pits.count() >= 1);

        runtime.end(boss.getUniqueId(), "test");

        assertEquals(0, pits.count());
        assertEquals(0, world.getEntitiesByClass(org.bukkit.entity.ItemDisplay.class).size());
    }
}
