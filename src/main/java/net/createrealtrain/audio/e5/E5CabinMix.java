package net.createrealtrain.audio.e5;

/** Immutable mix calculated from the eye in the rendered vehicle, in mesh units.
 * Values are relative gains, not measured sound pressure levels. */
public record E5CabinMix(double floor, double floorPan, double drive, double air,
                         double minusWindow, double plusWindow, double across, double frontPan) {
    private static double fade(double v) {
        double x = Math.clamp(v, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /** Include the bellows between cars, but never treat the solid part of a cab nose as a room. */
    public static boolean contains(boolean motor, double x, double y, double z) {
        return contains(motor, x, y, z, -9.72);
    }

    public static boolean contains(boolean motor, double x, double y, double z, double cabFront) {
        if (Math.abs(x) > 2.93 || y < 1.7 || y > 6.1 || z < (motor ? -22.4 : cabFront) || z > 22.4) return false;
        return Math.abs(z) < 21.8 || Math.abs(x) < .98;
    }

    public static E5CabinMix at(boolean motor, double x, double z, double first, double last,
            double across, double along, boolean tunnel) {
        x = Math.clamp(x, -2.9, 2.9);
        double cab = motor ? 0 : fade(((first < -4 ? -10.36 : -.1) - z) / 1.4);
        double deck = (1 - cab) * fade(Math.max(first - z, z - last) + .5);
        double window = x / 2.93;
        // The bogie pivots are 22 blocks apart. The mesh scale is 5/7.
        double ahead = -15.4 - z, behind = 15.4 - z;
        double a = 1 / (1 + ahead * ahead / 23), b = 1 / (1 + behind * behind / 23);
        double near = a + b;
        // Floor vibration is diffuse; pull it towards the nearer bogie, never hard pan.
        double longitudinal = (a * ahead / Math.hypot(ahead, 3.8) + b * behind / Math.hypot(behind, 3.8)) / near;
        double pan = .36 * along * longitudinal - .085 * across * window;
        double floor = .85 + .29 * near + .11 * deck + (tunnel ? .06 : 0);
        double drive = motor ? .91 + .18 * near : .16 + .34 * fade((z - 9) / 13);
        double air = .91 + .17 * deck + .13 * cab + .10 * window * window + (tunnel ? .13 : 0);
        // Adjacent glazing on each side, plus the windscreen ahead of the driver's desk.
        return new E5CabinMix(floor, pan, drive, air, 1 - .37 * window, 1 + .37 * window,
                Math.clamp(across, -1, 1), -cab * along * .32);
    }
}
