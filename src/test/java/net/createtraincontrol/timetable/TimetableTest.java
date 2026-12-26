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
    @Test void selectorKeepsAllPartsOfTheCreateGlob(){
        assertNull(RunningTimes.matchStation("東*中央*駅",java.util.Set.of("東京駅")));
        assertEquals("東中央駅",RunningTimes.matchStation("東*中央*駅",java.util.Set.of("東京駅","東中央駅")));
        assertEquals("",RunningTimes.matchStation("東*駅",java.util.Set.of("東京駅","東中央駅")));
    }
    @Test void coldEstimateUsesTheActualPowerAndMass(){
        var heavy=net.createtraincontrol.train.TrainPerformance.assemble(360_000,1_200_000);
        var light=net.createtraincontrol.train.TrainPerformance.assemble(160_000,1_200_000);
        int slow=RunningTimes.estimate(4420,120/72d,heavy);
        int fast=RunningTimes.estimate(4420,120/72d,light);
        assertTrue(slow>fast && fast>2652);
        assertTrue(RunningTimes.estimate(500,120/72d,heavy)<slow);
    }
    @Test void e5InitialTimesUseTheShinkansenCurve(){
        var e5=net.createtraincontrol.train.TrainPerformance.assemble(453_500,9_600_000,10);
        double speed=320/72d;
        int expected=RunningTimes.estimate(30_000,speed,e5);
        // Even ignoring resistance and the time to brake, the start-rate cap
        // makes a 30 km trip take longer than 30 km/320 km/h plus half a ramp.
        assertTrue(expected>30_000/speed+speed/(2*net.createrealtrain.E5.START));
        assertTrue(expected>RunningTimes.estimate(30_000,speed));
        assertTrue(expected<20*900);
        assertTrue(RunningTimes.estimate(1_000,speed,e5)>20*60);
    }
    @Test void coldRunIncludesAccelerationAndBrakingAndDoesNotBeatCruise(){
        assertTrue(RunningTimes.estimate(4420,120/72d)>2652);
        assertTrue(RunningTimes.estimate(100,120/72d)<RunningTimes.estimate(200,120/72d));
        assertTrue(RunningTimes.remaining(1200,1500,1500,500,0)>0);
        assertTrue(RunningTimes.remaining(1200,1500,1500,500,0)>RunningTimes.remaining(1200,1500,1500,500,1.4));
    }
}
