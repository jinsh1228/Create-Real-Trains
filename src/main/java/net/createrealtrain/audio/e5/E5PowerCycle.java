package net.createrealtrain.audio.e5;

import net.createrealtrain.E235Auxiliary;

/** Transient history for one consist. A saved outage alone is not evidence of a new power cycle. */
public final class E5PowerCycle {
    enum Event { NONE, START, FADE }
    static final int STABLE = 4;
    static final int FADE_TICKS = 7;
    static final int RANGE = 24;
    private long previous = Long.MIN_VALUE;
    private long activeUntil = Long.MIN_VALUE;
    private boolean observed, pending, coldStart;
    private int powered;

    // Only an actual assembly or an intentional raise from all collectors down may arm
    // the first start. Observing a new Train object (load, login, re-tracking) never does.
    void armStartup() {
        if (!observed) coldStart = true;
    }

    // The existing auxiliary counter is authoritative. Keep the request pending through
    // brief reclosures until the train line stays healthy for four consecutive ticks.
    Event sample(long tick, boolean connected, int outage) {
        if (tick == previous) return Event.NONE;
        boolean reset = !connected || previous != tick - 1;
        if (reset && (!connected || previous != Long.MIN_VALUE)) coldStart = false;
        previous = tick;
        boolean fading = false;
        if (reset) {
            observed = pending = false;
            powered = 0;
            fading = activeUntil >= tick;
            activeUntil = Long.MIN_VALUE;
        }
        if (!connected) return fading ? Event.FADE : Event.NONE;
        if (outage > 0) {
            powered = 0;
            if (observed && outage >= E235Auxiliary.RESERVE_DELAY) pending = true;
            // Ignore a single missing contact sample even during playback.
            if (outage >= 2 && activeUntil >= tick) {
                activeUntil = Long.MIN_VALUE;
                return Event.FADE;
            }
        } else if (powered < STABLE && ++powered == STABLE) {
            observed = true;
            if (coldStart || pending) {
                coldStart = pending = false;
                // Only a bound on late stop notifications. The client ends at the actual clip length.
                activeUntil = tick + 300;
                return Event.START;
            }
        }
        return fading ? Event.FADE : Event.NONE;
    }

    static float gain(boolean inside, double metres) {
        if (inside) return .84f;
        if (!(metres >= 0 && metres < RANGE)) return 0;
        double t = 1 - metres / RANGE;
        return (float) (.36 * t * t * (3 - 2 * t));
    }

    static float fade(int tick) {
        double t = Math.clamp(1d - tick / (double) FADE_TICKS, 0d, 1d);
        return (float) (t * t);
    }
}
