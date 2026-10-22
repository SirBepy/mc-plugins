package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.FightEntities;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.kit.RecordingEffects;
import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Dimensional Fracture, run on its own against the real fight's context. The boss stands at the origin;
 * the safe pockets are read off the mist of end rods drawn over each of them and the cracks off the dust
 * of their own colour.
 */
class DimensionalFractureTest extends SovereignKitTestBase {

    private static final DimensionalFracture FRACTURE = new DimensionalFracture();
    /** Ticks until the first frame of mist and cracks has been drawn. */
    private static final int MIST = 4;

    private record Spot(double x, double z) {
    }

    private static int warn(Tier tier) {
        return SovereignTuning.fractureWarnTicks(tier);
    }

    private static double hit(Tier tier) {
        return BASE * SovereignTuning.fractureDamageMultiple(tier);
    }

    /** The centres of the pockets whose mist has been drawn since the last {@code effects.clear()}. */
    private Set<Spot> pockets() {
        Set<Spot> spots = new LinkedHashSet<>();
        for (RecordingEffects.Mote mote : motes(Particle.END_ROD)) {
            spots.add(new Spot(mote.x(), mote.z()));
        }
        return spots;
    }

    private static boolean inPocket(Set<Spot> pockets, double x, double z, double margin) {
        return pockets.stream().anyMatch(p -> Math.hypot(p.x() - x, p.z() - z) <= SovereignTuning.FRACTURE_POCKET_RADIUS + margin);
    }

    /** A spot inside the shockwave's reach and clear of every pocket. */
    private static Spot exposed(Set<Spot> pockets) {
        for (double distance = 5; distance <= 12; distance += 1.5) {
            for (int degrees = 0; degrees < 360; degrees += 15) {
                double x = Math.cos(Math.toRadians(degrees)) * distance;
                double z = Math.sin(Math.toRadians(degrees)) * distance;
                if (!inPocket(pockets, x, z, 0.5)) {
                    return new Spot(x, z);
                }
            }
        }
        throw new AssertionError("no exposed ground left among " + pockets);
    }

    private static boolean isCrack(RecordingEffects.Dust dust) {
        return dust.color().getRed() == 150 && dust.color().getGreen() == 60 && dust.color().getBlue() == 230;
    }

    private static boolean isWave(RecordingEffects.Dust dust) {
        return dust.color().getRed() == 235 && dust.color().getGreen() == 215 && dust.color().getBlue() == 255;
    }

    private int shocks() {
        return (int) effects.sounds.stream().filter(s -> s == Sound.BLOCK_END_PORTAL_SPAWN).count();
    }

    // --- the shockwave ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void nothingHurtsBeforeTheWarningEndsThenAFighterOutsideEveryPocketIsHurtForTheTiersShareOfTheBossDamage(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack fracture = FRACTURE.start(ctx(boss));
        assertEquals("fracture_windup", body(boss).rig().pose(), "the arms go up as the cast starts");
        run(fracture, MIST);
        Spot spot = exposed(pockets());
        alice.teleport(at(spot.x(), 64, spot.z()));
        tough(alice);

        for (int tick = MIST + 1; tick < warn(tier); tick++) {
            assertFalse(fracture.tick());
            assertEquals(0.0, lost(alice), "nothing lands before the warning is over (tick " + tick + ")");
        }
        assertEquals(0, shocks());
        fracture.tick();

        assertEquals(hit(tier), lost(alice), 1e-6, tier + " damage");
        assertEquals(1, shocks());
        assertEquals("fracture_hit", body(boss).rig().pose());
    }

    @Test
    void aPocketAndEverythingBeyondTheShockwaveAreSafeAndTheRestOfTheFloorIsNot() {
        LivingEntity boss = spawn(Tier.NORMAL);
        place(boss, at(-12, 64, 0));
        PlayerMock bob = player("Bob", 0, 64, 0);
        PlayerMock carol = player("Carol", 13.0, 64, 0);   // 25 blocks from the boss: past the 24 block reach, inside the area
        PlayerMock dave = player("Dave", 0, 64, 0);
        alice.teleport(at(-8, 64, 4));
        RunningAttack fracture = FRACTURE.start(ctx(boss));
        run(fracture, MIST);
        Set<Spot> pockets = pockets();
        Spot safe = pockets.iterator().next();
        Spot bare = exposed(pockets);
        alice.teleport(at(safe.x(), 64, safe.z()));
        bob.teleport(at(-12 + bare.x(), 64, bare.z()));
        dave.teleport(at(safe.x() + SovereignTuning.FRACTURE_POCKET_RADIUS - 0.2, 64, safe.z()));
        for (PlayerMock p : List.of(alice, bob, carol, dave)) {
            tough(p);
        }

        run(fracture, warn(Tier.NORMAL));

        assertEquals(0.0, lost(alice), "standing in the middle of a pocket");
        assertEquals(0.0, lost(carol), "standing beyond the shockwave's reach");
        assertEquals(hit(Tier.NORMAL), lost(bob), 1e-6, "standing in the open");
        assertEquals(0.0, lost(dave), "a hair inside the edge of a pocket is still inside it");
    }

    @Test
    void theShockwaveCannotBeJumped() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack fracture = FRACTURE.start(ctx(boss));
        run(fracture, MIST);
        Spot spot = exposed(pockets());
        alice.teleport(at(spot.x(), 64, spot.z()));
        tough(alice);
        airborne.add(alice.getUniqueId());

        run(fracture, 400);

        assertEquals(hit(Tier.NORMAL), lost(alice), 1e-6, "the answer is where you stand, not a jump");
    }

    @Test
    void theDamageIsTheBossDamageScaledNotAFixedNumber() throws ReflectiveOperationException {
        LivingEntity boss = spawn(Tier.NORMAL);
        dev.sirbepy.mc.minibosses.kit.MockAttributes.give(boss, org.bukkit.attribute.Attribute.ATTACK_DAMAGE, 30.0);
        RunningAttack fracture = FRACTURE.start(ctx(boss));
        run(fracture, MIST);
        Spot spot = exposed(pockets());
        alice.teleport(at(spot.x(), 64, spot.z()));
        tough(alice);

        run(fracture, 400);

        assertEquals(30.0 * SovereignTuning.fractureDamageMultiple(Tier.NORMAL), lost(alice), 1e-6);
    }

    @Test
    void nobodyIsEverMovedByTheFracture() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        PlayerMock bob = player("Bob", -7, 64, 3);
        RunningAttack fracture = FRACTURE.start(ctx(boss));
        List<Location> before = List.of(alice.getLocation(), bob.getLocation());
        tough(alice);
        tough(bob);

        for (int tick = 0; tick < 600; tick++) {
            fracture.tick();
            assertEquals(before.get(0).getX(), alice.getLocation().getX(), 1e-9);
            assertEquals(before.get(1).getZ(), bob.getLocation().getZ(), 1e-9);
            assertEquals(0.0, alice.getVelocity().lengthSquared(), 1e-9, "no knockback either");
        }
    }

    // --- the safe pockets ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void everyFighterCanWalkToAPocketInTheTimeTheWarningGives(Tier tier) {
        LivingEntity boss = spawn(tier);
        List<PlayerMock> everyone = List.of(alice, player("Bob", -9, 64, -4), player("Carol", 7, 64, -8), player("Dave", 9, 64, 3),
                player("Erin", -12, 64, 11), player("Finn", 13, 64, -13));
        RunningAttack fracture = FRACTURE.start(ctx(boss));

        run(fracture, MIST);

        Set<Spot> pockets = pockets();
        double walkable = warn(tier) / 20.0 * SovereignTuning.WALK_BLOCKS_PER_SECOND;
        for (PlayerMock player : everyone) {
            double nearestEdge = pockets.stream()
                    .mapToDouble(p -> Math.hypot(p.x() - player.getLocation().getX(), p.z() - player.getLocation().getZ())
                            - SovereignTuning.FRACTURE_POCKET_RADIUS)
                    .min().orElseThrow();
            assertTrue(Math.max(0, nearestEdge) <= walkable / 2, player.getName() + " is " + nearestEdge
                    + " blocks from a pocket with " + walkable + " blocks of walking in the warning");
        }
        assertTrue(pockets.size() <= SovereignTuning.FRACTURE_POCKET_MAX);
        assertTrue(pockets.size() >= SovereignTuning.fracturePockets(tier));
    }

    @Test
    void theTierSetsTheLeastNumberOfPocketsWhenOneFighterHasPocketsEnough() {
        for (Tier tier : Tier.values()) {
            LivingEntity boss = spawn(tier);
            RunningAttack fracture = FRACTURE.start(ctx(boss));

            run(fracture, MIST);

            assertEquals(new int[] {3, 4, 5}[tier.ordinal()], pockets().size(), tier + " pockets");
            clearWorld();
            alice.teleport(at(0, 64, 5));
        }
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void everyPocketLiesWhollyInsideTheAreaOnFloorClearOfTheBossAndApartFromTheOthers(Tier tier) {
        // A floor with holes in it: a pocket may not take a hole, and not its rim either.
        dig(3, 4, -6, 8);
        dig(-9, -8, -4, 12);
        dig(-4, 12, 9, 10);
        LivingEntity boss = spawn(tier);
        FightContext ctx = ctx(boss);
        RunningAttack fracture = FRACTURE.start(ctx);

        run(fracture, MIST);

        List<Spot> pockets = new ArrayList<>(pockets());
        assertFalse(pockets.isEmpty());
        for (Spot pocket : pockets) {
            assertTrue(SovereignKit.standableDisc(ctx, at(pocket.x(), 64, pocket.z()), SovereignTuning.FRACTURE_POCKET_RADIUS),
                    "the whole circle is on floor inside the area: " + pocket);
            assertTrue(Math.hypot(pocket.x(), pocket.z()) >= SovereignTuning.FRACTURE_POCKET_BOSS_CLEARANCE - 1e-6, "clear of the boss");
            for (double a = 0; a < Math.PI * 2; a += Math.PI / 6) {
                assertTrue(hasFloorUnder(pocket.x() + Math.cos(a) * SovereignTuning.FRACTURE_POCKET_RADIUS,
                        pocket.z() + Math.sin(a) * SovereignTuning.FRACTURE_POCKET_RADIUS), "no hole in the rim at " + a);
            }
        }
        for (int i = 0; i < pockets.size(); i++) {
            for (int j = i + 1; j < pockets.size(); j++) {
                assertTrue(Math.hypot(pockets.get(i).x() - pockets.get(j).x(), pockets.get(i).z() - pockets.get(j).z())
                        >= SovereignTuning.FRACTURE_POCKET_SPACING - 1e-6, "apart");
            }
        }
    }

    @Test
    void onAPlatformWithExposedEdgesNoPocketHangsOverTheVoid() {
        dig(-20, 20, -20, 20);
        floor(-6, 6, -6, 6);
        alice.teleport(at(5.5, 64, 0.5));
        for (Tier tier : Tier.values()) {
            LivingEntity boss = fight.spawn(at(0, 64, 0), tier).orElseThrow();
            FightContext ctx = ctx(boss);
            RunningAttack fracture = FRACTURE.start(ctx);
            run(fracture, MIST);

            for (Spot pocket : pockets()) {
                assertTrue(SovereignKit.standableDisc(ctx, at(pocket.x(), 64, pocket.z()), SovereignTuning.FRACTURE_POCKET_RADIUS),
                        tier + ": " + pocket + " would hang over the void");
            }
            clearWorld();
        }
    }

    @Test
    void withNoRoomForEvenOnePocketNothingIsStruckAtAll() {
        dig(-20, 20, -20, 20);
        floor(-1, 1, -1, 1); // far too small for a circle of 2 blocks radius
        LivingEntity boss = fight.spawn(at(0, 64, 0), Tier.MYTHIC).orElseThrow();
        alice.teleport(at(0.5, 64, 0.5));
        tough(alice);
        RunningAttack fracture = FRACTURE.start(ctx(boss));

        run(fracture, 600);

        assertTrue(pockets().isEmpty());
        assertEquals(0.0, lost(alice), "a blow nobody could avoid is not struck");
        assertEquals(0, shocks());
        assertEquals("idle", body(boss).rig().pose());
    }

    // --- the warning ---

    @Test
    void theCracksCreepOutFromTheBossForTheWholeWarningAllRoundIt() {
        LivingEntity boss = spawn(Tier.HEROIC);
        FightContext ctx = ctx(boss);
        RunningAttack fracture = FRACTURE.start(ctx);
        double previous = 0;

        for (int stage = 1; stage <= 4; stage++) {
            effects.clear();
            ticks(fracture, warn(Tier.HEROIC) / 4);
            double farthest = effects.dust.stream().filter(DimensionalFractureTest::isCrack)
                    .mapToDouble(d -> Math.hypot(d.x(), d.z())).max().orElse(0);
            assertTrue(farthest > previous - 1e-9, "never shorter than before at stage " + stage);
            previous = Math.max(previous, farthest);
        }

        assertTrue(previous > SovereignTuning.FRACTURE_RADIUS * 0.6, "most of the way out by the end: " + previous);
        assertTrue(effects.dust.stream().filter(DimensionalFractureTest::isCrack).allMatch(d -> ctx.area().contains(at(d.x(), d.y(), d.z()))));
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void theCracksRadiateInAsManyDirectionsAsTheTierSets(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack fracture = FRACTURE.start(ctx(boss));
        effects.clear();
        ticks(fracture, warn(tier) - 1);

        List<Double> directions = new ArrayList<>();
        for (RecordingEffects.Dust dust : effects.dust) {
            if (!isCrack(dust) || Math.hypot(dust.x(), dust.z()) < 9) {
                continue;
            }
            double angle = Math.atan2(dust.z(), dust.x());
            if (directions.stream().noneMatch(d -> Math.abs(Math.atan2(Math.sin(d - angle), Math.cos(d - angle))) < 0.08)) {
                directions.add(angle);
            }
        }

        assertEquals(SovereignTuning.fractureCracks(tier), directions.size(), tier + " cracks");
        assertTrue(SovereignTuning.fractureCracks(Tier.NORMAL) < SovereignTuning.fractureCracks(Tier.MYTHIC));
    }

    @Test
    void thePocketsAreMarkedForTheWholeWarningAndEveryFrameIsDrawn() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack fracture = FRACTURE.start(ctx(boss));

        for (int tick = 1; tick < warn(Tier.NORMAL); tick++) {
            int dust = effects.dust.size();
            fracture.tick();
            if (tick % 2 == 0) {
                assertTrue(effects.dust.size() > dust, "a frame is drawn on tick " + tick);
            }
        }

        assertTrue(effects.dust.stream().anyMatch(d -> d.color().getBlue() == 255 && d.color().getRed() == 190), "the pale pocket circles");
        assertTrue(effects.drew(Particle.END_ROD));
    }

    // --- the sweep ---

    @Test
    void theShockwaveSweepsOutAsParticlesRingByRingAfterTheBlow() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack fracture = FRACTURE.start(ctx(boss));
        ticks(fracture, warn(Tier.NORMAL));
        effects.clear();
        double previous = 0;

        for (int tick = 1; tick <= SovereignTuning.FRACTURE_WAVE_TICKS; tick++) {
            fracture.tick();
            double reach = effects.dust.stream().filter(DimensionalFractureTest::isWave).mapToDouble(d -> Math.hypot(d.x(), d.z())).max().orElse(0);
            assertTrue(reach >= previous - 1e-9, "the front only moves outward (tick " + tick + ")");
            previous = reach;
        }

        assertTrue(previous > 12, "out to the edge of the area: " + previous);
        assertTrue(effects.dust.stream().noneMatch(d -> d.color().getRed() == 150 && d.color().getGreen() == 60), "and the cracks are no longer redrawn");
    }

    // --- per tier ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void theBlowLandsOnTheWarningTimeOfItsTier(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack fracture = FRACTURE.start(ctx(boss));

        int landed = runUntil(fracture, () -> shocks() > 0, 400);

        assertEquals(new int[] {100, 88, 76}[tier.ordinal()], landed, tier + " warning");
        assertTrue(warn(Tier.NORMAL) > warn(Tier.HEROIC) && warn(Tier.HEROIC) > warn(Tier.MYTHIC));
        assertTrue(SovereignTuning.fractureDamageMultiple(Tier.NORMAL) < SovereignTuning.fractureDamageMultiple(Tier.HEROIC)
                && SovereignTuning.fractureDamageMultiple(Tier.HEROIC) < SovereignTuning.fractureDamageMultiple(Tier.MYTHIC));
    }

    @Test
    void normalAndHeroicFractureOnceAndMythicTwice() {
        for (Tier tier : Tier.values()) {
            LivingEntity boss = spawn(tier);
            tough(alice);
            RunningAttack fracture = FRACTURE.start(ctx(boss));

            run(fracture, 800);

            assertEquals(tier == Tier.MYTHIC ? 2 : 1, shocks(), tier + " blows");
            clearWorld();
        }
    }

    @Test
    void mythicsSecondFractureComesAfterAPauseWithNewPocketsAndALighterBlow() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        tough(alice);
        RunningAttack fracture = FRACTURE.start(ctx(boss));
        run(fracture, MIST);
        Set<Spot> first = new LinkedHashSet<>(pockets());
        Spot bare = exposed(first);
        alice.teleport(at(bare.x(), 64, bare.z()));

        int firstLanded = runUntil(fracture, () -> shocks() == 1, 400);
        assertEquals(warn(Tier.MYTHIC) - MIST, firstLanded);
        assertEquals(hit(Tier.MYTHIC), lost(alice), 1e-6, "the first blow found her in the open");

        effects.clear();
        run(fracture, SovereignTuning.FRACTURE_WAVE_TICKS + SovereignTuning.FRACTURE_SECOND_DELAY_TICKS + MIST);
        Set<Spot> second = pockets();
        assertFalse(second.isEmpty());
        assertNotEquals(first, second, "the safe ground moved");
        for (Spot fresh : second) {
            for (Spot old : first) {
                assertTrue(Math.hypot(fresh.x() - old.x(), fresh.z() - old.z()) >= SovereignTuning.FRACTURE_POCKET_SPACING - 1e-6,
                        "a new pocket is not where an old one was");
            }
        }
        Spot open = exposed(second);
        alice.teleport(at(open.x(), 64, open.z()));
        double before = lost(alice);
        int secondLanded = runUntil(fracture, () -> shocks() == 1, 400); // the recorder was cleared with the first blow's sound

        assertEquals(SovereignTuning.FRACTURE_SECOND_WARN_TICKS - MIST, secondLanded, "the second warning is its own, shorter one");
        assertEquals(BASE * SovereignTuning.FRACTURE_SECOND_DAMAGE_MULTIPLE, lost(alice) - before, 1e-6, "the second blow is lighter");
        assertTrue(SovereignTuning.FRACTURE_SECOND_DAMAGE_MULTIPLE < SovereignTuning.fractureDamageMultiple(Tier.MYTHIC));
    }

    @Test
    void mythicsSecondFractureAlsoLeavesSafeGroundToEveryFighterWithinTheShorterWarning() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        List<PlayerMock> everyone = List.of(alice, player("Bob", -9, 64, -4), player("Carol", 7, 64, -8));
        RunningAttack fracture = FRACTURE.start(ctx(boss));
        runUntil(fracture, () -> shocks() == 1, 400);
        effects.clear();
        run(fracture, SovereignTuning.FRACTURE_WAVE_TICKS + SovereignTuning.FRACTURE_SECOND_DELAY_TICKS + MIST);

        Set<Spot> pockets = pockets();
        double walkable = SovereignTuning.FRACTURE_SECOND_WARN_TICKS / 20.0 * SovereignTuning.WALK_BLOCKS_PER_SECOND;
        for (PlayerMock player : everyone) {
            double nearestEdge = pockets.stream()
                    .mapToDouble(p -> Math.hypot(p.x() - player.getLocation().getX(), p.z() - player.getLocation().getZ())
                            - SovereignTuning.FRACTURE_POCKET_RADIUS)
                    .min().orElseThrow();
            assertTrue(Math.max(0, nearestEdge) <= walkable / 2, player.getName() + " is " + nearestEdge + " blocks from a pocket");
        }
    }

    // --- the body, cleanup, the world ---

    @Test
    void theBodyIsHeldForTheWholeAttackAndLetGoAfterwards() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack fracture = FRACTURE.start(ctx(boss));
        assertTrue(isHeld(boss));

        int finished = run(fracture, 800);

        assertEquals(warn(Tier.NORMAL) + SovereignTuning.FRACTURE_WAVE_TICKS + SovereignTuning.FRACTURE_RECOVERY_TICKS, finished);
        assertFalse(isHeld(boss));
        assertEquals(SovereignTuning.FRACTURE_COOLDOWN_TICKS, FRACTURE.cooldownTicks());
    }

    @Test
    void cancellingMidWarningHurtsNobodyAndLetsTheBodyGo() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        tough(alice);
        RunningAttack fracture = FRACTURE.start(ctx(boss));
        run(fracture, 30);

        fracture.cancel();

        assertEquals(0.0, lost(alice));
        assertEquals(0, shocks());
        assertFalse(isHeld(boss));
    }

    @Test
    void cancellingDuringTheSecondFracturesWarningHoldsItBack() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        tough(alice);
        RunningAttack fracture = FRACTURE.start(ctx(boss));
        runUntil(fracture, () -> shocks() == 1, 400);
        run(fracture, SovereignTuning.FRACTURE_WAVE_TICKS + SovereignTuning.FRACTURE_SECOND_DELAY_TICKS + 10);
        double health = alice.getHealth();

        fracture.cancel();
        run(fracture, 400);

        assertEquals(1, shocks(), "only the first blow went off");
        assertEquals(health, alice.getHealth());
        assertFalse(isHeld(boss));
    }

    @Test
    void theBossDyingMidAttackEndsItWithoutLeavingAnythingBehind() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        RunningAttack fracture = FRACTURE.start(ctx(boss));
        run(fracture, 30);

        runtime.end(boss.getUniqueId(), "test");

        assertEquals(20.0, alice.getHealth());
        assertTrue(world.getEntities().stream().noneMatch(FightEntities::isTemp));
    }

    @Test
    void theFractureIsParticlesNothingIsSpawnedPlacedOrDrawnOutsideTheArea() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        FightContext ctx = ctx(boss);
        place(boss, at(10, 64, 0));
        alice.teleport(at(10, 64, 5));
        PlayerMock outside = player("Outside", 16.5, 64, 4); // inside the reach, past the 30 block square
        tough(alice);
        int entities = world.getEntities().size();
        RunningAttack fracture = FRACTURE.start(ctx);

        for (int tick = 0; tick < 800; tick++) {
            fracture.tick();
            assertEquals(entities, world.getEntities().size(), "the attack spawns nothing (tick " + tick + ")");
        }

        assertFalse(effects.dust.isEmpty());
        for (var dust : effects.dust) {
            assertTrue(ctx.area().contains(at(dust.x(), dust.y(), dust.z())), "dust outside the area: " + dust);
        }
        for (var mote : effects.particles) {
            assertTrue(ctx.area().contains(at(mote.x(), mote.y(), mote.z())), "particle outside the area: " + mote);
        }
        assertEquals(20.0, outside.getHealth(), "someone outside the area is not a fighter");
        for (int x = -12; x <= 12; x += 4) {
            for (int z = -12; z <= 12; z += 4) {
                assertEquals(Material.AIR, world.getBlockAt(x, 64, z).getType());
            }
        }
    }
}
