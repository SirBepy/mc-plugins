package dev.sirbepy.mc.minibosses.tyrant.attack;

import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The cleave that may turn into a stomp, run on its own against the real fight's context. */
class CleaveStompComboTest extends TyrantKitTestBase {

    private static final CleaveStompCombo COMBO = new CleaveStompCombo(new CinderCleave(), new InfernalPillars());

    /** One run of the combo to its end: the poses the body played, in order, and whether the stomp's pillars erupted. */
    private record Run(List<String> poses, boolean pillars, boolean heldThroughout, boolean released) {
    }

    private Run runOnce(LivingEntity boss) {
        RunningAttack combo = COMBO.start(ctx(boss));
        List<String> poses = new ArrayList<>();
        boolean held = true;
        for (int tick = 0; tick < 600; tick++) {
            String pose = body(boss).rig().pose();
            if (poses.isEmpty() || !poses.get(poses.size() - 1).equals(pose)) {
                poses.add(pose);
            }
            held &= isHeld(boss);
            if (combo.tick()) {
                break;
            }
        }
        return new Run(poses, !motes(Particle.LARGE_SMOKE).isEmpty(), held, !isHeld(boss));
    }

    @Test
    void theCleaveAlwaysComesFirstAndSometimesTurnsIntoAStompWithTheBodyHeldThroughBoth() {
        LivingEntity boss = spawn(Tier.HEROIC);
        tough(alice);
        Run chained = null;
        Run single = null;
        for (int attempt = 0; attempt < 40 && (chained == null || single == null); attempt++) {
            effects.clear();
            tough(alice);
            Run run = runOnce(boss);
            if (run.pillars()) {
                chained = run;
            } else {
                single = run;
            }
            assertTrue(run.heldThroughout(), "rooted from the first wind-up to the last recovery");
            assertTrue(run.released(), "and let go afterwards");
            assertEquals("cleave_windup", run.poses().get(0), "always opens with the cleave");
        }

        assertTrue(chained != null && single != null, "both outcomes occur over forty casts");
        List<String> poses = chained.poses();
        assertTrue(poses.indexOf("stomp_windup") > poses.lastIndexOf("cleave_hit"),
                "the stomp's leg goes up only after the last blade has landed: " + poses);
        assertTrue(poses.indexOf("stomp_hit") > poses.indexOf("stomp_windup"));
        assertTrue(single.poses().stream().noneMatch(p -> p.startsWith("stomp")), "no stomp without a chain");
    }

    @Test
    void theChainHappensOftenButNotAlways() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        tough(alice);
        int chained = 0;
        for (int attempt = 0; attempt < 60; attempt++) {
            effects.clear();
            tough(alice);
            chained += runOnce(boss).pillars() ? 1 : 0;
        }

        assertTrue(chained > 60 * (TyrantTuning.COMBO_CHAIN_CHANCE - 0.3), "chained " + chained + " of 60");
        assertTrue(chained < 60 * (TyrantTuning.COMBO_CHAIN_CHANCE + 0.3), "chained " + chained + " of 60");
    }

    @Test
    void theNextAttackOnlyStartsAfterTheWholeChainSoTheGapFollowsTheStomp() {
        LivingEntity boss = spawn(Tier.HEROIC);
        tough(alice);
        RunningAttack combo = COMBO.start(ctx(boss));

        int ticks = run(combo, 1000);

        assertTrue(ticks > TyrantTuning.cleaveWarnTicks(Tier.HEROIC), "the cast is more than the cleave alone: " + ticks);
        assertFalse(isHeld(boss));
    }

    @Test
    void cancellingMidChainLetsTheBodyGoAndLeavesNothingSpawned() {
        LivingEntity boss = spawn(Tier.HEROIC);
        tough(alice);
        int entities = world.getEntities().size();
        RunningAttack combo = COMBO.start(ctx(boss));
        run(combo, 10);

        combo.cancel();

        assertFalse(isHeld(boss));
        assertEquals(entities, world.getEntities().size());
        assertEquals(400.0, alice.getHealth());
    }
}
