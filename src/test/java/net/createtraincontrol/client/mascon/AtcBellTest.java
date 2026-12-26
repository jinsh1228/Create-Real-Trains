package net.createtraincontrol.client.mascon;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AtcBellTest {
    private static final double CLEAR = Double.POSITIVE_INFINITY;
    private static final double E5 = 320 / 72d, J = 285 / 72d;
    private final AtcBell bell = new AtcBell();

    @Test void redAndBrakeGiveOneStrikeEvenWhenReportedSeparately() {
        assertFalse(bell.manual(0, 12, 1, 1, 1, CLEAR, J));
        assertTrue(bell.manual(2, 12, 1, 1, 3, CLEAR, J));
        assertFalse(bell.manual(4, 12, 1, 2, 3, CLEAR, J));
        assertFalse(bell.manual(10, 12, 1, 2, 3, CLEAR, J));
        assertTrue(bell.manual(12, 12, 1, 1, 1, CLEAR, J));
        assertFalse(bell.manual(12, 12, 1, 1, 1, CLEAR, J));
    }

    @Test void brakeAloneAndValidAspectsRingButAbsentOrInvalidReportsDoNot() {
        assertFalse(bell.manual(0, 3, 1, 1, 0, CLEAR, E5));
        assertFalse(bell.manual(2, 3, 1, 1, 1, CLEAR, E5));
        assertTrue(bell.manual(4, 3, 1, 1, 2, CLEAR, E5));
        assertFalse(bell.manual(12, 3, 1, 1, 4, CLEAR, E5));
        assertFalse(bell.manual(14, 3, 1, 1, 3, CLEAR, E5));
        assertTrue(bell.manual(16, 3, 1, 2, 3, CLEAR, E5));
        assertTrue(bell.approach());
        assertTrue(bell.manual(23, 3, 1, 1, 3, CLEAR, E5));
        assertFalse(bell.approach());
    }

    @Test void signsMatterOnlyBelowTheCurrentMaximum() {
        assertFalse(bell.manual(0, 7, 1, 1, 0, CLEAR, J));
        assertFalse(bell.manual(2, 7, 1, 1, 0, 300 / 72d, J));
        assertFalse(bell.manual(4, 7, 1, 1, 0, 300 / 72d, 240 / 72d));
        assertTrue(bell.manual(6, 7, 1, 1, 0, 210 / 72d, J));
        assertFalse(bell.manual(12, 7, 1, 1, 0, 210.01 / 72d, J));
        assertTrue(bell.manual(14, 7, 1, 1, 0, CLEAR, J));
    }

    @Test void cabDirectionCutoutAndLostPacketsStartSilent() {
        assertFalse(bell.manual(0, 1, 1, 1, 1, CLEAR, E5));
        assertFalse(bell.manual(2, 2, 1, 2, 3, 60 / 72d, E5));
        assertFalse(bell.manual(4, 2, -1, 1, 1, CLEAR, E5));
        assertFalse(bell.manual(6, 2, -1, 3, 2, CLEAR, E5));
        assertFalse(bell.manual(8, 2, -1, 2, 3, CLEAR, E5));
        assertFalse(bell.manual(10, 2, -1, 0, 1, CLEAR, E5));
        assertFalse(bell.manual(12, 2, -1, 1, 2, CLEAR, E5));
        assertFalse(bell.manual(28, 2, -1, 2, 3, CLEAR, E5));
        assertFalse(bell.manual(5, 2, -1, 1, 1, CLEAR, E5));
        assertFalse(bell.manual(8, 2, -1, 1, 2, Double.NaN, E5));
        assertFalse(bell.manual(10, 2, -1, 1, 3, CLEAR, E5));
        bell.reset();
        assertFalse(bell.manual(12, 2, -1, 2, 1, CLEAR, E5));
    }

    @Test void manualWarningPrecedesInterventionAndRearmsOnlyAfterLeavingTheCurve() {
        double speed = 200 / 72d;
        assertFalse(bell.manual(0, 2, 1, 1, 1, CLEAR, J, J, J));
        assertFalse(bell.manual(2, 2, 1, 1, 1, CLEAR, J, 206 / 72d, speed));
        assertTrue(bell.manual(4, 2, 1, 1, 1, CLEAR, J, 204 / 72d, speed));
        assertTrue(bell.approach());
        assertFalse(bell.manual(12, 2, 1, 1, 1, CLEAR, J, 207 / 72d, speed));
        assertFalse(bell.manual(16, 2, 1, 1, 1, CLEAR, J, 201 / 72d, speed));
        assertFalse(bell.manual(24, 2, 1, 2, 1, CLEAR, J, 198 / 72d, speed));
        assertTrue(bell.manual(32, 2, 1, 1, 1, CLEAR, J, 211 / 72d, speed));
        assertFalse(bell.approach());
        assertTrue(bell.manual(40, 2, 1, 1, 1, CLEAR, J, 202 / 72d, speed));
    }

    @Test void automaticCurveDoesNotRingForEveryKilometrePerHour() {
        assertFalse(bell.automatic(0, 1, false, false, 320, 320));
        assertTrue(bell.automatic(5, 1, false, false, 319, 320));
        assertTrue(bell.approach());
        for (int kmh = 318; kmh >= 110; kmh--)
            assertFalse(bell.automatic((320 - kmh) * 5L, 1, false, false, kmh, 320));
        assertTrue(bell.automatic(1055, 1, false, false, 75, 320));
        assertFalse(bell.automatic(1060, 1, false, false, 75, 320));
        assertTrue(bell.automatic(1065, 1, false, false, 320, 320));
    }

    @Test void automaticStopAndReleaseDoNotRingAgainForTheChangingCurve() {
        assertFalse(bell.automatic(0, 1, false, false, 285, 285));
        assertTrue(bell.automatic(5, 1, true, false, 285, 285));
        assertFalse(bell.automatic(10, 1, true, false, 285, 285));
        assertFalse(bell.automatic(15, 1, true, false, 120, 285));
        assertFalse(bell.automatic(20, 1, true, false, 0, 285));
        assertTrue(bell.automatic(25, 1, false, false, 285, 285));
        assertFalse(bell.automatic(30, 1, false, false, -1, 285));
        assertFalse(bell.automatic(35, 1, true, false, 0, 285));
    }

    @Test void manualAndAutomaticReportsDoNotClearEachOthersHistory() {
        assertFalse(bell.manual(0, 1, 1, 1, 1, CLEAR, J));
        bell.endAutomatic();
        assertTrue(bell.manual(2, 1, 1, 1, 2, CLEAR, J));
        assertFalse(bell.automatic(10, 1, true, false, 0, 285));
        bell.endManual();
        assertTrue(bell.automatic(15, 1, false, false, 285, 285));
        bell.endAutomatic();
        assertFalse(bell.automatic(20, 1, true, false, 0, 285));
        assertFalse(bell.manual(25, 1, 1, 1, 1, CLEAR, J));
        bell.endManual();
        assertFalse(bell.manual(30, 1, 1, 1, 2, CLEAR, J));
    }
}
