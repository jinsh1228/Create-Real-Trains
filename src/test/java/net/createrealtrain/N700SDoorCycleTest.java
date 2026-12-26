package net.createrealtrain;

import net.createrealtrain.E235DoorCycle.Drive;
import net.createrealtrain.E235DoorCycle.Stroke;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class N700SDoorCycleTest {
    private static final Stroke CLOSE = new Stroke(false, 1, 100);

    @Test void kakegawaVisibleGapIncludesThePlugOffset() {
        int[] ticks = {0, 8, 23, 37, 49, 63, 71, 87, 92};
        double[] opening = {1, 1, .87, .66, .45, .10, .04, 0, 0};
        for (int n = 1; n <= 16; n++) {
            assertSame(Drive.N700S, E235DoorCycle.drive(Shinkansen.J + n, false));
            for (int id = 0; id < N700S.doorPairs(n); id++) {
                for (int i = 0; i < ticks.length; i++) {
                    float position = CLOSE.position(id, 100 + ticks[i], Drive.N700S);
                    double gap = Math.abs(N700S.doorTravel(n, id, position)) / (2 * N700S.doorHalf(n));
                    assertEquals(opening[i], gap, 1e-5, "Car " + n + ", door " + id + ", tick " + ticks[i]);
                }
            }
        }
    }

    @Test void continuousClosureAndReversalFromPartialOpening() {
        for (float from : new float[] {0, .03f, .42f, 1}) {
            var stroke = new Stroke(false, from, 0);
            float last = from;
            for (int i = 0; i <= 92 * 8; i++) {
                float elapsed = i / 8f;
                float t = stroke.position(4, elapsed, Drive.N700S);
                assertTrue(t >= 0 && t <= last + 1e-6f);
                assertEquals(t, Drive.N700S.position(4, false, from, elapsed));
                if (elapsed <= 8) assertEquals(from, t);
                last = t;
            }
            assertEquals(0f, last);
        }
        float partial = CLOSE.position(0, 149, Drive.N700S);
        var reversal = new Stroke(true, partial, 149);
        assertEquals(partial, reversal.position(0, 149, Drive.N700S));
        assertEquals(partial, reversal.position(0, 211, Drive.N700S));
        assertEquals(1f, reversal.position(0, 239, Drive.N700S));
    }

    @Test void contactAndLockAreDistinct() {
        assertTrue(CLOSE.position(0, 186, Drive.N700S) > 0);
        assertEquals(0f, CLOSE.position(0, 187, Drive.N700S));
        assertTrue(CLOSE.unlocked(191.9f, Drive.N700S));
        assertTrue(CLOSE.lit(191, Drive.N700S));
        assertFalse(CLOSE.unlocked(192, Drive.N700S));
        assertFalse(CLOSE.lit(192, Drive.N700S));
        assertEquals(92, Drive.N700S.lockTicks);
    }

    @Test void j9UnlockAndVisibleOpeningFollowTheRecordedFrames() {
        var opening = new Stroke(true, 0, 0);
        int[] ticks = {0, 62, 65, 67, 68, 72, 76, 80, 84, 88, 90};
        double[] gaps = {0, 0, 0, 0, .05, .20, .37, .57, .78, .97, 1};
        assertEquals(0f, opening.position(0, 62, Drive.N700S));
        assertTrue(opening.position(0, 65, Drive.N700S) > 0);
        assertEquals(.06f, opening.position(0, 67, Drive.N700S));
        for (int i = 0; i < ticks.length; i++) {
            float t = opening.position(0, ticks[i], Drive.N700S);
            double visible = Math.abs(N700S.doorTravel(9, 0, t)) / (2 * N700S.doorHalf(9));
            assertEquals(gaps[i], visible, 1e-5, "J9 at tick " + ticks[i]);
        }
        assertTrue(opening.lit(80, Drive.N700S));
        assertFalse(opening.lit(90, Drive.N700S));
        assertTrue(opening.unlocked(90, Drive.N700S));
    }

    @Test void reversalDuringTheWarningUnseatingAndSlideDoesNotJump() {
        var opening = new Stroke(true, 0, 0);
        float previous = 0;
        for (int i = 0; i <= 90 * 8; i++) {
            float tick = i / 8f;
            float from = opening.position(4, tick, Drive.N700S);
            assertEquals(Drive.N700S.position(4, true, 0, tick), from);
            assertTrue(from >= previous - 1e-6f && from <= 1);
            var closing = new Stroke(false, from, tick);
            assertEquals(from, closing.position(4, tick, Drive.N700S));
            assertEquals(from, closing.position(4, tick + 8, Drive.N700S));
            assertEquals(0f, closing.position(4, tick + 87, Drive.N700S));
            previous = from;
        }
    }

    @Test void manualDoorsAndOtherTrainsKeepTheirTiming() {
        var opening = new Stroke(true, 0, 0);
        assertEquals(1f, opening.position(4, 46, Drive.E5));
        assertEquals(0f, opening.position(4, 46, Drive.N700S));
        for (int tick = 0; tick <= 92; tick++) {
            assertEquals(CLOSE.position(10, 100 + tick, false), CLOSE.position(10, 100 + tick, Drive.N700S));
        }
        assertEquals(1f, CLOSE.position(0, 125, Drive.E5));
        assertEquals(0f, CLOSE.position(0, 152, Drive.E5));
        assertTrue(CLOSE.position(0, 109, Drive.N700S) < 1);
        assertEquals(0f, CLOSE.position(8, 109, Drive.N700S));
        assertEquals(71, Drive.E5.lockTicks);
        assertEquals(71, Drive.ELECTRIC.lockTicks);
        assertEquals(52, Drive.PNEUMATIC.lockTicks);
    }
}
