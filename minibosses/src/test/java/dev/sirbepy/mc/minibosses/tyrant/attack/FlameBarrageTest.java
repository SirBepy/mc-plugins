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

/** Flame Barrage, run on its own against the real fight's context. */
class FlameBarrageTest extends TyrantKitTestBase {

    private static final FlameBarrage BARRAGE = new FlameBarrage();
    private static final double HIT = BASE * TyrantTuning.BARRAGE_DAMAGE_MULTIPLE;
    private static final int THRUST = TyrantTuning.BARRAGE_THRUST_TICKS;

    /** Centres of the circles that have burst so far: the burst draws one explosion at each. */
    private List<RecordingEffects.Mote> bursts() {
        return motes(Particle.EXPLOSION);
    }

    private static int landing(Tier tier) {
        return THRUST + TyrantTuning.barrageWarnTicks(tier);
    }

    // --- warning and damage ---

    @Test
    void nothingBurstsOrHurtsBeforeTheWarningEndsThenTheCircleUnderAliceBurstsHurtsAndBurns() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack barrage = BARRAGE.start(ctx(boss));
        assertEquals("barrage_windup", body(boss).rig().pose(), "the gauntlet is thrust out as the cast starts");

        for (int tick = 1; tick < landing(Tier.NORMAL); tick++) {
            assertFalse(barrage.tick());
            assertEquals(20.0, alice.getHealth(), "nothing lands before the warning is over (tick " + tick + ")");
            assertTrue(bursts().isEmpty(), "and no circle has burst (tick " + tick + ")");
        }
        barrage.tick();

        assertEquals(20.0 - HIT, alice.getHealth(), 1e-6);
        assertEquals(1, bursts().size(), "only the first circle has had its warning");
        assertEquals(0.0, flatDistance(bursts().get(0), 0, 5), 1e-6, "and it was marked under Alice");
        assertEquals("barrage_hit", body(boss).rig().pose());
        assertTrue(alice.getFireTicks() >= TyrantTuning.BARRAGE_BURN_TICKS, "the fireball sets her alight");
        assertEquals(TyrantTuning.BARRAGE_KNOCKBACK_VERTICAL, alice.getVelocity().getY(), 1e-6);
    }

    @Test
    void theCirclesAreDrawnInOrangeForTheWholeWarningNotJustAtTheStart() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack barrage = BARRAGE.start(ctx(boss));
        run(barrage, THRUST); // the gauntlet is out and the first circle has just been marked

        for (int tick = 1; tick < TyrantTuning.barrageWarnTicks(Tier.NORMAL); tick++) {
            int before = effects.dust.size();
            barrage.tick();
            if (tick % 2 == 0) {
                assertTrue(effects.dust.size() > before, "a frame is drawn on tick " + tick);
            }
        }
        assertTrue(effects.dust.stream().anyMatch(d -> d.color().getRed() == 255 && d.color().getGreen() == 140),
                "the circle itself is orange");
    }

    @Test
    void damageLandsOnlyInsideACircleAndEveryFighterInsideOneIsHurt() {
        LivingEntity boss = spawn(Tier.NORMAL);
        PlayerMock bob = player("Bob", 8, 64, 5);
        PlayerMock carol = player("Carol", -8, 64, 5);
        PlayerMock dave = player("Dave", 0, 64, -9);
        List<PlayerMock> everyone = List.of(alice, bob, carol, dave);
        RunningAttack barrage = BARRAGE.start(ctx(boss));

        run(barrage, 400);

        assertEquals(3, bursts().size());
        int hurt = 0;
        for (PlayerMock player : everyone) {
            boolean inACircle = bursts().stream().anyMatch(b ->
                    flatDistance(b, player.getLocation().getX(), player.getLocation().getZ()) <= TyrantTuning.BARRAGE_RADIUS);
            assertEquals(inACircle, player.getHealth() < 20.0, player.getName() + " is hurt exactly when inside a circle");
            hurt += player.getHealth() < 20.0 ? 1 : 0;
        }
        assertEquals(3, hurt, "three circles over four fighters hurt the three they were marked on");
    }

    @Test
    void theCircleStaysWhereItWasMarkedSoWalkingOutOfItDodgesEverything() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack barrage = BARRAGE.start(ctx(boss));
        run(barrage, THRUST + 1);

        alice.teleport(at(0, 64, -10)); // every circle lies within 4.5 + 2.2 blocks of where she stood
        run(barrage, 400);

        assertEquals(20.0, alice.getHealth());
        assertEquals(3, bursts().size(), "the circles still burst, on the ground she left");
        assertTrue(bursts().stream().noneMatch(b -> flatDistance(b, 0, -10) <= TyrantTuning.BARRAGE_RADIUS));
    }

    @Test
    void oneFighterInTwoOverlappingCirclesOfAVolleyIsHurtOnce() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack barrage = BARRAGE.start(ctx(boss));

        run(barrage, 400);

        assertEquals(20.0 - HIT, alice.getHealth(), 1e-6);
    }

    // --- per tier ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void theFirstCircleBurstsOnTheWarningTimeOfItsTier(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack barrage = BARRAGE.start(ctx(boss));

        int landed = runUntil(barrage, () -> !bursts().isEmpty(), 400);

        assertEquals(new int[] {THRUST + 44, THRUST + 36, THRUST + 30}[tier.ordinal()], landed, tier + " warning");
        assertEquals(landing(tier), landed);
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void aCastMarksMoreCirclesAtHigherTiersAndNeverMoreThanTheCap(Tier tier) {
        LivingEntity boss = spawn(tier);
        tough(alice);
        RunningAttack barrage = BARRAGE.start(ctx(boss));

        run(barrage, 600);

        int expected = new int[] {3, 5, 12}[tier.ordinal()]; // Mythic: two volleys of six
        assertEquals(expected, bursts().size(), tier + " circles");
        assertTrue(bursts().size() <= TyrantTuning.BARRAGE_MAX_SPOTS);
    }

    @Test
    void heroicPlacesTheCircleAheadOfAFighterWhoIsRunningAndNormalPlacesItWhereTheyStand() {
        for (Tier tier : new Tier[] {Tier.NORMAL, Tier.HEROIC}) {
            LivingEntity boss = spawn(tier);
            RunningAttack barrage = BARRAGE.start(ctx(boss));
            run(barrage, THRUST - 1);
            alice.teleport(at(6, 64, 5)); // six blocks in the fourteen ticks of the thrust
            barrage.tick();

            run(barrage, 400);

            double expectedX = tier == Tier.HEROIC ? 6 + 6.0 / THRUST * TyrantTuning.barrageLeadTicks(Tier.HEROIC) : 6;
            assertEquals(expectedX, bursts().get(0).x(), 1e-6, tier + " first circle");
            assertEquals(5.0, bursts().get(0).z(), 1e-6);
            clearWorld();
            alice.teleport(at(0, 64, 5));
        }
    }

    @Test
    void theLeadIsCappedSoAFastRunnerIsNotChasedFromAcrossTheArena() {
        LivingEntity boss = spawn(Tier.HEROIC);
        RunningAttack barrage = BARRAGE.start(ctx(boss));
        run(barrage, THRUST - 1);
        alice.teleport(at(8, 64, 5));
        barrage.tick();

        run(barrage, 400);

        assertEquals(TyrantTuning.BARRAGE_LEAD_MAX, flatDistance(bursts().get(0), 8, 5), 1e-6);
    }

    @Test
    void mythicMarksASecondVolleyThatLandsAfterTheFirstAndPutsTwoCirclesWhereAStandingFighterWouldRun() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        tough(alice);
        RunningAttack barrage = BARRAGE.start(ctx(boss));
        int stagger = TyrantTuning.barrageStaggerTicks(Tier.MYTHIC);
        int lastOfFirst = THRUST + (TyrantTuning.barrageSpots(Tier.MYTHIC) - 1) * stagger + TyrantTuning.barrageWarnTicks(Tier.MYTHIC) - 1;
        int firstOfSecond = THRUST + TyrantTuning.BARRAGE_VOLLEY_GAP_TICKS + TyrantTuning.barrageWarnTicks(Tier.MYTHIC) - 1;

        run(barrage, lastOfFirst);
        assertEquals(6, bursts().size(), "the whole first volley has landed");
        run(barrage, firstOfSecond - lastOfFirst - 1);
        assertEquals(6, bursts().size(), "and the second has not");
        barrage.tick();
        assertEquals(7, bursts().size(), "the second volley's first circle lands " + firstOfSecond + " ticks in");

        run(barrage, 600);
        List<RecordingEffects.Mote> second = bursts().subList(6, 12);
        long escapes = second.stream().filter(b -> Math.abs(flatDistance(b, 0, 5) - TyrantTuning.BARRAGE_ESCAPE_DISTANCE) < 1e-6).count();
        assertEquals(TyrantTuning.BARRAGE_RUN_SPOTS, escapes, "circles one dodge-step away from the fighter");
        assertEquals(400.0 - 2 * HIT, alice.getHealth(), 1e-6, "hurt once by each volley");
    }

    @Test
    void anEscapeCircleIsPlacedAwayFromTheFirstVolleyCircleNearestTheFighter() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        tough(alice);
        RunningAttack barrage = BARRAGE.start(ctx(boss));
        run(barrage, THRUST + TyrantTuning.BARRAGE_VOLLEY_GAP_TICKS - 1);
        alice.teleport(at(3, 64, 5)); // she has stepped aside from her first circle at (0, 5)
        barrage.tick();

        run(barrage, 600);

        List<RecordingEffects.Mote> first = bursts().subList(0, 6);
        RecordingEffects.Mote nearest = first.stream()
                .min((a, b) -> Double.compare(flatDistance(a, 3, 5), flatDistance(b, 3, 5))).orElseThrow();
        Vector away = new Vector(3 - nearest.x(), 0, 5 - nearest.z());
        assertTrue(away.length() >= 0.5, "the nearest first circle is clear of her, so there is a direction to step: " + nearest);
        Vector expected = new Vector(3, 0, 5).add(away.normalize().multiply(TyrantTuning.BARRAGE_ESCAPE_DISTANCE));
        long escapes = bursts().subList(6, 12).stream().filter(b -> flatDistance(b, expected.getX(), expected.getZ()) < 1e-6).count();
        assertEquals(TyrantTuning.BARRAGE_RUN_SPOTS, escapes, "both escape circles lie one dodge-step further along her way");
    }

    // --- the fireball and the body ---

    @Test
    void theFireballStreaksFromTheModelsPalmInTheRecoilPose() {
        LivingEntity boss = spawn(Tier.NORMAL);
        Location feet = body(boss).rig().feet();
        feet.setYaw(0f); // Alice stands due +Z of the boss
        Location palm = RigMath.anchor(def, Tier.NORMAL, "barrage_hit", "palm", feet);
        RunningAttack barrage = BARRAGE.start(ctx(boss));

        run(barrage, landing(Tier.NORMAL));

        assertTrue(motes(Particle.FLAME).stream().anyMatch(m ->
                        new Vector(m.x() - palm.getX(), m.y() - palm.getY(), m.z() - palm.getZ()).length() < 1e-6),
                "a flame at the palm: " + palm);
    }

    @Test
    void theBodyIsHeldAndFacesTheNearestFighterForTheWholeAttackAndLetGoAfterwards() {
        LivingEntity boss = spawn(Tier.NORMAL);
        alice.teleport(at(5, 64, 0)); // due east
        RunningAttack barrage = BARRAGE.start(ctx(boss));
        assertTrue(isHeld(boss));
        assertEquals(-90.0f, Location.normalizeYaw(boss.getLocation().getYaw()), 1e-3);

        boss.setRotation(0f, 0f);
        barrage.tick();
        assertEquals(-90.0f, Location.normalizeYaw(boss.getLocation().getYaw()), 1e-3, "held on that heading");

        int finished = run(barrage, 400);

        assertTrue(finished > landing(Tier.NORMAL));
        assertFalse(isHeld(boss), "walking and melee come back afterwards");
    }

    // --- cleanup and the world ---

    @Test
    void cancellingMidWarningHitsNobodyBurstsNothingAndLetsTheBodyGo() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        RunningAttack barrage = BARRAGE.start(ctx(boss));
        run(barrage, THRUST + 10);

        barrage.cancel();
        run(barrage, 600);

        assertEquals(20.0, alice.getHealth());
        assertTrue(bursts().isEmpty());
        assertFalse(isHeld(boss));
    }

    @Test
    void cancellingBeforeTheSecondVolleyIsMarkedMarksNothingMore() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        tough(alice);
        RunningAttack barrage = BARRAGE.start(ctx(boss));
        run(barrage, THRUST + TyrantTuning.BARRAGE_VOLLEY_GAP_TICKS - 1);

        barrage.cancel();
        run(barrage, 600);

        assertTrue(bursts().isEmpty(), "neither volley burst");
        assertEquals(400.0, alice.getHealth());
    }

    @Test
    void theBossDyingMidAttackEndsItWithoutLeavingAnythingBehind() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        int entities = world.getEntities().size();
        FightContext ctx = ctx(boss);
        RunningAttack barrage = BARRAGE.start(ctx);
        run(barrage, THRUST + 20);

        runtime.end(boss.getUniqueId(), "test");

        assertEquals(20.0, alice.getHealth());
        assertTrue(world.getEntities().stream().noneMatch(e -> FightEntities.isTemp(e)));
        assertTrue(world.getEntities().size() <= entities, "the cast itself spawned nothing");
    }

    @Test
    void fireballsAreParticlesAndNothingIsSpawnedOrPlacedInTheWorld() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        tough(alice);
        int entities = world.getEntities().size();
        RunningAttack barrage = BARRAGE.start(ctx(boss));

        for (int tick = 0; tick < 400; tick++) {
            barrage.tick();
            assertEquals(entities, world.getEntities().size(), "the attack spawns nothing (tick " + tick + ")");
        }

        assertTrue(effects.drew(Particle.FLAME));
        for (RecordingEffects.Mote burst : bursts()) {
            assertEquals(Material.AIR, world.getBlockAt((int) Math.floor(burst.x()), 64, (int) Math.floor(burst.z())).getType(),
                    "no fire or lava left behind at " + burst);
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
        RunningAttack barrage = BARRAGE.start(ctx);

        run(barrage, 600);

        assertFalse(effects.dust.isEmpty());
        for (var dust : effects.dust) {
            assertTrue(ctx.area().contains(at(dust.x(), dust.y(), dust.z())), "dust outside the area: " + dust);
        }
        for (var mote : effects.particles) {
            assertTrue(ctx.area().contains(at(mote.x(), mote.y(), mote.z())), "particle outside the area: " + mote);
        }
        assertEquals(20.0, outside.getHealth(), "someone outside the area is not a fighter");
        assertTrue(alice.getHealth() < 400.0);
    }
}
