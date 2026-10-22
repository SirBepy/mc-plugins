package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.BossBrain;
import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Sovereign's flourish blink between attacks, the {@link SovereignBlinks} ticker driven by hand. Its
 * coin flip is rigged to come up every time, so what is under test is when it may blink and where it may land.
 */
class SovereignBlinksTest extends SovereignKitTestBase {

    /** A random source whose coin flips always say yes and whose side is always the first. */
    private static final class Certain extends Random {
        private Certain() {
            super(1);
        }

        @Override
        public double nextDouble() {
            return 0.0;
        }

        @Override
        public boolean nextBoolean() {
            return true;
        }
    }

    private static int gap(Tier tier) {
        return SovereignTuning.blinkGapTicks(tier);
    }

    private static double flatBetween(Location a, Location b) {
        return flat(a.getX(), a.getZ(), b.getX(), b.getZ());
    }

    private void tick(SovereignBlinks blinks, int count) {
        for (int i = 0; i < count; i++) {
            blinks.tick();
        }
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void itBlinksAShortHopToTheSideOnlyOnceTheTiersGapHasPassed(Tier tier) {
        rng = new Certain();
        LivingEntity boss = spawn(tier);
        FightContext ctx = ctx(boss);
        alice.teleport(at(0, 64, 8));
        SovereignBlinks blinks = new SovereignBlinks(ctx);
        Location start = boss.getLocation();

        tick(blinks, gap(tier) - 1);
        assertEquals(0.0, flatBetween(start, boss.getLocation()), 1e-9, "not before the gap, however sure the coin");
        blinks.tick();

        assertEquals(SovereignTuning.BLINK_DISTANCE, flatBetween(start, boss.getLocation()), 0.01, "a short hop");
        assertEquals("blink", body(boss).rig().pose());
        assertTrue(effects.drew(org.bukkit.Particle.PORTAL), "with the puff of the blink at the landing");
        assertTrue(hasFloorUnder(boss.getLocation().getX(), boss.getLocation().getZ()));
        assertNotEquals(0.0, boss.getLocation().getX(), "to the side of the fighter it faced, not toward them");
        assertTrue(gap(Tier.NORMAL) > gap(Tier.HEROIC) && gap(Tier.HEROIC) > gap(Tier.MYTHIC));
    }

    @Test
    void itIsRareAfterABlinkItWaitsAnotherWholeGapBeforeTheNext() {
        rng = new Certain();
        LivingEntity boss = spawn(Tier.NORMAL);
        alice.teleport(at(0, 64, 8));
        SovereignBlinks blinks = new SovereignBlinks(ctx(boss));
        tick(blinks, gap(Tier.NORMAL));
        Location after = boss.getLocation();

        tick(blinks, gap(Tier.NORMAL) - 1);
        assertEquals(0.0, flatBetween(after, boss.getLocation()), 1e-9, "no second blink inside the gap");
        blinks.tick();

        assertTrue(flatBetween(after, boss.getLocation()) > 1.0, "and one when it has passed");
    }

    @Test
    void aCoinThatSaysNoMeansNoBlink() {
        rng = new Random(1) {
            @Override
            public double nextDouble() {
                return SovereignTuning.BLINK_CHANCE;
            }
        };
        LivingEntity boss = spawn(Tier.NORMAL);
        SovereignBlinks blinks = new SovereignBlinks(ctx(boss));

        tick(blinks, gap(Tier.NORMAL) * 3);

        assertEquals(0.0, boss.getLocation().getX(), 1e-9);
        assertEquals(0.0, boss.getLocation().getZ(), 1e-9);
    }

    @Test
    void itNeverBlinksDuringAnAttackOrAStaggerButDoesAsSoonAsBothAreOver() {
        rng = new Certain();
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        BossBrain brain = runtime.get(boss.getUniqueId()).orElseThrow();
        SovereignBlinks blinks = new SovereignBlinks(ctx);
        alice.teleport(at(0, 64, 8));

        // An attack is running: the opening pause, then the first attack starts.
        for (int tick = 0; tick < 200 && brain.currentAttackId().isEmpty(); tick++) {
            runtime.tick();
        }
        assertTrue(brain.currentAttackId().isPresent());
        assertTrue(ctx.attacking());
        Location where = boss.getLocation();
        tick(blinks, gap(Tier.NORMAL) + 40);
        assertEquals(0.0, flatBetween(where, boss.getLocation()), 1e-9, "not in the middle of an attack");

        ctx.stagger(30);
        assertTrue(ctx.staggered());
        runtime.tick(); // the stagger drops the attack
        assertFalse(ctx.attacking());
        tick(blinks, 20);
        assertEquals(0.0, flatBetween(where, boss.getLocation()), 1e-9, "not while staggered");
    }

    @Test
    void itBlinksWhenNoAttackIsRunningAndNoStaggerHoldsIt() {
        rng = new Certain();
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        alice.teleport(at(0, 64, 8));
        assertFalse(ctx.attacking());
        assertFalse(ctx.staggered());
        Location start = boss.getLocation();

        tick(new SovereignBlinks(ctx), gap(Tier.NORMAL));

        assertTrue(flatBetween(start, boss.getLocation()) > 1.0);
    }

    @Test
    void itNeverBlinksOntoOrNextToAFighter() {
        rng = new Certain();
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        alice.teleport(at(0, 64, 3)); // the nearest fighter, so the hop is to one side of her
        // Fighters on both of the places a hop to either side of Alice would land, farther from the boss than she is.
        PlayerMock left = player("Left", 4.1, 64, 2.87);
        PlayerMock right = player("Right", -4.1, 64, 2.87);
        SovereignBlinks blinks = new SovereignBlinks(ctx);

        tick(blinks, gap(Tier.NORMAL) * 2);

        assertEquals(0.0, boss.getLocation().getX(), 1e-9, "both sides are taken: the boss stays");
        assertEquals(0.0, boss.getLocation().getZ(), 1e-9);

        right.teleport(at(-30, 64, 30)); // out of the area: no longer a fighter
        tick(blinks, SovereignTuning.BLINK_CHECK_EVERY_TICKS);
        assertTrue(boss.getLocation().getX() < -3, "it takes the side that is free: " + boss.getLocation());
        assertTrue(flatBetween(boss.getLocation(), left.getLocation()) >= SovereignTuning.BLINK_FIGHTER_CLEARANCE);
    }

    @Test
    void acrossManyLayoutsOfFightersNoBlinkEverLandsWithinReachOfOne() {
        PlayerMock bob = player("Bob", 0, 64, 0);
        PlayerMock carol = player("Carol", 0, 64, 0);
        Random layout = new Random(7);
        for (int trial = 0; trial < 150; trial++) {
            rng = new Certain();
            LivingEntity boss = spawn(Tier.HEROIC);
            for (PlayerMock p : List.of(alice, bob, carol)) {
                p.teleport(at(layout.nextDouble() * 24 - 12, 64, layout.nextDouble() * 24 - 12));
            }
            Location start = boss.getLocation();
            SovereignBlinks blinks = new SovereignBlinks(ctx(boss));

            tick(blinks, gap(Tier.HEROIC));

            if (flatBetween(start, boss.getLocation()) > 0.5) {
                for (PlayerMock p : List.of(alice, bob, carol)) {
                    assertTrue(flatBetween(boss.getLocation(), p.getLocation()) >= SovereignTuning.BLINK_FIGHTER_CLEARANCE - 1e-6,
                            "trial " + trial + ": landed " + flatBetween(boss.getLocation(), p.getLocation()) + " from " + p.getName());
                }
            }
            clearWorld();
        }
    }

    @Test
    void itLandsOnlyOnFloorInsideTheAreaWhateverTheBossStandsNear() {
        dig(-20, 20, -20, 20);
        floor(-8, 8, -8, 8);
        alice.teleport(at(0, 64, 0));
        for (int trial = 0; trial < 60; trial++) {
            rng = new Certain();
            LivingEntity boss = fight.spawn(at(7, 64, 7), Tier.NORMAL).orElseThrow();
            alice.teleport(at(-3 + trial % 5, 64, -3));
            SovereignBlinks blinks = new SovereignBlinks(ctx(boss));

            tick(blinks, gap(Tier.NORMAL));

            assertTrue(hasFloorUnder(boss.getLocation().getX(), boss.getLocation().getZ()), "trial " + trial + ": " + boss.getLocation());
            assertTrue(ctx(boss).area().contains(boss.getLocation()));
            clearWorld();
        }
    }

    @Test
    void withNoFighterInTheAreaOrNoFloorToLandOnItStaysPut() {
        rng = new Certain();
        LivingEntity boss = spawn(Tier.NORMAL);
        SovereignBlinks blinks = new SovereignBlinks(ctx(boss));
        alice.teleport(at(100, 64, 100));
        tick(blinks, gap(Tier.NORMAL));
        assertEquals(0.0, boss.getLocation().getX(), 1e-9, "nobody to engage");

        alice.teleport(at(0, 64, 8));
        dig(-20, 20, -20, 20);
        floor(0, 0, 0, 0); // a single block under the boss: more than a landing search reaches from a hop away
        tick(blinks, SovereignTuning.BLINK_CHECK_EVERY_TICKS * 3);
        assertEquals(0.0, boss.getLocation().getX(), 1e-9, "no floor a hop away");
    }

    @Test
    void theRealFightBlinksNowAndThenOnItsOwnBetweenAttacksAndOnlyOnGround() {
        rng = new Certain();
        LivingEntity boss = spawn(Tier.NORMAL);
        tough(alice);
        alice.teleport(at(0, 64, 8));
        Location last = boss.getLocation();
        int blinks = 0;

        for (int tick = 0; tick < 2400; tick++) {
            alice.setHealth(alice.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue());
            runtime.tick();
            Location now = boss.getLocation();
            if (flatBetween(last, now) > 2.0) {
                blinks++;
                assertTrue(hasFloorUnder(now.getX(), now.getZ()));
                assertTrue(SovereignKit.landing(ctx(boss), now).isPresent());
            }
            last = now;
        }

        assertTrue(blinks >= 1, "at least one flourish in two minutes of fighting");
    }
}
