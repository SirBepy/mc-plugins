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
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Infernal Pillars, run on its own against the real fight's context. */
class InfernalPillarsTest extends TyrantKitTestBase {

    private static final InfernalPillars PILLARS = new InfernalPillars();
    private static final double HIT = BASE * TyrantTuning.PILLAR_DAMAGE_MULTIPLE;
    private static final int WINDUP = TyrantTuning.STOMP_WINDUP_TICKS;

    /** Where the pillars that have erupted so far stand: each erupts in a column topped with smoke. */
    private List<RecordingEffects.Mote> pillars() {
        return motes(Particle.LARGE_SMOKE);
    }

    private static int landing(Tier tier) {
        return WINDUP + TyrantTuning.pillarWarnTicks(tier);
    }

    // --- the stomp and the warning ---

    @Test
    void theLegIsRaisedFirstThenTheFootComesDownAndNothingHurtsUntilTheWarningEnds() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack stomp = PILLARS.start(ctx(boss));
        assertEquals("stomp_windup", body(boss).rig().pose());

        run(stomp, WINDUP - 1);
        assertEquals("stomp_windup", body(boss).rig().pose(), "still balanced on one leg");
        assertTrue(motes(Particle.EXPLOSION).isEmpty());
        stomp.tick();
        assertEquals("stomp_hit", body(boss).rig().pose(), "the foot lands as the circles are marked");

        Location feet = body(boss).rig().feet();
        Location foot = RigMath.anchor(def, Tier.NORMAL, "stomp_hit", "stomp_foot", feet);
        assertEquals(1, motes(Particle.EXPLOSION).size());
        assertEquals(0.0, flatDistance(motes(Particle.EXPLOSION).get(0), foot.getX(), foot.getZ()), 1e-6,
                "the shock is at the model's own stomp foot");

        for (int tick = WINDUP + 1; tick < landing(Tier.NORMAL); tick++) {
            assertFalse(stomp.tick());
            assertEquals(20.0, alice.getHealth(), "nothing lands before the warning is over (tick " + tick + ")");
            assertTrue(pillars().isEmpty(), "and no pillar has erupted (tick " + tick + ")");
        }
        stomp.tick();

        assertEquals(20.0 - HIT, alice.getHealth(), 1e-6);
        assertEquals(1, pillars().stream().filter(p -> flatDistance(p, 0, 5) < 1e-6).count(), "a pillar stood under Alice");
        assertTrue(alice.getFireTicks() >= TyrantTuning.PILLAR_BURN_TICKS);
    }

    @Test
    void aPillarHopsWhoeverItCatchesUpwardAndNotSideways() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack stomp = PILLARS.start(ctx(boss));

        runUntil(stomp, () -> alice.getHealth() < 20.0, 300);

        Vector hop = alice.getVelocity();
        assertEquals(TyrantTuning.PILLAR_KNOCKUP, hop.getY(), 1e-6);
        assertEquals(0.0, Math.hypot(hop.getX(), hop.getZ()), 1e-9, "a hop, not a throw");
    }

    @Test
    void theCirclesAreDrawnInOrangeForTheWholeWarning() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack stomp = PILLARS.start(ctx(boss));
        run(stomp, WINDUP);

        for (int tick = 1; tick < TyrantTuning.pillarWarnTicks(Tier.NORMAL); tick++) {
            int before = effects.dust.size();
            stomp.tick();
            if (tick % 2 == 0) {
                assertTrue(effects.dust.size() > before, "a frame is drawn on tick " + tick);
            }
        }
        assertTrue(effects.dust.stream().anyMatch(d -> d.color().getRed() == 255 && d.color().getGreen() == 100));
        assertTrue(effects.drew(Particle.FLAME), "and embers rise over every circle");
    }

    @Test
    void theCirclesAreMarkedWhereTheFighterStandsAtTheStompNotWhereTheyStoodAtTheWindUp() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack stomp = PILLARS.start(ctx(boss));
        run(stomp, 10);
        alice.teleport(at(7, 64, 5));

        run(stomp, 400);

        assertTrue(pillars().stream().anyMatch(p -> flatDistance(p, 7, 5) < 1e-6));
        assertEquals(20.0 - HIT, alice.getHealth(), 1e-6);
    }

    @Test
    void theCircleStaysWhereItWasMarkedSoWalkingOutOfItDodgesEverything() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack stomp = PILLARS.start(ctx(boss));
        run(stomp, WINDUP + 1);

        alice.teleport(at(0, 64, -10)); // every circle lies within 5 + 1.9 blocks of where she stood
        run(stomp, 400);

        assertEquals(20.0, alice.getHealth());
        assertEquals(3, pillars().size(), "the pillars still erupt, on the ground she left");
    }

    @Test
    void damageLandsOnlyInsideACircleAndEveryFighterInsideOneIsHurt() {
        LivingEntity boss = spawn(Tier.NORMAL);
        PlayerMock bob = player("Bob", 8, 64, 5);
        PlayerMock carol = player("Carol", -8, 64, 5);
        PlayerMock dave = player("Dave", 0, 64, -9);
        RunningAttack stomp = PILLARS.start(ctx(boss));

        run(stomp, 400);

        int hurt = 0;
        for (PlayerMock player : List.of(alice, bob, carol, dave)) {
            boolean inACircle = pillars().stream().anyMatch(p -> flatDistance(p, player.getLocation().getX(),
                    player.getLocation().getZ()) <= TyrantTuning.PILLAR_RADIUS);
            assertEquals(inACircle, player.getHealth() < 20.0, player.getName() + " is hurt exactly when inside a circle");
            hurt += player.getHealth() < 20.0 ? 1 : 0;
        }
        assertEquals(3, hurt);
    }

    // --- per tier ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void theFirstPillarErupsOnTheWarningTimeOfItsTier(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack stomp = PILLARS.start(ctx(boss));

        int landed = runUntil(stomp, () -> !pillars().isEmpty(), 400);

        assertEquals(new int[] {WINDUP + 40, WINDUP + 34, WINDUP + 30}[tier.ordinal()], landed, tier + " warning");
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void aCastMarksMoreCirclesAtHigherTiersNeverMoreThanTheCapAndNeverFillsTheArena(Tier tier) {
        LivingEntity boss = spawn(tier);
        boss.teleport(at(0, 64, -12)); // the line has the whole length of the arena to run in
        tough(alice);
        RunningAttack stomp = PILLARS.start(ctx(boss));

        run(stomp, 600);

        // Circles around the fighter; then Heroic and Mythic's line of 5 and 6; then Mythic's second wave.
        int expected = new int[] {3, 4 + 5, 5 + 6 + 5}[tier.ordinal()];
        assertEquals(expected, pillars().size(), tier + " pillars");
        assertTrue(pillars().size() <= TyrantTuning.PILLAR_MAX_SPOTS);
        double covered = pillars().size() * Math.PI * TyrantTuning.PILLAR_RADIUS * TyrantTuning.PILLAR_RADIUS;
        assertTrue(covered < 0.25 * 30 * 30, "a quarter of the arena at most is under a pillar: " + covered);
    }

    @Test
    void normalSendsNoLineAndHeroicSendsOneStraightOutFromTheBossThatRunsOutwardInOrder() {
        for (Tier tier : new Tier[] {Tier.NORMAL, Tier.HEROIC}) {
            LivingEntity boss = spawn(tier);
            boss.teleport(at(0, 64, -12));
            RunningAttack stomp = PILLARS.start(ctx(boss));

            run(stomp, 600);

            int previous = -1;
            int onTheLine = 0;
            for (int i = 0; i < TyrantTuning.linePillars(tier); i++) {
                double z = -12 + TyrantTuning.LINE_FIRST_DISTANCE + i * TyrantTuning.LINE_SPACING;
                int index = -1;
                for (int p = 0; p < pillars().size(); p++) {
                    if (flatDistance(pillars().get(p), 0, z) < 1e-6) {
                        index = p;
                    }
                }
                assertTrue(index > previous, tier + " line pillar " + i + " erupts after the one before it");
                previous = index;
                onTheLine++;
            }
            assertEquals(tier == Tier.HEROIC ? 5 : 0, onTheLine, tier + " line");
            clearWorld();
        }
    }

    @Test
    void theLineStopsWhereTheFightAreaDoes() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        boss.teleport(at(0, 64, 5)); // 10 blocks from the far edge: 3 pillars of the line fit at 3.5, 6.5 and 9.5
        alice.teleport(at(0, 64, 12));
        FightContext ctx = ctx(boss);
        RunningAttack stomp = PILLARS.start(ctx);

        run(stomp, 600);

        for (RecordingEffects.Mote pillar : pillars()) {
            assertTrue(ctx.area().contains(at(pillar.x(), 64, pillar.z())), "a pillar outside the area: " + pillar);
        }
    }

    @Test
    void mythicFollowsWithASecondWaveBesideTheFirstThatLandsAfterIt() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        boss.teleport(at(0, 64, -12));
        tough(alice);
        RunningAttack stomp = PILLARS.start(ctx(boss));
        int warn = TyrantTuning.pillarWarnTicks(Tier.MYTHIC);

        int lastOfFirstWave = WINDUP + (TyrantTuning.linePillars(Tier.MYTHIC) - 1) * TyrantTuning.LINE_STEP_TICKS + warn - 1;
        run(stomp, lastOfFirstWave);
        assertEquals(5 + 6, pillars().size(), "the first wave and its line have all erupted");
        int lastOfSecondWave = WINDUP + warn + TyrantTuning.WAVE_WARN_TICKS - 1;
        int secondLanded = runUntil(stomp, () -> pillars().size() > 11, 400);
        assertEquals(lastOfSecondWave, lastOfFirstWave + secondLanded, "the second wave lands " + lastOfSecondWave + " ticks in");

        run(stomp, 400);
        assertEquals(16, pillars().size());
        Vector boss2d = new Vector(0, 0, -12);
        for (int i = 0; i < 5; i++) {
            RecordingEffects.Mote first = pillars().get(i);
            RecordingEffects.Mote second = pillars().get(11 + i);
            Vector shift = new Vector(second.x() - first.x(), 0, second.z() - first.z());
            Vector out = new Vector(first.x(), 0, first.z()).subtract(boss2d);
            assertEquals(TyrantTuning.WAVE_OFFSET, shift.length(), 1e-6, "circle " + i + " sits a fixed step to the side");
            assertEquals(0.0, shift.dot(out), 1e-6, "and square to the way out from the boss");
        }
    }

    // --- the body, cleanup and the world ---

    @Test
    void theBodyIsHeldAndFacesTheNearestFighterForTheWholeAttackAndLetGoAfterwards() {
        LivingEntity boss = spawn(Tier.NORMAL);
        alice.teleport(at(5, 64, 0));
        RunningAttack stomp = PILLARS.start(ctx(boss));
        assertTrue(isHeld(boss));
        assertEquals(-90.0f, Location.normalizeYaw(boss.getLocation().getYaw()), 1e-3);

        boss.setRotation(0f, 0f);
        stomp.tick();
        assertEquals(-90.0f, Location.normalizeYaw(boss.getLocation().getYaw()), 1e-3, "held on that heading in the wind-up");

        int finished = run(stomp, 600);

        assertTrue(finished > landing(Tier.NORMAL));
        assertFalse(isHeld(boss));
    }

    @Test
    void cancellingMidWarningHitsNobodyEruptsNothingAndLetsTheBodyGo() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        RunningAttack stomp = PILLARS.start(ctx(boss));
        run(stomp, WINDUP + 10);

        stomp.cancel();
        run(stomp, 600);

        assertEquals(20.0, alice.getHealth());
        assertTrue(pillars().isEmpty());
        assertFalse(isHeld(boss));
    }

    @Test
    void cancellingDuringTheWindUpLetsTheBodyGoAndMarksNothing() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        RunningAttack stomp = PILLARS.start(ctx(boss));
        run(stomp, WINDUP - 3);

        stomp.cancel();

        assertTrue(pillars().isEmpty());
        assertEquals(20.0, alice.getHealth());
        assertFalse(isHeld(boss));
    }

    @Test
    void cancellingBeforeTheSecondWaveIsMarkedLeavesItUnmarked() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        tough(alice);
        RunningAttack stomp = PILLARS.start(ctx(boss));
        run(stomp, WINDUP + TyrantTuning.pillarWarnTicks(Tier.MYTHIC) + 2);
        int erupted = pillars().size();

        stomp.cancel();
        run(stomp, 600);

        assertEquals(erupted, pillars().size(), "no pillar erupts after the cancel");
    }

    @Test
    void theBossDyingMidAttackEndsItWithoutLeavingAnythingBehind() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        RunningAttack stomp = PILLARS.start(ctx(boss));
        run(stomp, WINDUP + 20);
        int entities = world.getEntities().size();

        runtime.end(boss.getUniqueId(), "test");

        assertEquals(20.0, alice.getHealth());
        assertTrue(world.getEntities().stream().noneMatch(FightEntities::isTemp));
        assertTrue(world.getEntities().size() <= entities);
    }

    @Test
    void columnsAreParticlesAndNothingIsSpawnedOrPlacedInTheWorld() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        tough(alice);
        int entities = world.getEntities().size();
        RunningAttack stomp = PILLARS.start(ctx(boss));

        for (int tick = 0; tick < 400; tick++) {
            stomp.tick();
            assertEquals(entities, world.getEntities().size(), "the attack spawns nothing (tick " + tick + ")");
        }

        assertTrue(effects.drew(Particle.FLAME));
        for (RecordingEffects.Mote pillar : pillars()) {
            assertEquals(Material.AIR, world.getBlockAt((int) Math.floor(pillar.x()), 64, (int) Math.floor(pillar.z())).getType(),
                    "no fire or lava left behind at " + pillar);
        }
    }

    @Test
    void nothingIsDrawnOrHitOutsideTheArea() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        boss.teleport(at(10, 64, 0));
        alice.teleport(at(10, 64, 5));
        PlayerMock outside = player("Outside", 16.5, 64, 4);
        tough(alice);
        FightContext ctx = ctx(boss);
        RunningAttack stomp = PILLARS.start(ctx);

        run(stomp, 600);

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
