package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.kit.ScriptedTeleport;
import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Sovereign's ground rules: nothing it places, lands or pulls is ever outside the fight area or over a
 * gap in the floor. The floor here is a real block floor with holes dug in it.
 */
class SovereignKitTest extends SovereignKitTestBase {

    private FightContext fightContext() {
        return ctx(spawn(Tier.NORMAL));
    }

    // --- standable ground ---

    @Test
    void groundIsStandableOnlyInsideTheAreaAndOnlyWithABlockUnderIt() {
        FightContext ctx = fightContext();
        dig(4, 6, 4, 6);

        assertTrue(SovereignKit.standableUnder(ctx, at(2.5, 64, 2.5)).isPresent());
        assertEquals(64.0, SovereignKit.standableUnder(ctx, at(2.5, 64, 2.5)).orElseThrow().getY());
        assertTrue(SovereignKit.standableUnder(ctx, at(5.5, 64, 5.5)).isEmpty(), "a hole in the floor");
        assertTrue(SovereignKit.standableUnder(ctx, at(18, 64, 0)).isEmpty(), "floor, but outside the 30 block square");
    }

    @Test
    void aRandomSpotIsNeverOverAHoleNorOutsideTheAreaNorTooCloseToAnother() {
        FightContext ctx = fightContext();
        dig(-3, 12, -3, 12);
        List<Location> placed = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            Optional<Location> spot = SovereignKit.randomStandable(ctx, at(2, 64, 2), 14, placed, 5.0);
            if (spot.isEmpty()) {
                continue;
            }
            Location at = spot.get();
            assertTrue(ctx.area().contains(at), "inside the area: " + at);
            assertTrue(hasFloorUnder(at.getX(), at.getZ()), "over floor: " + at);
            for (Location other : placed) {
                assertTrue(flat(at.getX(), at.getZ(), other.getX(), other.getZ()) >= 5.0, "spacing kept");
            }
            placed.add(at);
            if (placed.size() >= 4) {
                placed.clear();
            }
        }
    }

    @Test
    void aSpotThatCannotBePlacedIsLeftOutNotKeptOverTheVoid() {
        FightContext ctx = fightContext();
        dig(-20, 20, -20, 20);

        assertTrue(SovereignKit.randomStandable(ctx, at(0, 64, 0), 10, List.of(), 0).isEmpty());
    }

    // --- landings and the scripted blink ---

    @Test
    void aLandingOverAHoleIsMovedToTheNearestFloorAndOneWithNoFloorNearIsRefused() {
        FightContext ctx = fightContext();
        dig(4, 6, 4, 6);

        Location landing = SovereignKit.landing(ctx, at(5.5, 64, 5.5)).orElseThrow();
        assertTrue(hasFloorUnder(landing.getX(), landing.getZ()), "never over the hole: " + landing);
        assertTrue(flat(5.5, 5.5, landing.getX(), landing.getZ()) <= SovereignTuning.LANDING_SEARCH_RADIUS);

        dig(-20, 20, -20, 20);
        assertTrue(SovereignKit.landing(ctx, at(0, 64, 0)).isEmpty(), "no floor within reach");
    }

    @Test
    void aLandingWantedOutsideTheAreaIsBroughtBackInside() {
        FightContext ctx = fightContext();

        Location landing = SovereignKit.landing(ctx, at(60, 64, 0)).orElseThrow();

        assertTrue(ctx.area().contains(landing), "inside: " + landing);
        assertTrue(hasFloorUnder(landing.getX(), landing.getZ()));
    }

    @Test
    void aBlinkMovesTheBossToTheLandingPlaysTheBlinkPoseAndLeavesNoMarkerBehind() {
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);

        boolean blinked = SovereignKit.blink(ctx, at(8.5, 64, 6.5));

        assertTrue(blinked);
        assertEquals(8.5, boss.getLocation().getX(), 1e-6);
        assertEquals(6.5, boss.getLocation().getZ(), 1e-6);
        assertEquals("blink", body(boss).rig().pose());
        assertTrue(effects.sounds.contains(Sound.ENTITY_ENDERMAN_TELEPORT));
        assertTrue(effects.drew(Particle.PORTAL));
        assertFalse(ScriptedTeleport.is(plugin, boss), "the marker is cleared once the teleport is done");
    }

    @Test
    void aBlinkOverTheVoidDoesNotHappen() {
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        Location before = boss.getLocation();
        dig(-20, 20, -20, 20);

        assertFalse(SovereignKit.blink(ctx, at(8, 64, 8)));

        assertEquals(before.getX(), boss.getLocation().getX());
        assertEquals(before.getZ(), boss.getLocation().getZ());
    }

    @Test
    void aBlinkIsTheOneTeleportOfTheBossThatTheFightLetsThrough() {
        LivingEntity boss = spawn(Tier.NORMAL);
        List<EntityTeleportEvent> seen = new ArrayList<>();
        Location from = boss.getLocation();
        Location to = at(3, 64, 3);

        ScriptedTeleport.run(plugin, boss, () -> {
            EntityTeleportEvent scripted = new EntityTeleportEvent(boss, from, to);
            server.getPluginManager().callEvent(scripted);
            seen.add(scripted);
        });
        EntityTeleportEvent vanilla = new EntityTeleportEvent(boss, from, to);
        server.getPluginManager().callEvent(vanilla);

        assertFalse(seen.get(0).isCancelled(), "the fight's own blink");
        assertTrue(vanilla.isCancelled(), "the Enderman's own teleport");
    }

    // --- pulls ---

    @Test
    void aPullMovesAFighterTowardTheCentreByAtMostTheCapAndNeverPastIt() {
        FightContext ctx = fightContext();
        Location centre = at(0.5, 64, 0.5);

        Location far = SovereignKit.pullDestination(ctx, at(10.5, 64, 0.5), centre, 99).orElseThrow();
        assertEquals(10.5 - SovereignTuning.PULL_STEP_MAX, far.getX(), 1e-6, "capped, whatever the caller asks");
        assertEquals(0.5, far.getZ(), 1e-6);

        Location near = SovereignKit.pullDestination(ctx, at(2.0, 64, 0.5), centre, 99).orElseThrow();
        assertEquals(0.5, near.getX(), 1e-6, "a short distance goes to the centre and no further");

        Location small = SovereignKit.pullDestination(ctx, at(10.5, 64, 0.5), centre, 1.0).orElseThrow();
        assertEquals(9.5, small.getX(), 1e-6, "a smaller ask than the cap is kept");
    }

    @Test
    void aFighterAlreadyAtTheCentreIsNotPulled() {
        FightContext ctx = fightContext();

        assertTrue(SovereignKit.pullDestination(ctx, at(0.6, 64, 0.5), at(0.5, 64, 0.5), 2.5).isEmpty());
    }

    @Test
    void aPullTowardAnEdgeIsShortenedUntilItStaysInsideTheArea() {
        FightContext ctx = fightContext();
        // The area ends at x = 15; a centre beyond it pulls toward the edge.
        Location from = at(14.0, 64, 0.5);
        Location centreOutside = at(40.0, 64, 0.5);

        Optional<Location> to = SovereignKit.pullDestination(ctx, from, centreOutside, 2.5);

        assertTrue(to.isPresent());
        assertTrue(ctx.area().contains(to.get()), "never out of the area: " + to.get());
        assertTrue(to.get().getX() - from.getX() <= SovereignTuning.PULL_STEP_MAX / 2 + 1e-6,
                "halved because the full step left the area: " + to.get());
    }

    @Test
    void aPullIsSkippedWhenEveryShortenedStepStillLeavesTheArea() {
        FightContext ctx = fightContext();
        Location from = at(14.99, 64, 0.5);

        // Even an eighth of the step crosses the edge from here.
        assertTrue(SovereignKit.pullDestination(ctx, from, at(40.0, 64, 0.5), 2.5).isEmpty());
    }

    @Test
    void aPullNeverCarriesAFighterAcrossAGapInTheFloor() {
        FightContext ctx = fightContext();
        dig(5, 5, -3, 3); // a one block chasm between the fighter and the centre
        Location from = at(7.5, 64, 0.5);
        Location centre = at(3.5, 64, 0.5);

        Optional<Location> to = SovereignKit.pullDestination(ctx, from, centre, 2.5);

        assertTrue(to.isEmpty() || hasFloorUnder(to.get().getX(), to.get().getZ()), "never onto the chasm");
        assertTrue(to.isEmpty() || to.get().getX() > 5.99, "and never past it: " + to);
    }

    @Test
    void aPullTowardAHoleIsShortenedToStayOnTheFloorAndNeverOntoTheHole() {
        FightContext ctx = fightContext();
        dig(8, 12, -3, 3);
        alice.teleport(at(13.5, 64, 0.5));

        boolean pulled = SovereignKit.pull(ctx, alice, at(5.5, 64, 0.5), 2.5);

        assertTrue(pulled);
        assertTrue(hasFloorUnder(alice.getLocation().getX(), alice.getLocation().getZ()), "still on the floor");
        assertTrue(13.5 - alice.getLocation().getX() < SovereignTuning.PULL_STEP_MAX, "shorter than the full step");
    }

    @Test
    void aPullWithNoFloorAnywhereAlongItIsRefusedAndTheFighterStaysPut() {
        FightContext ctx = fightContext();
        dig(-20, 20, -20, 20);
        floor(14, 14, -3, 3);
        alice.teleport(at(14.2, 64, 0.5));

        boolean pulled = SovereignKit.pull(ctx, alice, at(5.5, 64, 0.5), 2.5);

        assertFalse(pulled, "a one block ledge: every shortened step lands on the void");
        assertEquals(14.2, alice.getLocation().getX(), 1e-6);
    }

    @Test
    void aPullMovesTheFighterAndKeepsWhereTheyAreLooking() {
        FightContext ctx = fightContext();
        alice.teleport(new Location(world, 8.5, 64, 0.5, 90f, 10f));

        boolean pulled = SovereignKit.pull(ctx, alice, at(0.5, 64, 0.5), 2.5);

        assertTrue(pulled);
        assertEquals(6.0, alice.getLocation().getX(), 1e-6);
        assertEquals(90f, alice.getLocation().getYaw());
        assertEquals(10f, alice.getLocation().getPitch());
    }

    // --- pushes ---

    @Test
    void aPushMovesAFighterAwayFromTheCentreByAtMostTheCapAndNeverMore() {
        FightContext ctx = fightContext();
        Location centre = at(0.5, 64, 0.5);

        Location far = SovereignKit.pushDestination(ctx, at(2.0, 64, 0.5), centre, 99).orElseThrow();
        assertEquals(2.0 + SovereignTuning.PUSH_STEP_MAX, far.getX(), 1e-6, "capped, whatever the caller asks");
        assertEquals(0.5, far.getZ(), 1e-6);

        Location small = SovereignKit.pushDestination(ctx, at(2.0, 64, 0.5), centre, 1.0).orElseThrow();
        assertEquals(3.0, small.getX(), 1e-6, "a smaller ask than the cap is kept");
    }

    @Test
    void aFighterExactlyOnTheCentreIsPushedOneWayAndNotLeftOutNorMovedFurtherThanTheCap() {
        FightContext ctx = fightContext();

        Location to = SovereignKit.pushDestination(ctx, at(0.5, 64, 0.5), at(0.5, 64, 0.5), 99).orElseThrow();

        assertEquals(SovereignTuning.PUSH_STEP_MAX, flat(0.5, 0.5, to.getX(), to.getZ()), 1e-6);
    }

    @Test
    void aPushTowardAnEdgeIsShortenedUntilItStaysInsideTheAreaAndSkippedWhenNoneFits() {
        FightContext ctx = fightContext();
        Location centre = at(5.0, 64, 0.5);

        Location near = SovereignKit.pushDestination(ctx, at(14.0, 64, 0.5), centre, 99).orElseThrow();
        assertTrue(ctx.area().contains(near), "never out of the area: " + near);
        assertTrue(near.getX() - 14.0 < SovereignTuning.PUSH_STEP_MAX, "halved because the full step left the area");

        assertTrue(SovereignKit.pushDestination(ctx, at(14.99, 64, 0.5), centre, 99).isEmpty(),
                "right at the edge every shortened step still leaves it");
    }

    @Test
    void aPushNeverCarriesAFighterOverAHoleOrAcrossAGap() {
        FightContext ctx = fightContext();
        dig(10, 14, -3, 3);
        alice.teleport(at(8.5, 64, 0.5));

        boolean pushed = SovereignKit.push(ctx, alice, at(5.5, 64, 0.5), 99);

        assertTrue(!pushed || hasFloorUnder(alice.getLocation().getX(), alice.getLocation().getZ()), "still on the floor");
        assertTrue(alice.getLocation().getX() < 10, "and short of the hole: " + alice.getLocation());
    }

    // --- safe discs and blinks near fighters ---

    @Test
    void aDiscIsStandableOnlyWhollyInsideTheAreaAndWithGroundUnderItsMiddleAndRim() {
        FightContext ctx = fightContext();
        dig(6, 6, 0, 0); // one block of void in the rim of a disc about (4.5, 0.5) of radius 2

        assertTrue(SovereignKit.standableDisc(ctx, at(0.5, 64, 0.5), 2.0));
        assertFalse(SovereignKit.standableDisc(ctx, at(4.5, 64, 0.5), 2.0), "a hole in the rim");
        assertFalse(SovereignKit.standableDisc(ctx, at(14.0, 64, 0.5), 2.0), "the rim reaches past the edge of the area");
        dig(-1, 1, -1, 1);
        assertFalse(SovereignKit.standableDisc(ctx, at(0.5, 64, 0.5), 2.0), "no ground under the middle");
    }

    @Test
    void aBlinkNeverPutsTheBossInsideAFighterButLandsClearOfThem() {
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        alice.teleport(at(8.5, 64, 6.5));

        assertFalse(SovereignKit.blink(ctx, at(8.5, 64, 6.5)), "onto a fighter");
        assertFalse(SovereignKit.blink(ctx, at(8.5 + SovereignTuning.BLINK_BODY_CLEARANCE - 0.2, 64, 6.5)), "into one's body");
        assertEquals(0.0, boss.getLocation().getX(), 1e-9, "the boss stayed where it was");
        assertTrue(SovereignKit.blink(ctx, at(8.5 + SovereignTuning.BLINK_BODY_CLEARANCE + 0.2, 64, 6.5)), "just clear of them");
    }
}
