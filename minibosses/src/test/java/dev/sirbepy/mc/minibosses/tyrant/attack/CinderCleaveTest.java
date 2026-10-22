package dev.sirbepy.mc.minibosses.tyrant.attack;

import dev.sirbepy.mc.minibosses.engine.BossBrain;
import dev.sirbepy.mc.minibosses.engine.BossBrain;
import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.kit.MockAttributes;
import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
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

/** Cinder Cleave, run on its own against the real fight's context. */
class CinderCleaveTest extends TyrantKitTestBase {

    private static final double HIT = BASE * TyrantTuning.CLEAVE_DAMAGE_MULTIPLE;

    // --- the arc ---

    @Test
    void aPlayerInsideTheArcIsHitThrownBackAndSetBurningWhenItLandsAndNotBefore() {
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        RunningAttack cleave = CLEAVE.start(ctx);
        assertEquals("cleave_windup", body(boss).rig().pose(), "the wind-up pose plays as the warning starts");

        int warn = TyrantTuning.cleaveWarnTicks(Tier.NORMAL);
        for (int tick = 1; tick < warn; tick++) {
            assertFalse(cleave.tick());
            assertEquals(20.0, alice.getHealth(), "nothing lands before the warning is over (tick " + tick + ")");
            assertTrue(alice.getFireTicks() < TyrantTuning.CLEAVE_BURN_TICKS, "and nobody burns early");
        }
        cleave.tick();

        assertEquals(20.0 - HIT, alice.getHealth(), 1e-6);
        Vector thrown = alice.getVelocity();
        assertTrue(thrown.getZ() > 0, "thrown away from the boss, which stands behind her: " + thrown);
        assertEquals(TyrantTuning.CLEAVE_KNOCKBACK_VERTICAL, thrown.getY(), 1e-6);
        assertEquals(TyrantTuning.CLEAVE_KNOCKBACK_HORIZONTAL, Math.hypot(thrown.getX(), thrown.getZ()), 1e-6);
        assertTrue(alice.getFireTicks() >= TyrantTuning.CLEAVE_BURN_TICKS, "the cinders set her alight");
        assertEquals("cleave_hit", body(boss).rig().pose());
        assertTrue(effects.sounds.contains(Sound.ENTITY_GENERIC_EXPLODE));
    }

    @Test
    void theArcIsDrawnInOrangeForTheWholeWarningNotJustAtTheStart() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack cleave = CLEAVE.start(ctx(boss));

        for (int tick = 1; tick < TyrantTuning.cleaveWarnTicks(Tier.NORMAL); tick++) {
            int before = effects.dust.size();
            cleave.tick();
            if (tick % 2 == 0) {
                assertTrue(effects.dust.size() > before, "a frame is drawn on tick " + tick);
            }
        }
        assertTrue(effects.dust.stream().anyMatch(d -> d.color().getRed() == 240 && d.color().getGreen() == 120),
                "the arc itself is cinder orange");
    }

    @Test
    void stepsBehindTheBossBeyondTheReachOrOutsideTheArcAvoidIt() {
        LivingEntity boss = spawn(Tier.NORMAL);
        alice.teleport(at(0, 64, 3));                         // dead ahead, the nearest, so the heading is +Z
        PlayerMock behind = player("Behind", 0, 64, -3);
        PlayerMock beyond = player("Beyond", 0, 64, 7.6);     // past the 7 block reach
        PlayerMock aside = player("Aside", 4 * Math.sin(Math.toRadians(56)), 64, 4 * Math.cos(Math.toRadians(56)));
        PlayerMock inside = player("Inside", 4 * Math.sin(Math.toRadians(44)), 64, 4 * Math.cos(Math.toRadians(44)));
        RunningAttack cleave = CLEAVE.start(ctx(boss));

        run(cleave, 100);

        assertEquals(20.0 - HIT, alice.getHealth(), 1e-6, "front");
        assertTrue(inside.getHealth() < 20.0, "44 degrees off the heading is inside the 50 degree half angle");
        assertEquals(20.0, aside.getHealth(), "56 degrees off the heading is outside it");
        assertEquals(20.0, behind.getHealth(), "stepping behind the boss avoids it");
        assertEquals(20.0, beyond.getHealth(), "so does standing past its reach");
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void theCleaveLandsOnTheWarningTimeOfItsTier(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack cleave = CLEAVE.start(ctx(boss));

        int landed = runUntil(cleave, () -> alice.getHealth() < 20.0, 100);

        assertEquals(new int[] {28, 24, 20}[tier.ordinal()], landed, tier + " warning");
    }

    @Test
    void aWiderTierCatchesWhatANormalCleaveMisses() {
        // 56 degrees off the heading at 4 blocks: outside Normal's 50 degree half angle, inside Heroic's 62.
        for (Tier tier : new Tier[] {Tier.NORMAL, Tier.HEROIC}) {
            LivingEntity boss = spawn(tier);
            alice.teleport(at(0, 64, 3));
            PlayerMock wide = player("Wide" + tier, 4 * Math.sin(Math.toRadians(56)), 64, 4 * Math.cos(Math.toRadians(56)));
            RunningAttack cleave = CLEAVE.start(ctx(boss));

            run(cleave, 100);

            assertEquals(tier == Tier.HEROIC, wide.getHealth() < 20.0, tier + " arc width");
            clearWorld();
            wide.teleport(at(100, 64, 100));
        }
    }

    @Test
    void aBiggerTierReachesFurther() {
        // 7.6 blocks ahead: past Normal's 7.0 reach, inside Heroic's 8.4.
        for (Tier tier : new Tier[] {Tier.NORMAL, Tier.HEROIC}) {
            LivingEntity boss = spawn(tier);
            alice.teleport(at(0, 64, 3));
            PlayerMock far = player("Far" + tier, 0, 64, 7.6);
            RunningAttack cleave = CLEAVE.start(ctx(boss));

            run(cleave, 100);

            assertEquals(tier == Tier.HEROIC, far.getHealth() < 20.0, tier + " reach");
            clearWorld();
            far.teleport(at(100, 64, 100));
        }
    }

    @Test
    void theCleaveIsTheBossDamageScaledNotAFixedNumber() throws ReflectiveOperationException {
        LivingEntity boss = spawn(Tier.NORMAL);
        MockAttributes.give(boss, Attribute.ATTACK_DAMAGE, 10.0);
        RunningAttack cleave = CLEAVE.start(ctx(boss));

        run(cleave, 100);

        assertEquals(20.0 - 10.0 * TyrantTuning.CLEAVE_DAMAGE_MULTIPLE, alice.getHealth(), 1e-6);
    }

    @Test
    void anAirbornePlayerIsStillHitBecauseABladeCannotBeJumped() {
        LivingEntity boss = spawn(Tier.NORMAL);
        airborne.add(alice.getUniqueId());
        RunningAttack cleave = CLEAVE.start(ctx(boss));

        run(cleave, 100);

        assertEquals(20.0 - HIT, alice.getHealth(), 1e-6);
    }

    // --- aiming and holding ---

    @Test
    void theBossTurnsToTheNearestFighterAtWindUpAndHoldsThatHeading() {
        LivingEntity boss = spawn(Tier.NORMAL);
        alice.teleport(at(5, 64, 0)); // due east of a boss facing south
        RunningAttack cleave = CLEAVE.start(ctx(boss));

        assertEquals(-90.0f, Location.normalizeYaw(boss.getLocation().getYaw()), 1e-3, "turned to face east");

        boss.setRotation(0f, 0f); // whatever else turns the body mid-swing
        cleave.tick();
        assertEquals(-90.0f, Location.normalizeYaw(boss.getLocation().getYaw()), 1e-3, "and held there");
    }

    @Test
    void theArcFollowsTheNewHeadingNotTheOldOne() {
        LivingEntity boss = spawn(Tier.NORMAL);
        alice.teleport(at(5, 64, 0));
        PlayerMock offTheNewHeading = player("Rear", 0, 64, 6); // in front of the boss's old heading, off its new one
        RunningAttack cleave = CLEAVE.start(ctx(boss));

        run(cleave, 100);

        assertTrue(alice.getHealth() < 20.0);
        assertEquals(20.0, offTheNewHeading.getHealth());
    }

    @Test
    void theBodyIsHeldForTheWholeAttackAndLetGoWhenItEnds() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack cleave = CLEAVE.start(ctx(boss));
        assertTrue(isHeld(boss), "rooted from the wind-up");

        int landed = runUntil(cleave, () -> alice.getHealth() < 20.0, 100);
        assertTrue(isHeld(boss), "still rooted as the blade lands");
        int finished = run(cleave, 100);

        assertEquals(TyrantTuning.CLEAVE_RECOVERY_TICKS, finished, "the recovery follows the landing (landed on " + landed + ")");
        assertFalse(isHeld(boss), "walking and melee come back afterwards");
    }

    @Test
    void cancellingMidWarningHitsNobodyAndLetsTheBodyGo() {
        LivingEntity boss = spawn(Tier.HEROIC);
        RunningAttack cleave = CLEAVE.start(ctx(boss));
        run(cleave, 10);

        cleave.cancel();
        run(cleave, 100);

        assertEquals(20.0, alice.getHealth());
        assertFalse(isHeld(boss));
    }

    // --- the follow-ups ---

    @Test
    void heroicSwingsASecondTimeAtWhoeverIsNearestThenAndNormalDoesNot() {
        LivingEntity boss = spawn(Tier.HEROIC);
        tough(alice);
        RunningAttack cleave = CLEAVE.start(ctx(boss));
        int first = TyrantTuning.cleaveWarnTicks(Tier.HEROIC);

        int landed = runUntil(cleave, () -> alice.getHealth() < 400.0, 100);
        assertEquals(first, landed);
        assertEquals(400.0 - HIT, alice.getHealth(), 1e-6);

        // Alice slips to the boss's east side before the follow-up has wound up; it is aimed there.
        alice.teleport(at(5, 64, 0));
        int second = TyrantTuning.SECOND_SWING_PAUSE_TICKS + TyrantTuning.secondSwingWarnTicks(Tier.HEROIC) - 1;
        double before = alice.getHealth();
        for (int tick = 1; tick < second; tick++) {
            cleave.tick();
            assertEquals(before, alice.getHealth(), "the follow-up has not landed on tick " + tick);
        }
        cleave.tick();

        assertEquals(before - BASE * TyrantTuning.SECOND_SWING_DAMAGE_MULTIPLE, alice.getHealth(), 1e-6,
                "the second swing lands " + second + " ticks after the first");
        assertEquals(-90.0f, Location.normalizeYaw(boss.getLocation().getYaw()), 1e-3, "and the boss turned to it");
    }

    @Test
    void theSecondSwingIsWarnedAndMissesWhoeverLeftItsArc() {
        LivingEntity boss = spawn(Tier.HEROIC);
        PlayerMock steady = player("Steady", 0, 64, 4);
        tough(alice);
        tough(steady);
        RunningAttack cleave = CLEAVE.start(ctx(boss));
        runUntil(cleave, () -> steady.getHealth() < 400.0, 100);
        // Both were in the first arc. Steady now stands square to the heading, outside the Heroic half angle,
        // and Alice stays the nearest, so the follow-up is aimed along the same heading.
        steady.teleport(at(5.5, 64, 0));
        double steadyBefore = steady.getHealth();
        int dustBefore = effects.dust.size();

        run(cleave, 100);

        assertEquals(steadyBefore, steady.getHealth(), "off to the side for the follow-up");
        assertTrue(effects.dust.size() > dustBefore, "the follow-up arc was drawn too");
    }

    @Test
    void normalHasNoSecondSwing() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack cleave = CLEAVE.start(ctx(boss));
        runUntil(cleave, () -> alice.getHealth() < 20.0, 100);
        double after = alice.getHealth();

        run(cleave, 100);

        assertEquals(after, alice.getHealth());
    }

    @Test
    void mythicSendsALineOfEmbersAheadThatLandsAfterTheArcAndCatchesWhoBackedAway() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        PlayerMock backedAway = player("Back", 0, 64, 13); // past the arc's 9.8 reach, inside the line
        PlayerMock offToTheSide = player("Side", 4, 64, 13);
        tough(alice);
        tough(backedAway);
        tough(offToTheSide);
        RunningAttack cleave = CLEAVE.start(ctx(boss));
        int impact = TyrantTuning.cleaveWarnTicks(Tier.MYTHIC);

        for (int tick = 1; tick < impact + TyrantTuning.LINE_WARN_TICKS; tick++) {
            cleave.tick();
            assertEquals(400.0, backedAway.getHealth(), "neither the arc nor the line has reached the far player (tick " + tick + ")");
        }
        cleave.tick();

        assertEquals(400.0 - BASE * TyrantTuning.LINE_DAMAGE_MULTIPLE, backedAway.getHealth(), 1e-6,
                "the line lands " + TyrantTuning.LINE_WARN_TICKS + " ticks after the arc");
        assertEquals(400.0, offToTheSide.getHealth(), "the line is narrow");
        assertTrue(backedAway.getFireTicks() >= TyrantTuning.CLEAVE_BURN_TICKS);
        assertTrue(effects.drew(Particle.FLAME));
    }

    @Test
    void theEmberLineCanBeJumped() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        PlayerMock backedAway = player("Back", 0, 64, 13);
        tough(alice);
        airborne.add(backedAway.getUniqueId());
        RunningAttack cleave = CLEAVE.start(ctx(boss));

        run(cleave, 200);

        assertEquals(20.0, backedAway.getHealth());
    }

    @Test
    void heroicAndNormalHaveNoEmberLine() {
        for (Tier tier : new Tier[] {Tier.NORMAL, Tier.HEROIC}) {
            LivingEntity boss = spawn(tier);
            PlayerMock far = player("Far" + tier, 0, 64, 13);
            RunningAttack cleave = CLEAVE.start(ctx(boss));

            run(cleave, 200);

            assertEquals(20.0, far.getHealth(), tier + " reaches no further than its arc");
            clearWorld();
            far.teleport(at(100, 64, 100));
        }
    }

    // --- the world is left alone ---

    @Test
    void nothingIsDrawnOrHitOutsideTheArea() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        boss.teleport(at(10, 64, 0));
        alice.teleport(at(10, 64, 5));
        PlayerMock outside = player("Outside", 16.5, 64, 4); // past the 30 block square, inside the arc's reach
        tough(alice);
        FightContext ctx = ctx(boss);
        RunningAttack cleave = CLEAVE.start(ctx);

        run(cleave, 200);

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

    @Test
    void embersAreParticlesAndNothingIsSpawnedOrPlacedInTheWorld() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        tough(alice);
        int entities = world.getEntities().size();
        RunningAttack cleave = CLEAVE.start(ctx(boss));

        for (int tick = 0; tick < 200; tick++) {
            cleave.tick();
            assertEquals(entities, world.getEntities().size(), "the attack spawns nothing (tick " + tick + ")");
        }

        assertTrue(effects.drew(Particle.FLAME), "the blade and the arc shed flames");
        assertTrue(effects.drew(Particle.ASH), "and ash where the blade lands");
        assertTrue(effects.drew(Particle.SMALL_FLAME), "and embers off the raised blade");
        assertEquals(org.bukkit.Material.AIR, world.getBlockAt(0, 64, 4).getType(), "no fire or lava left behind");
        assertEquals(org.bukkit.Material.AIR, world.getBlockAt(0, 64, 12).getType());
    }

    // --- the engine runs it ---

    @Test
    void thePhaseKeepsPickingFromItsPoolAndTheBossIsFreeToWalkAndMeleeBetweenAttacks() {
        LivingEntity boss = spawn(Tier.NORMAL);
        tough(alice);
        BossBrain brain = runtime.get(boss.getUniqueId()).orElseThrow();

        int starts = 0;
        int freeTicks = 0;
        boolean wasRunning = false;
        String previous = null;
        for (int tick = 0; tick < 700; tick++) {
            runtime.tick();
            boolean running = brain.currentAttackId().isPresent();
            if (running && !wasRunning) {
                starts++;
                String id = brain.currentAttackId().get();
                assertTrue(List.of(CinderCleave.ID, FlameBarrage.ID).contains(id), "the first phase's pool: " + id);
                assertFalse(id.equals(previous), "a pool of several never repeats the attack it just used");
                previous = id;
            }
            if (!running && starts > 0 && !isHeld(boss)) {
                freeTicks++;
            }
            wasRunning = running;
        }

        assertTrue(starts >= 4, "attacks keep coming: " + starts);
        assertTrue(freeTicks >= 3 * TyrantTuning.gapTicks(Tier.NORMAL, 0) / 2,
                "the AI is let go for the gap between swings: " + freeTicks);
        assertTrue(alice.getHealth() < 400.0 - 2 * HIT, "and the attacks keep landing");
    }
}
