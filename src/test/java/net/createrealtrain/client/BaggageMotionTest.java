package net.createrealtrain.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BaggageMotionTest {
    private static final double LIMIT = .075;
    private static final double EPS = 1e-7;

    @Test
    void convertsSignedQuarterSecondVelocitySamplesAndRejectsDiscontinuities() {
        assertEquals(1, BaggageMotion.acceleration(12, 12.25, 5), EPS);
        assertEquals(-1, BaggageMotion.acceleration(12.25, 12, 5), EPS);
        assertEquals(-1, BaggageMotion.acceleration(-12, -12.25, 5), EPS);
        assertEquals(1, BaggageMotion.acceleration(-12.25, -12, 5), EPS);
        assertEquals(-.8, BaggageMotion.acceleration(.1, -.1, 5), EPS);
        assertEquals(0, BaggageMotion.acceleration(80, 80, 5), EPS);
        assertTrue(BaggageMotion.acceleration(10, 10.25, 15) > 0);
        assertEquals(0, BaggageMotion.acceleration(10, 10.25, 16), EPS);
        for (int sign : new int[] {-1, 1}) {
            assertEquals(sign * 6, BaggageMotion.acceleration(0, sign * 1.5, 5), EPS);
            assertEquals(0, BaggageMotion.acceleration(0, sign * 1.51, 5), EPS);
            assertEquals(0, BaggageMotion.acceleration(sign * 88, 0, 5), EPS);
        }
    }

    @Test
    void steadyLeanFollowsAccelerationInEitherDirectionAndStaysBounded() {
        double previous = 0;
        for (double a : new double[] {.2, .48, 1.2, 2.5, 6}) {
            double target = Math.min(LIMIT, Math.atan(a / 9.81) * .36);
            for (int sign : new int[] {-1, 1}) {
                var motion = new BaggageMotion();
                assertEquals(0, motion.lean(), EPS);
                advance(motion, 60, 1, 30, sign * a);
                assertEquals(sign * target, motion.lean(), .1 * target, "one second at " + sign * a);
                advance(motion, 60, 2, 30, sign * a);
                assertEquals(sign * target, motion.lean(), .01 * target, "equilibrium at " + sign * a);
                if (a <= 1.2) assertTrue(Math.abs(motion.lean()) > previous);
            }
            previous = target;
        }
    }

    @Test
    void changingTheFrameRatePreservesTheResponseToPowerAndBraking() {
        var coarse = new BaggageMotion();
        var fine = new BaggageMotion();
        for (int frame = 0; frame < 80; frame++) {
            double a = frame < 20 ? .48 : frame < 40 ? -1.2 : 0;
            double speed = frame < 40 ? 14 : 0;
            coarse.step(.05, speed, a);
            for (int sample = 0; sample < 6; sample++) fine.step(1d / 120, speed, a);
            assertEquals(fine.lean(), coarse.lean(), .005, "20 vs 120 fps at frame " + frame);
        }
        assertEquals(0, coarse.lean(), .001);
        assertEquals(0, fine.lean(), .001);
    }

    @Test
    void releasingTheBrakeLeavesAReboundThatDiesOutAtRest() {
        var motion = new BaggageMotion();
        advance(motion, 120, 1, 1, -1);
        assertTrue(motion.lean() < -.02);
        motion.step(1d / 120, 0, 0);
        assertTrue(motion.lean() < 0, "stopping must not snap the luggage upright");
        double overshoot = 0;
        for (int tick = 1; tick < 240; tick++) {
            motion.step(1d / 120, 0, 0);
            overshoot = Math.max(overshoot, motion.lean());
        }
        assertTrue(overshoot > 0, "damped return should cross the vertical");
        assertEquals(0, motion.lean(), .001);
    }

    @Test
    void runningVibrationRespectsTheItemsFlexibilityAndSettlesAfterStopping() {
        var motion = new BaggageMotion();
        assertEquals(0, motion.tilt(.7, .025f), EPS);
        float peak = 0;
        for (int tick = 0; tick < 240; tick++) {
            motion.step(1d / 60, 320d / 3.6, 0);
            for (double offset : new double[] {0, .7, 4.2}) {
                for (float give : new float[] {0, .004f, .025f}) {
                    float tilt = Math.abs(motion.tilt(offset, give));
                    assertTrue(tilt <= give + EPS);
                    peak = Math.max(peak, tilt);
                }
            }
        }
        assertTrue(peak > EPS, "moving at constant speed still causes vibration");
        assertEquals(0, motion.lean(), EPS);
        advance(motion, 60, 2, 0, 0);
        for (double offset : new double[] {0, .7, 4.2}) assertEquals(0, motion.tilt(offset, .025f), .001);
    }

    private static void advance(BaggageMotion motion, int fps, int seconds, double speed, double acceleration) {
        for (int frame = 0; frame < fps * seconds; frame++) {
            motion.step(1d / fps, speed, acceleration);
            assertTrue(Math.abs(motion.lean()) <= LIMIT + EPS);
        }
    }
}
