package net.createrealtrain.audio.spatial;

import net.createrealtrain.E235Layout;

/** Convert the E235 sound model's 20 m car to the same pitch as the rendered consist. */
public final class JointRhythm {
    private JointRhythm() {}

    // The native wheel points are two blocks apart. They remain untouched for physics
    // and switches. The audio axle centres follow the original 11-car synthesis model.
    private static final double SCALE = E235Layout.CAR_PITCH / 20.0;
    private static final double HALF_BASE = 1.05 * SCALE;
    private static final double HALF_CENTRES = 6.9 * SCALE;
    private static final double PIVOT = E235Layout.BOGEY_SPACING / 2.0;

    /** Signed distance from a Create wheel point to its audio axle, positive towards the cab. */
    public static double advance(int wheel) {
        return (wheel < 2 ? 1 : -1) * (HALF_CENTRES - PIVOT)
             + ((wheel & 1) == 0 ? 1 : -1) * (HALF_BASE - 1);
    }

    /** Origin is the first physical wheel. Chord distance to it varies with track curvature. */
    public static double behind(int car, int wheel) {
        return car * E235Layout.CAR_PITCH + (wheel < 2 ? 0 : E235Layout.BOGEY_SPACING)
             + (wheel & 1) * 2 - advance(wheel);
    }

    // The upstream delta is a subtraction of two rounded doubles. Make intervals share
    // their endpoint even if an axle lands exactly on a joint at a tick boundary.
    public static double coordinate(double blocks) {
        return Math.rint(blocks * 1e7) / 1e7;
    }
}
