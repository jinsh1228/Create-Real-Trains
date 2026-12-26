package net.createrealtrain.audio.e5;

import net.createrealtrain.E235Auxiliary;
import org.junit.jupiter.api.Test;

import static net.createrealtrain.audio.e5.E5PowerCycle.Event.*;
import static org.junit.jupiter.api.Assertions.*;

class E5PowerCycleTest {
    private final E5PowerCycle cycle = new E5PowerCycle();
    private long time;

    private void normal(int ticks) {
        for (int i = 0; i < ticks; i++) assertEquals(NONE, cycle.sample(++time, true, 0));
    }

    private void outage(int ticks) {
        for (int i = 1; i <= ticks; i++)
            assertEquals(NONE, cycle.sample(++time, true, Math.min(i, E235Auxiliary.RESERVE_DELAY)));
    }

    private void restore() {
        normal(E5PowerCycle.STABLE - 1);
        assertEquals(START, cycle.sample(++time, true, 0));
        assertEquals(NONE, cycle.sample(time, true, 0), "A duplicate train tick must not replay the clip");
    }

    @Test void loadingAnExistingTrainIsSilentEvenIfTheWireAppearsLater() {
        for (int i = 0; i < 100; i++) assertEquals(NONE, cycle.sample(++time, true, 60));
        normal(200);
        var reloaded = new E5PowerCycle();
        for (int i = 1; i < 100; i++) assertEquals(NONE, reloaded.sample(i, true, 0));
    }

    @Test void explicitlyPlacedTrainStartsOnceAndNeverOnAnOrdinaryStationStop() {
        cycle.armStartup();
        restore();
        normal(400);
        // A duplicate collector command must not re-arm a running train.
        cycle.armStartup();
        outage(15);
        normal(400);
        outage(60);
        restore();
    }

    @Test void assemblyWaitsForTheFirstPoweredCarAndContinuousContact() {
        cycle.armStartup();
        outage(180);
        normal(3);
        outage(2);
        restore();
        normal(300);
    }

    @Test void deliberateColdRaiseAfterLoadingAStoredTrainCanStartIt() {
        outage(120);
        cycle.armStartup();
        cycle.armStartup();
        restore();
        normal(100);
        assertEquals(NONE, cycle.sample(++time,true,1));
        assertEquals(FADE, cycle.sample(++time,true,2));
        cycle.armStartup();
        normal(300);
    }

    @Test void interruptedColdStartDoesNotSurviveUnloadingOrDetachment() {
        cycle.armStartup();
        normal(2);
        time += 40;
        normal(30);
        var detached = new E5PowerCycle();
        detached.armStartup();
        assertEquals(NONE, detached.sample(1,false,60));
        for (int i=2;i<100;i++) assertEquals(NONE,detached.sample(i,true,0));
    }

    @Test void onlyOneStartPerOutageEvenAfterCollectorChatter() {
        normal(20);
        outage(59);
        normal(20);
        outage(60);
        normal(2);
        outage(3);
        restore();
        normal(350);
        outage(200);
        restore();
    }

    @Test void aSecondLossFadesOnceAndQuickRecoveryCannotRepeatTheStart() {
        normal(20);
        outage(60);
        restore();
        normal(100);
        outage(1);
        normal(10);
        assertEquals(NONE, cycle.sample(++time, true, 1));
        assertEquals(FADE, cycle.sample(++time, true, 2));
        for (int i = 3; i < 40; i++) assertEquals(NONE, cycle.sample(++time, true, i));
        normal(100);
        outage(60);
        restore();
    }

    @Test void detachedTrainAndClockGapsDiscardPendingStarts() {
        normal(10);
        outage(60);
        assertEquals(NONE, cycle.sample(++time, false, 60));
        normal(10);
        outage(60);
        time += 100;
        normal(10);
        outage(60);
        restore();
        assertEquals(FADE, cycle.sample(++time, false, 0));
        normal(10);
    }

    @Test void outsideIsQuieterAndBothDistanceAndReleaseReachSilence() {
        assertTrue(E5PowerCycle.gain(true, 20) > E5PowerCycle.gain(false, 0));
        assertEquals(E5PowerCycle.gain(true, 0), E5PowerCycle.gain(true, 20));
        for (int d = 1; d <= E5PowerCycle.RANGE; d++)
            assertTrue(E5PowerCycle.gain(false, d) < E5PowerCycle.gain(false, d - 1));
        assertEquals(0f, E5PowerCycle.gain(false, E5PowerCycle.RANGE));
        assertEquals(0f, E5PowerCycle.gain(false, Double.NaN));
        assertEquals(1f, E5PowerCycle.fade(0));
        for (int t = 1; t <= E5PowerCycle.FADE_TICKS; t++)
            assertTrue(E5PowerCycle.fade(t) < E5PowerCycle.fade(t - 1));
        assertEquals(0f, E5PowerCycle.fade(E5PowerCycle.FADE_TICKS));
    }
}
