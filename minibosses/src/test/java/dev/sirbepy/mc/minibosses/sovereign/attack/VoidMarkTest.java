package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.kit.MockAttributes;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.rig.RigMath;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Void Mark, run on its own against the real fight's context. */
class VoidMarkTest extends SovereignKitTestBase {

    private static final double HIT = BASE * SovereignTuning.MARK_DAMAGE_MULTIPLE;
    private static final Color GLYPH = Color.fromRGB(150, 60, 220);
    private static final Color LOCKED = Color.fromRGB(215, 90, 255);

    private static int warnTicks(Tier tier) {
        return SovereignTuning.MARK_WINDUP_TICKS + SovereignTuning.markFollowTicks(tier) + SovereignTuning.markLockTicks(tier);
    }

    // --- the warning ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void nothingHurtsUntilTheWholeWarningHasRunAndThenTheMarkedCircleDetonatesOnTheTick(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack mark = MARK.start(ctx(boss));

        int landed = runUntil(mark, () -> alice.getHealth() < 20.0, 300);

        assertEquals(warnTicks(tier), landed, tier + ": windup, then the glyph follows, then the locked beat");
        assertEquals(20.0 - HIT, alice.getHealth(), 1e-6);
    }

    @Test
    void theArmIsThrustThenTheOrbIsFlungFromTheOrbAnchorOfTheHitPose() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack mark = MARK.start(ctx(boss));
        assertEquals("mark_windup", body(boss).rig().pose());

        ticks(mark, SovereignTuning.MARK_WINDUP_TICKS);

        assertEquals("mark_hit", body(boss).rig().pose());
        Location feet = at(0, 64, 0);
        Location orb = RigMath.anchor(def, Tier.NORMAL, "mark_hit", "orb_r", feet);
        assertTrue(motes(Particle.PORTAL).stream().anyMatch(m -> Math.abs(m.x() - orb.getX()) < 1e-6
                && Math.abs(m.y() - orb.getY()) < 1e-6 && Math.abs(m.z() - orb.getZ()) < 1e-6),
                "the flight starts at the orb " + orb);
        assertTrue(effects.sounds.contains(Sound.ENTITY_ENDER_EYE_LAUNCH));
    }

    @Test
    void theGlyphFollowsTheMarkedFighterAndTheCircleLocksWhereTheyStandAtTheEndOfTheFollow() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack mark = MARK.start(ctx(boss));
        ticks(mark, SovereignTuning.MARK_WINDUP_TICKS + 4);
        alice.teleport(at(8, 64, 5));
        effects.clear();
        ticks(mark, 4);

        assertTrue(effects.dust.stream().anyMatch(d -> d.color().equals(GLYPH)), "the glyph is drawn while it follows");
        assertTrue(effects.dust.stream().filter(d -> d.color().equals(GLYPH))
                .allMatch(d -> flat(d.x(), d.z(), 8, 5) <= SovereignTuning.MARK_RADIUS + 1e-6),
                "and it is under her now, not where she stood when it was thrown");

        effects.clear();
        ticks(mark, SovereignTuning.markFollowTicks(Tier.NORMAL) - 8 + 1);
        assertTrue(effects.dust.stream().anyMatch(d -> d.color().equals(LOCKED)), "the locked circle is drawn");
        assertTrue(effects.dust.stream().filter(d -> d.color().equals(LOCKED))
                .allMatch(d -> flat(d.x(), d.z(), 8, 5) <= SovereignTuning.MARK_RADIUS + 1e-6),
                "locked where she was when the follow ended");
    }

    @Test
    void theLockedCircleIsDrawnForTheWholeFinalBeat() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack mark = MARK.start(ctx(boss));
        ticks(mark, SovereignTuning.MARK_WINDUP_TICKS + SovereignTuning.markFollowTicks(Tier.NORMAL));

        for (int tick = 1; tick < SovereignTuning.markLockTicks(Tier.NORMAL); tick++) {
            int before = effects.dust.size();
            mark.tick();
            if (tick % 2 == 0) {
                assertTrue(effects.dust.size() > before, "a frame is drawn on tick " + tick + " of the final beat");
            }
            assertEquals(20.0, alice.getHealth(), "and nothing has landed");
        }
    }

    // --- dodging, and what the circle hurts ---

    @Test
    void stepsOutOfTheLockedCircleInTheFinalBeatAvoidsItAndWhoeverStandsInItIsHurtInstead() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack mark = MARK.start(ctx(boss));
        ticks(mark, SovereignTuning.MARK_WINDUP_TICKS);
        // Joins after the marks were thrown, so Bob is nobody's mark: any hurt he takes is the circle's alone.
        PlayerMock bob = player("Bob", 12, 64, -12);
        ticks(mark, SovereignTuning.markFollowTicks(Tier.NORMAL));

        alice.teleport(at(-10, 64, 5));   // out of the circle that just locked at (0, 5)
        bob.teleport(at(0, 64, 5));       // into it

        run(mark, 100);

        assertEquals(20.0, alice.getHealth(), "the marked fighter who left is unharmed");
        assertEquals(20.0 - HIT, bob.getHealth(), 1e-6, "the circle hurts whoever stands in it");
    }

    @Test
    void justOutsideTheRadiusIsSafeAndJustInsideIsNot() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack mark = MARK.start(ctx(boss));
        ticks(mark, SovereignTuning.MARK_WINDUP_TICKS);
        PlayerMock outside = player("Outside", 0 + SovereignTuning.MARK_RADIUS + 0.2, 64, 5);
        PlayerMock inside = player("Inside", 0 - SovereignTuning.MARK_RADIUS + 0.2, 64, 5);
        alice.teleport(at(0, 64, 5));
        // Marked fighters stay put; the two newcomers were not marked, so they only meet the circle.
        run(mark, 300);

        assertEquals(20.0 - HIT, alice.getHealth(), 1e-6);
        assertEquals(20.0, outside.getHealth());
        assertEquals(20.0 - HIT, inside.getHealth(), 1e-6);
    }

    @Test
    void aFighterInTwoOverlappingCirclesIsHurtOnce() {
        PlayerMock bob = player("Bob", 1, 64, 5);
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack mark = MARK.start(ctx(boss));

        run(mark, 300);

        assertEquals(20.0 - HIT, alice.getHealth(), 1e-6);
        assertEquals(20.0 - HIT, bob.getHealth(), 1e-6);
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void moreFightersThanTheCapAreNotAllMarked(Tier tier) {
        LivingEntity boss = spawn(tier);
        int cap = SovereignTuning.markCap(tier);
        List<PlayerMock> fighters = new ArrayList<>(List.of(alice));
        alice.teleport(at(-12, 64, -12));
        for (int k = 1; k < cap + 2; k++) {
            fighters.add(player("F" + k, -12 + 8 * (k % 4), 64, -12 + 8 * (k / 4)));
        }
        fighters.forEach(SovereignKitTestBase::tough);
        RunningAttack mark = MARK.start(ctx(boss));

        runUntil(mark, () -> fighters.stream().anyMatch(VoidMarkTest::lostSomething), 300);

        long hit = fighters.stream().filter(VoidMarkTest::lostSomething).count();
        assertEquals(cap, hit, tier + ": " + fighters.size() + " fighters, the cap is " + cap);
    }

    @Test
    void aFighterWhoLeavesTheFightIsNotMarkedAnyMore() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack mark = MARK.start(ctx(boss));
        ticks(mark, SovereignTuning.MARK_WINDUP_TICKS + 3);

        alice.teleport(at(100, 64, 100)); // far outside the fight area

        assertTrue(run(mark, 300) > 0, "the attack still finishes");
        assertEquals(20.0, alice.getHealth());
    }

    @Test
    void theMarkIsTheBossDamageScaledNotAFixedNumber() throws ReflectiveOperationException {
        LivingEntity boss = spawn(Tier.NORMAL);
        MockAttributes.give(boss, Attribute.ATTACK_DAMAGE, 18.0);
        RunningAttack mark = MARK.start(ctx(boss));

        run(mark, 300);

        assertEquals(20.0 - 18.0 * SovereignTuning.MARK_DAMAGE_MULTIPLE, alice.getHealth(), 1e-6);
    }

    @Test
    void aJumpingPlayerIsStillHitBecauseAMarkIsDodgedByLeavingIt() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack mark = MARK.start(ctx(boss));
        airborne.add(alice.getUniqueId());

        run(mark, 300);

        assertEquals(20.0 - HIT, alice.getHealth(), 1e-6);
    }

    // --- debuffs by tier ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void aCaughtFighterIsSlowedAndHeroicAndMythicAlsoWeakenedButNeverBlindedOrLifted(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack mark = MARK.start(ctx(boss));
        assertNull(alice.getPotionEffect(PotionEffectType.SLOWNESS));

        runUntil(mark, () -> alice.getHealth() < 20.0, 300);

        PotionEffect slow = alice.getPotionEffect(PotionEffectType.SLOWNESS);
        assertNotNull(slow);
        assertEquals(SovereignTuning.markSlowAmplifier(tier), slow.getAmplifier());
        assertEquals(SovereignTuning.MARK_SLOW_TICKS, slow.getDuration());
        assertEquals(tier != Tier.NORMAL, alice.hasPotionEffect(PotionEffectType.WEAKNESS));
        assertFalse(alice.hasPotionEffect(PotionEffectType.BLINDNESS));
        assertFalse(alice.hasPotionEffect(PotionEffectType.LEVITATION));
        assertFalse(alice.hasPotionEffect(PotionEffectType.NAUSEA));
        assertFalse(alice.hasPotionEffect(PotionEffectType.DARKNESS));
    }

    @Test
    void aFighterWhoDodgedIsNotDebuffed() {
        LivingEntity boss = spawn(Tier.HEROIC);
        RunningAttack mark = MARK.start(ctx(boss));
        ticks(mark, SovereignTuning.MARK_WINDUP_TICKS + SovereignTuning.markFollowTicks(Tier.HEROIC));

        alice.teleport(at(-10, 64, 5));
        run(mark, 300);

        assertTrue(alice.getActivePotionEffects().isEmpty());
    }

    // --- the chained mark ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void theNearestOtherFighterIsMarkedInTurnFromHeroicAndNotOnNormal(Tier tier) {
        PlayerMock bob = player("Bob", 10, 64, 5);
        alice.teleport(at(-10, 64, 5));
        tough(alice);
        tough(bob);
        LivingEntity boss = spawn(tier);
        RunningAttack mark = MARK.start(ctx(boss));
        int firstHit = warnTicks(tier);

        ticks(mark, firstHit);
        assertEquals(HIT, lost(alice), 1e-6, "everyone is hurt by their own mark first");
        assertEquals(HIT, lost(bob), 1e-6);
        ticks(mark, SovereignTuning.CHAIN_FOLLOW_TICKS + SovereignTuning.markLockTicks(tier) - 1);
        assertEquals(HIT, lost(alice), 1e-6, "the chained marks have not landed yet");

        mark.tick();
        double chained = SovereignTuning.CHAIN_DAMAGE_MULTIPLE * BASE;
        double expected = tier == Tier.NORMAL ? HIT : HIT + chained;
        assertEquals(expected, lost(alice), 1e-6, tier + " second hit on the tick the chained circle lands");
        assertEquals(expected, lost(bob), 1e-6);
    }

    @Test
    void chainedMarksAreCappedWhateverNumberOfMarksDetonate() {
        // Pairs standing 8 apart and 4 apart: each fighter's nearest other is its partner, so no two chains share a target.
        List<PlayerMock> fighters = List.of(alice, player("B", -4, 64, 0), player("C", 10, 64, 0), player("D", 14, 64, 0));
        alice.teleport(at(-12, 64, 0));
        fighters.forEach(SovereignKitTestBase::tough);
        LivingEntity boss = spawn(Tier.HEROIC);
        RunningAttack mark = MARK.start(ctx(boss));

        run(mark, 600);

        double total = fighters.stream().mapToDouble(SovereignKitTestBase::lost).sum();
        double expected = 4 * HIT + SovereignTuning.chainCap(Tier.HEROIC) * SovereignTuning.CHAIN_DAMAGE_MULTIPLE * BASE;
        assertEquals(expected, total, 1e-6, "four primary marks and exactly " + SovereignTuning.chainCap(Tier.HEROIC) + " chained ones");
    }

    @Test
    void aLoneFighterHasNoOneToChainTo() {
        tough(alice);
        LivingEntity boss = spawn(Tier.MYTHIC);
        RunningAttack mark = MARK.start(ctx(boss));

        run(mark, 600);

        assertEquals(HIT, lost(alice), 1e-6, "one mark, and no chain");
    }

    // --- Mythic's void pockets ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void onlyMythicLeavesAVoidPocketWhereTheMarkDetonated(Tier tier) {
        LivingEntity boss = spawn(tier);
        FightContext ctx = ctx(boss);
        RunningAttack mark = MARK.start(ctx);

        runUntil(mark, () -> alice.getHealth() < 20.0, 300);

        assertEquals(tier == Tier.MYTHIC ? 1 : 0, VoidPatches.of(ctx).count());
    }

    @Test
    void aPocketHurtsOnlyWhoeverLingersInItAfterAGraceAndThenGoesOut() {
        tough(alice);
        LivingEntity boss = spawn(Tier.MYTHIC);
        FightContext ctx = ctx(boss);
        RunningAttack mark = MARK.start(ctx);
        ticks(mark, SovereignTuning.MARK_WINDUP_TICKS);
        PlayerMock edge = player("Edge", 2.3, 64, 5);   // inside the mark's circle, outside the smaller pocket
        tough(edge);
        runUntil(mark, () -> lost(alice) > 0, 300);
        VoidPatches patches = VoidPatches.of(ctx);
        double afterBlast = lost(alice);
        assertEquals(HIT, afterBlast, 1e-6);
        assertEquals(HIT, lost(edge), 1e-6, "the blast reached the edge fighter");

        for (int tick = 1; tick < SovereignTuning.POCKET_HIT_EVERY_TICKS; tick++) {
            patches.tick();
        }
        assertEquals(afterBlast, lost(alice), 1e-6, "no damage in the grace before the first tick");

        for (int tick = 0; tick < 100; tick++) {
            patches.tick();
        }
        int hits = SovereignTuning.POCKET_LIFE_TICKS / SovereignTuning.POCKET_HIT_EVERY_TICKS - 1;
        assertEquals(afterBlast + hits * SovereignTuning.POCKET_DAMAGE_MULTIPLE * BASE, lost(alice), 1e-6,
                "a few damage ticks while it lasts");
        assertEquals(HIT, lost(edge), 1e-6, "the pocket is smaller than the circle that made it");
        assertEquals(0, patches.count(), "and it goes out on its own");
    }

    @Test
    void thePocketIsDrawnForItsWholeLifeAndEndsWithTheFight() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        FightContext ctx = ctx(boss);
        RunningAttack mark = MARK.start(ctx);
        runUntil(mark, () -> alice.getHealth() < 20.0, 300);
        VoidPatches patches = VoidPatches.of(ctx);
        effects.clear();

        for (int tick = 0; tick < 30; tick++) {
            patches.tick();
        }
        assertTrue(effects.drew(Particle.PORTAL), "drawn while it burns");

        runtime.end(boss.getUniqueId(), "test");
        assertEquals(0, patches.count(), "the fight ending closes it");
    }

    // --- the body, cleanup ---

    @Test
    void theBodyIsHeldThroughTheWholeAttackAndLetGoWhenItIsDone() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack mark = MARK.start(ctx(boss));
        assertTrue(isHeld(boss));

        int ticks = run(mark, 300);

        assertTrue(ticks > warnTicks(Tier.NORMAL), "the recovery is part of the attack");
        assertFalse(isHeld(boss));
    }

    @Test
    void theBossTurnsToTheNearestFighterAndKeepsFacingItThroughTheAttack() {
        alice.teleport(at(-5, 64, 0));
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack mark = MARK.start(ctx(boss));

        ticks(mark, 20);

        assertEquals(90f, boss.getLocation().getYaw(), 0.01, "west, where she stands");
    }

    @ParameterizedTest
    @EnumSource(value = Tier.class)
    void cancellingAtAnyPointStopsEverythingAndLeavesNothingBehind(Tier tier) {
        int[] cancelAt = {SovereignTuning.MARK_WINDUP_TICKS - 2, SovereignTuning.MARK_WINDUP_TICKS + 5,
                warnTicks(tier) - 3};
        for (int at : cancelAt) {
            LivingEntity boss = spawn(tier);
            FightContext ctx = ctx(boss);
            int entities = ctx.entities().count();
            RunningAttack mark = MARK.start(ctx);
            ticks(mark, at);

            mark.cancel();
            if (at >= SovereignTuning.MARK_WINDUP_TICKS) {
                ticks(mark, 300); // a cast that was already thrown has strikes that must not land
            }

            assertEquals(20.0, alice.getHealth(), tier + " cancelled at " + at);
            assertEquals(entities, ctx.entities().count(), "the attack spawns no entities");
            assertEquals(0, VoidPatches.of(ctx).count());
            assertFalse(isHeld(boss), "and the body is let go");
            clearWorld();
        }
    }

    @Test
    void anAttackThatNeverSpawnsAnythingLeavesTheEntityCountAsItWasWhenItEnds() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        FightContext ctx = ctx(boss);
        int entities = ctx.entities().count();

        run(MARK.start(ctx), 600);

        assertEquals(entities, ctx.entities().count());
    }

    private static boolean lostSomething(PlayerMock player) {
        return lost(player) > 0;
    }
}
