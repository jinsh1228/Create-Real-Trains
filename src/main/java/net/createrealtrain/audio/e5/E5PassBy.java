package net.createrealtrain.audio.e5;

/** Tick-side high speed approach detector. The audio thread only sees a monotonic event number. */
public final class E5PassBy {
    private volatile long sequence;
    private double previous = Double.NaN;
    private boolean armed = true;

    public void track(double metres, double speedMps, boolean inside) {
        if (inside || !Double.isFinite(metres) || !Double.isFinite(speedMps)) {
            previous = Double.NaN;
            armed = false;
            return;
        }
        // Start the recording just before the nose reaches the listener. The first pressure
        // peak is ~0.28 s into the clip. Range is to the closest point of the entire consist.
        if (metres > 36) armed = true;
        double approach = previous - metres;
        if (armed && speedMps >= 44 && metres < Math.max(15, .30 * speedMps)
                && approach > speedMps * .015 && approach < speedMps * .11) {
            sequence++;
            armed = false;
        }
        previous = metres;
    }

    // OpenAL can reopen the stream during an approach. Keep the cursor on the
    // train's voice so a new decoder cannot replay the same pressure pulse.
    private long playing;
    private int cursor = Integer.MAX_VALUE;

    public synchronized int reserve(int frames, int length, boolean inside) {
        long current = sequence;
        if (playing != current) {
            playing = current;
            cursor = 0;
        }
        if (inside || cursor >= length) return cursor = length;
        int start = cursor;
        cursor = Math.min(length, start + frames);
        return start;
    }

    public long sequence() {
        return sequence;
    }
}
