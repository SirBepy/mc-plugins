package dev.sirbepy.mc.minibosses.engine;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the strikes of a sequence land: each one after its own full warning, wherever it was launched. */
class StrikeSequenceTest extends EngineTestBase {

    private static final int WARN = 20;

    /** The sequence tick each strike landed on, in landing order. */
    private final List<Integer> landedAt = new ArrayList<>();
    private int age;

    private StrikeSequence.Step strikeAt(int atTick) {
        return new StrikeSequence.Step(atTick, c -> TelegraphedStrike.start(c,
                Telegraph.of(new Shape.Circle(at(15, 64, 20), 4), WARN), hit -> landedAt.add(age)));
    }

    private void run(StrikeSequence sequence, int ticks) {
        for (int i = 0; i < ticks; i++) {
            age++;
            sequence.tick();
        }
    }

    @Test
    void aStrikeLaunchedLaterWarnsForItsWholeTimeLikeTheFirst() {
        StrikeSequence sequence = new StrikeSequence(context(boss(), 1), List.of(strikeAt(0), strikeAt(10), strikeAt(WARN)));

        run(sequence, 60);

        assertEquals(List.of(WARN, 10 + WARN, WARN + WARN), landedAt,
                "each strike lands warnTicks after the tick it was launched on");
    }

    @Test
    void aStepLaunchedOnTheTickAnotherLandsStillGetsItsFullWarning() {
        StrikeSequence sequence = new StrikeSequence(context(boss(), 1), List.of(strikeAt(0), strikeAt(WARN)));

        run(sequence, WARN);
        assertEquals(List.of(WARN), landedAt, "the first has landed, the follow-up was only just launched");

        run(sequence, WARN - 1);
        assertEquals(List.of(WARN), landedAt, "and it is still warning one tick before its time");
        run(sequence, 1);
        assertEquals(List.of(WARN, 2 * WARN), landedAt);
        assertTrue(sequence.tick(), "the sequence is over once the last strike has landed");
    }
}
