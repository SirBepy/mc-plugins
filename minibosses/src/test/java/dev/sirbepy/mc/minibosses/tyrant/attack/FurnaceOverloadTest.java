package dev.sirbepy.mc.minibosses.tyrant.attack;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.FightEntities;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.kit.RecordingEffects;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.rig.RigMath;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Furnace Overload, run on its own against the real fight's context. The boss stands at the origin, so
 * the pulse is centred there; the cooling circles are read off the mist drawn over each of them.
 */
class FurnaceOverloadTest extends TyrantKitTestBase {

    private static final FurnaceOverload OVERLOAD = new FurnaceOverload();
    private static final double HIT = BASE * TyrantTuning.OVERLOAD_DAMAGE_MULTIPLE;
    /** Ticks until the first frame of mist has been drawn. */
    private static final int MIST = 4;
    /** Blocks a player walks in a second. */
    private static final double WALK_SPEED = 4.317;

    private record Spot(double x, double z) {
    }

    /** The centres of the cooling circles whose mist has been drawn since the last {@code effects.clear()}. */
    private Set<Spot> coolCircles() {
        Set<Spot> spots = new LinkedHashSet<>();
        for (RecordingEffects.Mote mote : motes(Particle.SNOWFLAKE)) {
            spots.add(new Spot(mote.x(), mote.z()));
        }
        return spots;
    }

    private static boolean inCircle(Set<Spot> circles, double x, double z, double margin) {
        return circles.stream().anyMatch(c -> Math.hypot(c.x() - x, c.z() - z) <= TyrantTuning.COOL_RADIUS + margin);
    }

    /** A spot inside the pulse and clear of every cooling circle. */
    private static Spot exposed(Set<Spot> circles) {
        for (double distance = 6; distance <= 9; distance += 1.5) {
            for (int degrees = 0; degrees < 360; degrees += 15) {
                double x = Math.cos(Math.toRadians(degrees)) * distance;
                double z = Math.sin(Math.toRadians(degrees)) * distance;
                if (!inCircle(circles, x, z, 0.5)) {
                    return new Spot(x, z);
                }
            }
        }
        throw new AssertionError("no exposed ground left among " + circles);
    }

    private static int warn(Tier tier) {
        return TyrantTuning.overloadWarnTicks(tier);
    }

    private int blasts() {
        return (int) effects.sounds.stream().filter(s -> s == Sound.ENTITY_BLAZE_SHOOT).count();
    }

    // --- the pulse ---

    @Test
    void nothingHurtsBeforeTheWarningEndsThenAFighterInTheRedOutsideACoolingCircleIsHurtThrownOutAndBurned() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack overload = OVERLOAD.start(ctx(boss));
        assertEquals("overload", body(boss).rig().pose(), "the furnace swells as the cast starts");
        run(overload, MIST);
        Spot spot = exposed(coolCircles());
        alice.teleport(at(spot.x(), 64, spot.z()));

        for (int tick = MIST + 1; tick < warn(Tier.NORMAL); tick++) {
            assertFalse(overload.tick());
            assertEquals(20.0, alice.getHealth(), "nothing lands before the warning is over (tick " + tick + ")");
        }
        assertEquals(0, blasts());
        overload.tick();

        assertEquals(20.0 - HIT, alice.getHealth(), 1e-6);
        assertEquals(1, blasts());
        Vector thrown = alice.getVelocity();
        assertEquals(TyrantTuning.OVERLOAD_KNOCKBACK_HORIZONTAL, Math.hypot(thrown.getX(), thrown.getZ()), 1e-6);
        assertEquals(TyrantTuning.OVERLOAD_KNOCKBACK_VERTICAL, thrown.getY(), 1e-6);
        assertTrue(thrown.getX() * spot.x() + thrown.getZ() * spot.z() > 0, "thrown outward, away from the furnace");
        assertTrue(alice.getFireTicks() >= TyrantTuning.OVERLOAD_BURN_TICKS);
    }

    @Test
    void aCoolingCircleAndEverythingBeyondThePulseAreSafeAndTheRestOfTheRedIsNot() {
        LivingEntity boss = spawn(Tier.NORMAL);
        PlayerMock bob = player("Bob", -6, 64, -6);
        PlayerMock carol = player("Carol", 12.5, 64, 0);   // beyond the 11 block pulse, inside the area
        PlayerMock dave = player("Dave", 0, 64, -9);
        RunningAttack overload = OVERLOAD.start(ctx(boss));
        run(overload, MIST);
        Set<Spot> circles = coolCircles();
        Spot centre = circles.iterator().next();
        Spot bare = exposed(circles);
        alice.teleport(at(centre.x(), 64, centre.z()));
        bob.teleport(at(bare.x(), 64, bare.z()));
        // Dave stands at the very edge of a cooling circle, a hair inside it.
        Spot edge = circles.stream().skip(circles.size() - 1).findFirst().orElseThrow();
        dave.teleport(at(edge.x() + TyrantTuning.COOL_RADIUS - 0.2, 64, edge.z()));

        run(overload, warn(Tier.NORMAL));

        assertEquals(20.0, alice.getHealth(), "standing in the middle of a cooling circle");
        assertEquals(20.0, carol.getHealth(), "standing beyond the pulse");
        assertEquals(20.0 - HIT, bob.getHealth(), 1e-6, "standing in the red");
        assertEquals(inCircle(circles, dave.getLocation().getX(), dave.getLocation().getZ(), 0.0), dave.getHealth() == 20.0,
                "the edge of a cooling circle is the edge of the safe ground");
    }

    @Test
    void walkingOutOfThePulseBeforeItLandsAvoidsIt() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack overload = OVERLOAD.start(ctx(boss));
        run(overload, MIST);
        alice.teleport(at(0, 64, TyrantTuning.OVERLOAD_RADIUS + 0.5));

        run(overload, 400);

        assertEquals(20.0, alice.getHealth());
        assertEquals(1, blasts(), "the pulse still went off");
    }

    @Test
    void theHeatCannotBeJumped() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack overload = OVERLOAD.start(ctx(boss));
        run(overload, MIST);
        Spot spot = exposed(coolCircles());
        alice.teleport(at(spot.x(), 64, spot.z()));
        airborne.add(alice.getUniqueId());

        run(overload, 400);

        assertEquals(20.0 - HIT, alice.getHealth(), 1e-6, "the answer is where you stand, not a jump");
    }

    @Test
    void theDamageIsTheBossDamageScaledNotAFixedNumber() throws ReflectiveOperationException {
        LivingEntity boss = spawn(Tier.NORMAL);
        dev.sirbepy.mc.minibosses.kit.MockAttributes.give(boss, org.bukkit.attribute.Attribute.ATTACK_DAMAGE, 10.0);
        RunningAttack overload = OVERLOAD.start(ctx(boss));
        run(overload, MIST);
        Spot spot = exposed(coolCircles());
        alice.teleport(at(spot.x(), 64, spot.z()));

        run(overload, 400);

        assertEquals(20.0 - 10.0 * TyrantTuning.OVERLOAD_DAMAGE_MULTIPLE, alice.getHealth(), 1e-6);
    }

    // --- the safe ground ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void everyFighterInsideThePulseCanWalkToACoolingCircleInTheTimeTheWarningGives(Tier tier) {
        LivingEntity boss = spawn(tier);
        List<PlayerMock> everyone = List.of(alice, player("Bob", -9, 64, -4), player("Carol", 7, 64, -8), player("Dave", 9, 64, 3));
        RunningAttack overload = OVERLOAD.start(ctx(boss));

        run(overload, MIST);

        Set<Spot> circles = coolCircles();
        assertEquals(new int[] {3, 3, 4}[tier.ordinal()], circles.size(), tier + " cooling circles");
        double walkable = warn(tier) / 20.0 * WALK_SPEED;
        for (PlayerMock player : everyone) {
            double nearestEdge = circles.stream()
                    .mapToDouble(c -> Math.hypot(c.x() - player.getLocation().getX(), c.z() - player.getLocation().getZ())
                            - TyrantTuning.COOL_RADIUS)
                    .min().orElseThrow();
            assertTrue(Math.max(0, nearestEdge) <= walkable, player.getName() + " is " + nearestEdge
                    + " blocks from safe ground with " + walkable + " blocks of walking");
        }
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void everyCoolingCircleLiesWhollyInsideThePulseClearOfTheBossAndInsideTheArea(Tier tier) {
        LivingEntity boss = spawn(tier);
        FightContext ctx = ctx(boss);
        RunningAttack overload = OVERLOAD.start(ctx);

        run(overload, MIST);

        for (Spot spot : coolCircles()) {
            double fromBoss = Math.hypot(spot.x(), spot.z());
            assertTrue(fromBoss >= TyrantTuning.COOL_MIN_DISTANCE - 1e-6, "clear of the boss: " + fromBoss);
            assertTrue(fromBoss + TyrantTuning.COOL_RADIUS <= TyrantTuning.OVERLOAD_RADIUS + 1e-6, "inside the pulse: " + fromBoss);
            assertTrue(ctx.area().contains(at(spot.x(), 64, spot.z())));
        }
    }

    // --- per tier ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void thePulseLandsOnTheWarningTimeOfItsTier(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack overload = OVERLOAD.start(ctx(boss));

        int landed = runUntil(overload, () -> blasts() > 0, 400);

        assertEquals(new int[] {70, 62, 54}[tier.ordinal()], landed, tier + " warning");
    }

    @Test
    void normalAndHeroicPulseOnceAndMythicTwice() {
        for (Tier tier : Tier.values()) {
            LivingEntity boss = spawn(tier);
            tough(alice);
            RunningAttack overload = OVERLOAD.start(ctx(boss));

            run(overload, 600);

            assertEquals(tier == Tier.MYTHIC ? 2 : 1, blasts(), tier + " pulses");
            clearWorld();
        }
    }

    @Test
    void mythicsSecondPulseComesAfterTheFirstWithFreshCoolingCirclesAndItsOwnDamage() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        PlayerMock bob = player("Bob", -6, 64, -6);
        alice.teleport(at(100, 64, 100)); // not a fighter: Bob is the only one
        tough(bob);
        RunningAttack overload = OVERLOAD.start(ctx(boss));
        run(overload, MIST);
        Set<Spot> first = new LinkedHashSet<>(coolCircles());
        Spot bare = exposed(first);
        bob.teleport(at(bare.x(), 64, bare.z()));

        int firstLanded = runUntil(overload, () -> blasts() == 1, 400);
        assertEquals(warn(Tier.MYTHIC) - MIST, firstLanded);
        assertEquals(400.0 - HIT, bob.getHealth(), 1e-6, "the first pulse hurt him in the red");

        effects.clear();
        run(overload, TyrantTuning.OVERLOAD_SECOND_DELAY_TICKS + MIST);
        Set<Spot> second = coolCircles();
        assertEquals(TyrantTuning.coolSpots(Tier.MYTHIC), second.size());
        assertNotEquals(first, second, "the safe ground moved");
        // Standing where the first set was safe is no longer enough: he steps into the second set instead.
        Spot safe = second.iterator().next();
        bob.teleport(at(safe.x(), 64, safe.z()));
        int secondLanded = runUntil(overload, () -> blasts() == 1, 400);

        assertEquals(TyrantTuning.OVERLOAD_SECOND_WARN_TICKS - MIST, secondLanded);
        assertEquals(400.0 - HIT, bob.getHealth(), 1e-6, "the second pulse found him in a cooling circle");
    }

    @Test
    void mythicsSecondPulseHurtsWhoeverIsLeftInTheRedForTheSecondDamageMultiple() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        tough(alice);
        RunningAttack overload = OVERLOAD.start(ctx(boss));
        run(overload, MIST);
        Spot bare = exposed(coolCircles());
        alice.teleport(at(bare.x(), 64, bare.z()));
        runUntil(overload, () -> blasts() == 1, 400);
        effects.clear();
        run(overload, TyrantTuning.OVERLOAD_SECOND_DELAY_TICKS + MIST);
        Spot second = exposed(coolCircles());
        alice.teleport(at(second.x(), 64, second.z()));
        double before = alice.getHealth();

        run(overload, 400);

        assertEquals(before - BASE * TyrantTuning.OVERLOAD_SECOND_DAMAGE_MULTIPLE, alice.getHealth(), 1e-6);
    }

    // --- drawing ---

    @Test
    void thePulseAndItsCoolingCirclesAreDrawnForTheWholeWarningAndTheFurnaceGlowsAtItsAnchor() {
        LivingEntity boss = spawn(Tier.NORMAL);
        Location feet = body(boss).rig().feet();
        Location furnace = RigMath.anchor(def, Tier.NORMAL, "overload", "furnace", feet);
        RunningAttack overload = OVERLOAD.start(ctx(boss));

        for (int tick = 1; tick < warn(Tier.NORMAL); tick++) {
            int before = effects.dust.size();
            overload.tick();
            if (tick % 2 == 0) {
                assertTrue(effects.dust.size() > before, "a frame is drawn on tick " + tick);
            }
        }

        assertTrue(effects.dust.stream().anyMatch(d -> d.color().getRed() == 240 && d.color().getGreen() == 50), "the red pulse");
        assertTrue(effects.dust.stream().anyMatch(d -> d.color().getBlue() == 255 && d.color().getGreen() == 200), "the blue circles");
        assertTrue(motes(Particle.FLAME).stream().anyMatch(m ->
                new Vector(m.x() - furnace.getX(), m.y() - furnace.getY(), m.z() - furnace.getZ()).length() < 1e-6),
                "embers off the furnace anchor: " + furnace);
    }

    @Test
    void theBodyIsHeldForTheWholeAttackAndLetGoAfterwards() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack overload = OVERLOAD.start(ctx(boss));
        assertTrue(isHeld(boss));

        int finished = run(overload, 600);

        assertEquals(warn(Tier.NORMAL) + TyrantTuning.OVERLOAD_RECOVERY_TICKS, finished);
        assertFalse(isHeld(boss));
    }

    // --- cleanup and the world ---

    @Test
    void cancellingMidWarningHurtsNobodyAndLetsTheBodyGo() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        RunningAttack overload = OVERLOAD.start(ctx(boss));
        run(overload, 30);

        overload.cancel();

        assertEquals(20.0, alice.getHealth());
        assertEquals(0, blasts());
        assertFalse(isHeld(boss));
    }

    @Test
    void cancellingDuringTheSecondPulsesWarningHoldsItBack() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        tough(alice);
        RunningAttack overload = OVERLOAD.start(ctx(boss));
        runUntil(overload, () -> blasts() == 1, 400);
        run(overload, TyrantTuning.OVERLOAD_SECOND_DELAY_TICKS + 10);
        double health = alice.getHealth();

        overload.cancel();
        run(overload, 100); // the second pulse's own warning is what is cancelled

        assertEquals(1, blasts(), "only the first pulse went off");
        assertEquals(health, alice.getHealth());
        assertFalse(isHeld(boss));
    }

    @Test
    void theBossDyingMidAttackEndsItWithoutLeavingAnythingBehind() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        RunningAttack overload = OVERLOAD.start(ctx(boss));
        run(overload, 30);
        int entities = world.getEntities().size();

        runtime.end(boss.getUniqueId(), "test");

        assertEquals(20.0, alice.getHealth());
        assertTrue(world.getEntities().stream().noneMatch(FightEntities::isTemp));
        assertTrue(world.getEntities().size() <= entities);
    }

    @Test
    void thePulseIsParticlesAndNothingIsSpawnedOrPlacedInTheWorld() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        tough(alice);
        int entities = world.getEntities().size();
        RunningAttack overload = OVERLOAD.start(ctx(boss));

        for (int tick = 0; tick < 600; tick++) {
            overload.tick();
            assertEquals(entities, world.getEntities().size(), "the attack spawns nothing (tick " + tick + ")");
        }

        assertTrue(effects.drew(Particle.FLAME));
        for (int x = -12; x <= 12; x += 4) {
            for (int z = -12; z <= 12; z += 4) {
                assertEquals(Material.AIR, world.getBlockAt(x, 64, z).getType(), "no fire or lava left behind at " + x + "," + z);
            }
        }
    }

    @Test
    void nothingIsDrawnOrHitOutsideTheArea() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        boss.teleport(at(10, 64, 0));
        alice.teleport(at(10, 64, 5));
        PlayerMock outside = player("Outside", 16.5, 64, 4); // inside the pulse, past the 30 block square
        tough(alice);
        FightContext ctx = ctx(boss);
        RunningAttack overload = OVERLOAD.start(ctx);

        run(overload, 600);

        assertFalse(effects.dust.isEmpty());
        for (var dust : effects.dust) {
            assertTrue(ctx.area().contains(at(dust.x(), dust.y(), dust.z())), "dust outside the area: " + dust);
        }
        for (var mote : effects.particles) {
            assertTrue(ctx.area().contains(at(mote.x(), mote.y(), mote.z())), "particle outside the area: " + mote);
        }
        assertEquals(20.0, outside.getHealth(), "someone outside the area is not a fighter");
    }
}
