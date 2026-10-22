package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.BossAttack;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Void Mark into Rift Collapse, run on its own against the real fight's context. */
class MarkCollapseComboTest extends SovereignKitTestBase {

    private static final MarkCollapseCombo COMBO = new MarkCollapseCombo(MARK, COLLAPSE);

    /** Every roll comes back as {@code roll}, so the combo's coin flip lands the same way every time. */
    private static Random always(double roll) {
        return new Random(1) {
            @Override
            public double nextDouble() {
                return roll;
            }
        };
    }

    /** The poses the body shows, in order, each once, while the attack runs to its end. */
    private List<String> posesWhileRunning(LivingEntity boss, RunningAttack attack) {
        List<String> poses = new ArrayList<>();
        for (int tick = 0; tick < 1000 && !attack.tick(); tick++) {
            String pose = body(boss).rig().pose();
            if (poses.isEmpty() || !poses.get(poses.size() - 1).equals(pose)) {
                poses.add(pose);
            }
        }
        return poses;
    }

    @Test
    void whenTheCoinFlipChainsTheMarkIsFollowedByACollapseAndBothHurt() {
        tough(alice);
        rng = always(0.0);
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack combo = COMBO.start(ctx(boss));

        List<String> poses = posesWhileRunning(boss, combo);

        assertTrue(poses.indexOf("mark_hit") >= 0 && poses.indexOf("collapse_windup") > poses.indexOf("mark_hit"), poses.toString());
        assertTrue(poses.contains("collapse_hit"), poses.toString());
        // With every roll at zero the one rift marked is right under her; the mark and the rift both land.
        assertEquals(BASE * SovereignTuning.MARK_DAMAGE_MULTIPLE + BASE * SovereignTuning.RIFT_DAMAGE_MULTIPLE, lost(alice), 1e-6);
    }

    @Test
    void whenTheCoinFlipDoesNotChainTheAttackEndsWithTheMark() {
        tough(alice);
        rng = always(0.99);
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack combo = COMBO.start(ctx(boss));

        List<String> poses = posesWhileRunning(boss, combo);

        assertFalse(poses.contains("collapse_windup"), poses.toString());
        assertEquals(BASE * SovereignTuning.MARK_DAMAGE_MULTIPLE, lost(alice), 1e-6);
    }

    /** Ticks {@code attack} takes from a fresh fight with every roll at zero. */
    private int lengthOf(BossAttack attack) {
        rng = always(0.0);
        LivingEntity boss = spawn(Tier.NORMAL);
        int length = run(attack.start(ctx(boss)), 2000);
        clearWorld();
        return length;
    }

    @Test
    void aChainedComboTakesExactlyAsLongAsTheMarkAndTheCollapseOneAfterTheOther() {
        tough(alice);

        int combo = lengthOf(COMBO);

        assertEquals(lengthOf(MARK) + lengthOf(COLLAPSE), combo);
    }

    @Test
    void theBodyIsHeldThroughBothHalvesAndOnlyLetGoAtTheEnd() {
        rng = always(0.0);
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack combo = COMBO.start(ctx(boss));

        for (int tick = 0; tick < 1000; tick++) {
            boolean done = combo.tick();
            assertEquals(!done, isHeld(boss), "tick " + tick);
            if (done) {
                return;
            }
        }
        throw new AssertionError("the combo never finished");
    }

    @Test
    void cancellingBetweenTheHalvesLeavesTheBodyFree() {
        rng = always(0.0);
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack combo = COMBO.start(ctx(boss));
        for (int tick = 0; tick < 1000 && !"collapse_windup".equals(body(boss).rig().pose()); tick++) {
            combo.tick();
        }

        combo.cancel();

        assertFalse(isHeld(boss));
    }
}
