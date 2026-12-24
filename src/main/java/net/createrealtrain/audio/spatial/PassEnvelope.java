package net.createrealtrain.audio.spatial;

import net.createrealtrain.E235Layout;
import static net.createrealtrain.audio.spatial.Propagation.ramp;

/** Per-playback state in source metres. The audio stream reads up to two seconds ahead. */
public final class PassEnvelope {
    private static final double LENGTH = E235Layout.CAR_PITCH * 11;
    private double metres, speed, peak;
    private int stopped;
    private long lastTick;

    public PassEnvelope(long tick, double ahead, double kmh) {
        lastTick = tick;
        metres = -ahead;
        peak = speed = kmh;
    }

    public double speedKmh() { return speed; }

    public double update(long tick, double kmh, double distance) {
        // Advance at the previous playback rate, including any gap in entity tracking.
        metres += (tick - lastTick) * Propagation.passRate(speed) * (120.0 / 3.6 / 20);
        lastTick = tick;
        if (metres < LENGTH || stopped > 0) {
            stopped = kmh < 5 ? stopped + 1 : 0;
            if (kmh >= 5) {
                speed = Math.clamp(kmh, speed - 3, speed + 3);
                peak = Math.max(peak, speed);
            }
        }
        // The recording has its own receding tail. Keep it through a 110 -> 55 km/h
        // braking pass. Hand back to live bogies only well below the 0.5x pitch floor.
        return Propagation.passMix(peak, distance) * ramp(speed, 35, 50) * ramp(stopped, 9, 3);
    }
}
