package net.createtraincontrol.timetable;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class TimetableTest {
    @Test void monotonicTickClockHasNoMidnightDiscontinuity(){
        assertEquals("06:00",Timetable.clock(0));
        assertEquals("23:59",Timetable.clock(17999));
        assertEquals("00:00",Timetable.clock(18000));
        assertEquals(60,Timetable.minutes(1000));
    }
    @Test void plansAcceptRealSecondsButNotReversedOrDuplicateEntries(){
        assertEquals(2000,TimetableCommands.offsets("1:90:100,2:160:180").get(1).departure());
        assertThrows(IllegalArgumentException.class,()->TimetableCommands.offsets("1:4:6 1:7:9"));
        assertThrows(IllegalArgumentException.class,()->TimetableCommands.offsets("1:13:4"));
    }
    @Test void coldRunIncludesAccelerationAndBrakingAndDoesNotBeatCruise(){
        assertTrue(RunningTimes.estimate(4420,120/72d)>2652);
        assertTrue(RunningTimes.estimate(100,120/72d)<RunningTimes.estimate(200,120/72d));
        assertTrue(RunningTimes.remaining(1200,1500,1500,500,0)>0);
        assertTrue(RunningTimes.remaining(1200,1500,1500,500,0)>RunningTimes.remaining(1200,1500,1500,500,1.4));
    }
}
