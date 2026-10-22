package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.kit.RecordingEffects;
import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Gravity Well, run on its own against the real fight's context. The boss stands at the origin and Alice
 * 5 blocks in front of it; a well's centre is read off the ring drawn round its core, whose points are
 * evenly spaced so their mean is the centre.
 */
class GravityWellTest extends SovereignKitTestBase {

    private static final GravityWell WELL = new GravityWell();
    private static final double CORE_HIT = BASE * SovereignTuning.WELL_DAMAGE_MULTIPLE;
    /** Distance two points of one core ring can be apart, plus a margin: the grouping radius of {@link #coreCentres}. */
    private static final double SAME_WELL = 2 * SovereignTuning.WELL_CORE_RADIUS + 0.5;

    private static boolean isCore(RecordingEffects.Dust dust) {
        return dust.color().getRed() == 255 && dust.color().getGreen() == 90 && dust.color().getBlue() == 200;
    }

    /** The centres of the wells whose core ring was drawn since the last {@code effects.clear()}. */
    private List<double[]> coreCentres() {
        List<List<RecordingEffects.Dust>> groups = new ArrayList<>();
        for (RecordingEffects.Dust dust : effects.dust) {
            if (!isCore(dust)) {
                continue;
            }
            List<RecordingEffects.Dust> home = null;
            for (List<RecordingEffects.Dust> group : groups) {
                if (flat(dust.x(), dust.z(), group.get(0).x(), group.get(0).z()) <= SAME_WELL) {
                    home = group;
                    break;
                }
            }
            if (home == null) {
                home = new ArrayList<>();
                groups.add(home);
            }
            home.add(dust);
        }
        List<double[]> centres = new ArrayList<>();
        for (List<RecordingEffects.Dust> group : groups) {
            centres.add(new double[] {group.stream().mapToDouble(RecordingEffects.Dust::x).average().orElseThrow(),
                    group.stream().mapToDouble(RecordingEffects.Dust::z).average().orElseThrow()});
        }
        return centres;
    }

    /** Where the first well is now: its core ring as drawn over the next two ticks. */
    private double[] centreNow(RunningAttack well) {
        effects.clear();
        ticks(well, 2);
        return coreCentres().get(0);
    }

    /** The point {@code distance} from {@code centre} on the side of the middle of the area, where there is room to walk. */
    private Location beside(double[] centre, double distance) {
        double length = Math.hypot(centre[0], centre[1]);
        double ux = length < 0.1 ? 1 : -centre[0] / length;
        double uz = length < 0.1 ? 0 : -centre[1] / length;
        return at(centre[0] + ux * distance, 64, centre[1] + uz * distance);
    }

    private void standAt(PlayerMock player, double[] centre, double distance) {
        player.teleport(beside(centre, distance));
    }

    private static int warn(Tier tier) {
        return SovereignTuning.wellWarnTicks(tier);
    }

    private static int active(Tier tier) {
        return SovereignTuning.wellActiveTicks(tier);
    }

    // --- the warning and the pull ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void nothingPullsOrHurtsUntilTheWholeWarningHasRunThenTheFirstPullIsOneCappedStep(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack well = WELL.start(ctx(boss));
        double[] c = coreCentres().get(0);
        standAt(alice, c, 4.0);
        tough(alice);
        Location where = alice.getLocation();

        for (int tick = 1; tick <= warn(tier) + SovereignTuning.WELL_PULL_EVERY_TICKS - 1; tick++) {
            assertFalse(well.tick());
            assertEquals(where.getX(), alice.getLocation().getX(), 1e-9, tier + " tick " + tick);
            assertEquals(where.getZ(), alice.getLocation().getZ(), 1e-9);
            assertEquals(0.0, lost(alice), tier + " tick " + tick);
        }
        well.tick();

        assertEquals(SovereignTuning.wellPullStep(tier),
                flat(where.getX(), where.getZ(), alice.getLocation().getX(), alice.getLocation().getZ()), 1e-6,
                tier + ": the first pull is the tier's capped step");
        assertEquals(0.0, lost(alice), "and a fighter outside the core is not hurt");
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void theWellIsMarkedForTheWholeWarningWithAnInwardSpiralAndABrighterCoreRing(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack well = WELL.start(ctx(boss));

        for (int tick = 1; tick < warn(tier); tick++) {
            int dust = effects.dust.size();
            int motes = effects.particles.size();
            well.tick();
            if (tick % 2 == 0) {
                assertTrue(effects.dust.size() > dust, "the rings are drawn on tick " + tick);
                assertTrue(effects.particles.size() > motes, "and the spiral too");
            }
        }

        assertTrue(effects.drew(Particle.REVERSE_PORTAL), "the spiral runs inward");
        assertTrue(effects.dust.stream().anyMatch(d -> d.color().getRed() == 120 && d.color().getBlue() == 220), "the well is void violet");
        assertTrue(effects.dust.stream().anyMatch(GravityWellTest::isCore), "the core is a ring of its own colour");
        assertEquals("well", body(boss).rig().pose());
    }

    @Test
    void theSpiralMotesWindInsideTheWellAndMoveFromFrameToFrame() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack well = WELL.start(ctx(boss));
        double[] c = coreCentres().get(0);
        effects.clear();
        ticks(well, 2);
        List<double[]> first = spotsOf(Particle.REVERSE_PORTAL);
        effects.clear();
        ticks(well, 2);
        List<double[]> second = spotsOf(Particle.REVERSE_PORTAL);

        assertFalse(first.isEmpty());
        assertTrue(first.stream().allMatch(m -> flat(m[0], m[1], c[0], c[1]) <= SovereignTuning.WELL_RADIUS + 0.1),
                "every mote is inside the well");
        assertTrue(first.stream().anyMatch(m -> flat(m[0], m[1], c[0], c[1]) < SovereignTuning.WELL_RADIUS / 2)
                && first.stream().anyMatch(m -> flat(m[0], m[1], c[0], c[1]) > SovereignTuning.WELL_RADIUS / 2),
                "the arms run from the rim toward the centre");
        assertTrue(second.stream().noneMatch(m -> first.stream().anyMatch(f -> f[0] == m[0] && f[1] == m[1])),
                "the pattern slides: no mote repeats a spot");
    }

    // --- the pull is always escapable ---

    @Test
    void thePullIsAlwaysWellBelowTheSpeedOfWalking() {
        double walkPerTick = SovereignTuning.WALK_BLOCKS_PER_SECOND / 20.0;
        for (Tier tier : Tier.values()) {
            double pullPerTick = SovereignTuning.wellPullStep(tier) / SovereignTuning.WELL_PULL_EVERY_TICKS
                    + (SovereignTuning.wellDrifts(tier) ? SovereignTuning.WELL_DRIFT_PER_TICK : 0);
            assertTrue(pullPerTick < walkPerTick * 0.7, tier + ": the well gains " + pullPerTick + " a tick on a walker making " + walkPerTick);
        }
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void aFighterWalkingOutAtWalkingSpeedGetsClearOfTheWellBeforeItCloses(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack well = WELL.start(ctx(boss));
        double[] c = coreCentres().get(0);
        standAt(alice, c, 3.0);
        tough(alice);
        Location start = alice.getLocation();
        double ux = (start.getX() - c[0]) / 3.0;
        double uz = (start.getZ() - c[1]) / 3.0;
        ticks(well, warn(tier));
        double walkPerTick = SovereignTuning.WALK_BLOCKS_PER_SECOND / 20.0;

        int ticks = active(tier) - 3;
        for (int tick = 0; tick < ticks; tick++) {
            alice.teleport(at(alice.getLocation().getX() + ux * walkPerTick, 64, alice.getLocation().getZ() + uz * walkPerTick));
            well.tick();
        }
        double[] now = centreNow(well);

        assertTrue(flat(alice.getLocation().getX(), alice.getLocation().getZ(), now[0], now[1]) > SovereignTuning.WELL_RADIUS,
                tier + ": walked clear of the well");
    }

    @Test
    void aFighterAlreadyAtTheCentreIsLeftWhereTheyAreAndNeverCarriedPastIt() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack well = WELL.start(ctx(boss));
        double[] c = coreCentres().get(0);
        standAt(alice, c, 1.0);
        tough(alice);
        ticks(well, warn(Tier.NORMAL));

        ticks(well, SovereignTuning.WELL_PULL_EVERY_TICKS);
        double afterOne = flat(alice.getLocation().getX(), alice.getLocation().getZ(), c[0], c[1]);
        ticks(well, 3 * SovereignTuning.WELL_PULL_EVERY_TICKS);

        assertEquals(1.0 - SovereignTuning.wellPullStep(Tier.NORMAL), afterOne, 1e-6, "one capped step toward the centre");
        assertEquals(afterOne, flat(alice.getLocation().getX(), alice.getLocation().getZ(), c[0], c[1]), 1e-6,
                "close to the centre there is nothing left to pull");
    }

    @Test
    void thePullNeverLeavesTheAreaNorCarriesAnyoneAcrossAChasmOrOverTheVoid() {
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        RunningAttack well = WELL.start(ctx);
        double[] c = coreCentres().get(0);
        standAt(alice, c, 5.0);
        tough(alice);
        ticks(well, warn(Tier.NORMAL));
        // A chasm opens across the fighter's way to the centre once the pull has begun.
        Location from = alice.getLocation();
        int mx = (int) Math.floor((from.getX() + c[0]) / 2);
        int mz = (int) Math.floor((from.getZ() + c[1]) / 2);
        dig(mx - 1, mx + 1, mz - 1, mz + 1);

        for (int tick = 0; tick < active(Tier.NORMAL); tick++) {
            well.tick();
            assertTrue(ctx.area().contains(alice.getLocation()), "inside the area: " + alice.getLocation());
            assertTrue(hasFloorUnder(alice.getLocation().getX(), alice.getLocation().getZ()), "over floor: " + alice.getLocation());
        }
    }

    // --- the core ---

    @Test
    void onlyTheMarkedCoreRingHurtsAndEachTickCostsTheBossDamageScaledNotAFixedNumber() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack well = WELL.start(ctx(boss));
        double[] c = coreCentres().get(0);
        PlayerMock inCore = alice;
        PlayerMock inWell = player("Bob", 0, 64, 0);
        PlayerMock outside = player("Carol", 0, 64, 0);
        standAt(inCore, c, 1.0);
        standAt(inWell, c, 4.0);
        standAt(outside, c, 7.5);
        for (PlayerMock p : List.of(inCore, inWell, outside)) {
            tough(p);
        }

        ticks(well, warn(Tier.NORMAL) + SovereignTuning.WELL_DAMAGE_EVERY_TICKS - 1);
        assertEquals(0.0, lost(inCore), "the first tick of damage comes a whole interval after it opens");
        well.tick();

        assertEquals(CORE_HIT, lost(inCore), 1e-6, "the core hurts for a small share of the boss damage");
        assertEquals(0.0, lost(inWell), "inside the well but outside the core: pulled, not hurt");
        assertEquals(0.0, lost(outside), "outside the well: neither");
    }

    @Test
    void theCoreHurtsOnceEveryIntervalForAsLongAsTheWellIsOpen() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack well = WELL.start(ctx(boss));
        double[] c = coreCentres().get(0);
        standAt(alice, c, 0.0);
        tough(alice);

        run(well, 400);

        assertEquals(active(Tier.NORMAL) / SovereignTuning.WELL_DAMAGE_EVERY_TICKS * CORE_HIT, lost(alice), 1e-6);
    }

    @Test
    void theWellCannotBeJumped() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack well = WELL.start(ctx(boss));
        double[] c = coreCentres().get(0);
        standAt(alice, c, 0.0);
        tough(alice);
        airborne.add(alice.getUniqueId());

        run(well, 400);

        assertTrue(lost(alice) > 0, "the answer is to leave, not to leap");
    }

    // --- per tier ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void aWellOpensAndPullsOnTheWarningTimeOfItsTier(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack well = WELL.start(ctx(boss));
        double[] c = coreCentres().get(0);
        standAt(alice, c, 4.0);
        Location where = alice.getLocation();

        int pulled = runUntil(well, () -> flat(where.getX(), where.getZ(), alice.getLocation().getX(), alice.getLocation().getZ()) > 0,
                400);

        assertEquals(warn(tier) + SovereignTuning.WELL_PULL_EVERY_TICKS, pulled, tier + " warning");
        assertEquals(new int[] {56, 48, 40}[tier.ordinal()], warn(tier));
        assertTrue(warn(Tier.NORMAL) > warn(Tier.HEROIC) && warn(Tier.HEROIC) > warn(Tier.MYTHIC));
    }

    @Test
    void normalOpensOneWellHeroicTwoFarApartAndMythicOne() {
        for (Tier tier : Tier.values()) {
            LivingEntity boss = spawn(tier);
            WELL.start(ctx(boss));

            List<double[]> centres = coreCentres();

            assertEquals(SovereignTuning.wellCount(tier), centres.size(), tier + " wells");
            if (centres.size() == 2) {
                assertTrue(flat(centres.get(0)[0], centres.get(0)[1], centres.get(1)[0], centres.get(1)[1])
                        >= SovereignTuning.WELL_MIN_SPACING - 0.1, "no fighter stands in two wells");
            }
            clearWorld();
            alice.teleport(at(0, 64, 5));
        }
        assertEquals(1, SovereignTuning.wellCount(Tier.NORMAL));
        assertEquals(2, SovereignTuning.wellCount(Tier.HEROIC));
        assertEquals(1, SovereignTuning.wellCount(Tier.MYTHIC));
    }

    @Test
    void onlyMythicsWellDriftsTowardTheFighterFarthestFromIt() {
        for (Tier tier : Tier.values()) {
            LivingEntity boss = spawn(tier);
            RunningAttack well = WELL.start(ctx(boss));
            double[] c = coreCentres().get(0);
            standAt(alice, c, 9.5); // outside the well, so only the drift acts on the geometry
            tough(alice);
            ticks(well, warn(tier) + 30);

            double[] now = centreNow(well);

            double moved = flat(c[0], c[1], now[0], now[1]);
            if (SovereignTuning.wellDrifts(tier)) {
                assertEquals(SovereignTuning.WELL_DRIFT_PER_TICK * 32, moved, 0.05, tier + " drifts at its slow speed");
                assertTrue(flat(now[0], now[1], alice.getLocation().getX(), alice.getLocation().getZ())
                        < flat(c[0], c[1], alice.getLocation().getX(), alice.getLocation().getZ()), "toward her");
            } else {
                assertEquals(0.0, moved, 0.05, tier + " stays where it was marked");
            }
            clearWorld();
            alice.teleport(at(0, 64, 5));
        }
    }

    // --- Mythic's burst ---

    @Test
    void onlyMythicsWellThrowsFightersOutwardOnceAsItClosesByAtMostTheCap() {
        for (Tier tier : Tier.values()) {
            LivingEntity boss = spawn(tier);
            RunningAttack well = WELL.start(ctx(boss));
            double[] c = coreCentres().get(0);
            standAt(alice, c, 0.0);
            tough(alice);
            ticks(well, warn(tier) + active(tier) - 1);
            Location before = alice.getLocation();

            well.tick(); // the last tick of the well itself, before its recovery

            double moved = flat(before.getX(), before.getZ(), alice.getLocation().getX(), alice.getLocation().getZ());
            if (SovereignTuning.wellBursts(tier)) {
                assertEquals(SovereignTuning.PUSH_STEP_MAX, moved, 1e-6, tier + ": one capped step outward");
            } else {
                assertEquals(0.0, moved, 1e-9, tier + " lets go without a burst");
            }
            clearWorld();
            alice.teleport(at(0, 64, 5));
        }
    }

    @Test
    void theBurstWarnsWithAPaleRingBeforeItAndNoOtherTierDrawsIt() {
        for (Tier tier : new Tier[] {Tier.HEROIC, Tier.MYTHIC}) {
            LivingEntity boss = spawn(tier);
            RunningAttack well = WELL.start(ctx(boss));
            double[] c = coreCentres().get(0);
            standAt(alice, c, 0.0);
            tough(alice);
            ticks(well, warn(tier) + active(tier) - SovereignTuning.WELL_BURST_WARN_TICKS - 2);
            boolean early = effects.dust.stream().anyMatch(d -> d.color().getRed() == 235 && d.color().getGreen() == 220);
            effects.clear();

            ticks(well, SovereignTuning.WELL_BURST_WARN_TICKS);

            boolean warned = effects.dust.stream().anyMatch(d -> d.color().getRed() == 235 && d.color().getGreen() == 220);
            assertFalse(early, tier + ": nothing pale before the last stretch");
            assertEquals(tier == Tier.MYTHIC, warned, tier + " pale ring in the last stretch");
            clearWorld();
            alice.teleport(at(0, 64, 5));
        }
    }

    @Test
    void theBurstIsHalvedOrSkippedRatherThanThrowingAFighterOffTheFloor() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        RunningAttack well = WELL.start(ctx(boss));
        double[] c = coreCentres().get(0);
        standAt(alice, c, 0.0);
        tough(alice);
        ticks(well, warn(Tier.MYTHIC) + active(Tier.MYTHIC) - 1);
        // The ground ends one block beyond where she stands, in the direction a push from the exact centre takes her (+X).
        int edge = (int) Math.floor(alice.getLocation().getX()) + 2;
        dig(edge, 20, -20, 20);

        well.tick();

        assertTrue(hasFloorUnder(alice.getLocation().getX(), alice.getLocation().getZ()), "still on the floor: " + alice.getLocation());
        assertTrue(ctx(boss).area().contains(alice.getLocation()));
    }

    // --- what it leaves ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void aClosedWellLeavesAShortHarmlessPitPerWellThatEndsOnItsOwn(Tier tier) {
        LivingEntity boss = spawn(tier);
        FightContext ctx = ctx(boss);
        RunningAttack well = WELL.start(ctx);
        double[] c = coreCentres().get(0);
        standAt(alice, c, 0.0);
        tough(alice);
        run(well, 600);
        VoidPatches pits = VoidPatches.of(ctx);
        double health = alice.getHealth();
        assertEquals(SovereignTuning.wellCount(tier), pits.count());
        effects.clear();

        for (int tick = 0; tick < SovereignTuning.WELL_PIT_TICKS - 1; tick++) {
            pits.tick();
        }

        assertTrue(pits.count() >= 1, "still there almost until its time");
        assertTrue(effects.drew(Particle.REVERSE_PORTAL), "drawn while it lingers");
        assertEquals(health, alice.getHealth(), "and it hurts no one standing in it");
        pits.tick();
        pits.tick();
        assertEquals(0, pits.count(), "gone on its own");
    }

    // --- the body, cleanup, the world ---

    @Test
    void theBodyIsHeldThroughTheWholeAttackAndLetGoWhenItIsDone() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack well = WELL.start(ctx(boss));
        assertTrue(isHeld(boss));

        int ticks = run(well, 600);

        assertEquals(warn(Tier.NORMAL) + active(Tier.NORMAL) + SovereignTuning.WELL_RECOVERY_TICKS, ticks);
        assertFalse(isHeld(boss));
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void cancellingWhileItPullsStopsThePullAndLeavesNoPitNoBurstAndNoEntity(Tier tier) {
        LivingEntity boss = spawn(tier);
        FightContext ctx = ctx(boss);
        int entities = ctx.entities().count();
        RunningAttack well = WELL.start(ctx);
        double[] c = coreCentres().get(0);
        standAt(alice, c, 3.0);
        tough(alice);
        ticks(well, warn(tier) + 20);

        well.cancel();
        Location where = alice.getLocation();
        ticks(well, 600);

        assertEquals(where.getX(), alice.getLocation().getX(), 1e-9, tier + ": nothing pulls after the cancel");
        assertEquals(entities, ctx.entities().count());
        assertEquals(0, VoidPatches.of(ctx).count());
        assertFalse(isHeld(boss));
    }

    @Test
    void withNoFloorAtAllNothingIsMarkedAndNothingHappens() {
        dig(-20, 20, -20, 20);
        LivingEntity boss = fight.spawn(at(0, 64, 0), Tier.HEROIC).orElseThrow();
        RunningAttack well = WELL.start(ctx(boss));

        run(well, 600);

        assertTrue(coreCentres().isEmpty());
        assertEquals(20.0, alice.getHealth());
        assertEquals(0, VoidPatches.of(ctx(boss)).count());
    }

    @Test
    void theFightEndingClearsThePits() {
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        run(WELL.start(ctx), 600);
        VoidPatches pits = VoidPatches.of(ctx);
        assertTrue(pits.count() >= 1);

        runtime.end(boss.getUniqueId(), "test");

        assertEquals(0, pits.count());
    }

    @Test
    void theWellsAreParticlesNothingIsSpawnedPlacedOrDrawnOutsideTheArea() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        FightContext ctx = ctx(boss);
        place(boss, at(10, 64, 0));
        alice.teleport(at(12, 64, 4));
        tough(alice);
        int entities = world.getEntities().size();
        RunningAttack well = WELL.start(ctx);

        for (int tick = 0; tick < 600; tick++) {
            well.tick();
            assertEquals(entities, world.getEntities().size(), "the attack spawns nothing (tick " + tick + ")");
        }

        assertFalse(effects.dust.isEmpty());
        for (var dust : effects.dust) {
            assertTrue(ctx.area().contains(at(dust.x(), dust.y(), dust.z())), "dust outside the area: " + dust);
        }
        for (var mote : effects.particles) {
            assertTrue(ctx.area().contains(at(mote.x(), mote.y(), mote.z())), "particle outside the area: " + mote);
        }
        for (int x = -12; x <= 12; x += 4) {
            for (int z = -12; z <= 12; z += 4) {
                assertEquals(Material.AIR, world.getBlockAt(x, 64, z).getType(), "no block placed at " + x + "," + z);
            }
        }
    }

    @Test
    void onAPlatformWithExposedEdgesNoWellIsMarkedOverTheVoidAndNoOneIsMovedOffIt() {
        dig(-20, 20, -20, 20);
        floor(-6, 6, -6, 6);
        alice.teleport(at(5.5, 64, 0.5));
        tough(alice);
        for (Tier tier : Tier.values()) {
            LivingEntity boss = fight.spawn(at(0, 64, 0), tier).orElseThrow();
            RunningAttack well = WELL.start(ctx(boss));
            for (double[] c : coreCentres()) {
                assertTrue(hasFloorUnder(c[0], c[1]), tier + ": well over the void at " + c[0] + "," + c[1]);
            }

            for (int tick = 0; tick < 600; tick++) {
                well.tick();
                assertTrue(hasFloorUnder(alice.getLocation().getX(), alice.getLocation().getZ()),
                        tier + " tick " + tick + ": " + alice.getLocation());
            }
            clearWorld();
            alice.teleport(at(5.5, 64, 0.5));
        }
    }
}
