package net.createtraincontrol.train.dispatch;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

final class ScheduledDrivingTest {
    @Test
    void useRunningTimeSlackThenResumePowerWithADeadband() {
        // 1,000 m at 20 m/s, plus 5 s for the final brake application.
        assertTrue(ScheduledDriving.canCoast(1, 1.4, 1000, .005, 1300, false));
        assertTrue(ScheduledDriving.canCoast(1, 1.4, 1000, .005, 1160, true));
        assertFalse(ScheduledDriving.canCoast(1, 1.4, 1000, .005, 1160, false));
        assertFalse(ScheduledDriving.canCoast(1, 1.4, 1000, .005, 1120, true));
        assertFalse(ScheduledDriving.canCoast(1, 1.4, 1000, .005, -1, false));
    }

    @Test
    void leaveDepartureAndPlannedBrakingToCreate() {
        assertFalse(ScheduledDriving.canCoast(0, 1, 1000, .005, 20000, true));
        assertFalse(ScheduledDriving.canCoast(.1, 1, 1000, .005, 20000, true));
        assertFalse(ScheduledDriving.canCoast(1, 0, 1000, .005, 20000, true));
        assertFalse(ScheduledDriving.canCoast(1, .9, 1000, .005, 20000, true));
        assertFalse(ScheduledDriving.canCoast(1, -1, 1000, .005, 20000, true));
        assertFalse(ScheduledDriving.canCoast(1, 1, 125, .005, 20000, true));
        assertFalse(ScheduledDriving.canCoast(1, 1, 1000, Double.NaN, 20000, true));
    }

    @Test
    void downhillCoastingHonoursTheSignedSpacingAndProtectionCap() {
        assertTrue(ScheduledDriving.canCoast(-1, -1.2, 1000, .005, 1300, false));
        assertEquals(.999, ScheduledDriving.coastSpeed(1, 1.2, .001), 1e-8);
        assertEquals(-.999, ScheduledDriving.coastSpeed(-1, -1.2, .001), 1e-8);
        assertEquals(1.001, ScheduledDriving.coastSpeed(1, 1.001, -.004), 1e-8);
        assertEquals(-1.001, ScheduledDriving.coastSpeed(-1, -1.001, -.004), 1e-8);
    }
}
