package net.createtraincontrol.power;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class FeedBalanceTest {
    private static final FeedBalance MODEL = FeedBalance.DEFAULT;

    @Test
    void e235AndE5HaveDifferentLoadScales() {
        assertEquals(1357.5, MODEL.voltage(1500,2500,3000,3000,4096), 1e-6);
        assertEquals(23100, MODEL.voltage(25000,15000,10500,10500,12288), 1e-6);
        assertEquals(22800, MODEL.voltage(25000, 0,10500,21000,19152), 1e-6);
        assertEquals(543, MODEL.voltage(600,900,3000,3000,4096), 1e-6);
        assertEquals(18100, MODEL.voltage(20000,15000,3000,3000,4096), 1e-6);
    }

    @Test
    void splitTenTrainLoadWithoutInventingPower() {
        double full = MODEL.voltage(1500,5000,30000,30000,40000);
        double split = MODEL.voltage(1500,2500,15000,30000,40000);
        assertEquals(0, full, 1e-6);
        assertEquals(967.5, split, 1e-6);
        assertEquals(split / 2, MODEL.voltage(1500,2500,15000,30000,15000), 1e-6);
        assertEquals(1500, MODEL.voltage(1500,0,-3000,-6000,15000), 1e-6);
        assertEquals(0, MODEL.voltage(1500,0,0,0,0), 1e-6);
    }
}
