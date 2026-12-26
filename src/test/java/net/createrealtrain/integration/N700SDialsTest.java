package net.createrealtrain.integration;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class N700SDialsTest {
    @Test
    void pocketWatchMatchesDigitalClockAcrossNoonAndMidnight() {
        assertEquals(0f, N700SDials.hour(720));
        assertEquals(0f, N700SDials.minute(1440));
        assertEquals(307.5f, N700SDials.hour(10 * 60 + 15));
        assertEquals(90f, N700SDials.minute(10 * 60 + 15));
        assertEquals(359.5f, N700SDials.hour(1439));
        assertEquals(354f, N700SDials.minute(1439));
    }

    @Test
    void pneumaticNeedlesShareOneScaleAndStopAtItsEnds() {
        assertEquals(-138f, N700SDials.pressure(-1));
        assertEquals(-138f, N700SDials.pressure(0));
        assertEquals(0f, N700SDials.pressure(500));
        assertEquals(104.604f, N700SDials.pressure(879), .001f);
        assertEquals(138f, N700SDials.pressure(1000));
        assertEquals(138f, N700SDials.pressure(1050));
    }
}
