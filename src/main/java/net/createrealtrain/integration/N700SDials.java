package net.createrealtrain.integration;

/** Clockwise angles from the top of the dial. Both pneumatic pointers use the same kPa scale. */
final class N700SDials {
    private N700SDials() {}

    static float hour(int minutes) {
        return Math.floorMod(minutes, 720) * .5f;
    }

    static float minute(int minutes) {
        return Math.floorMod(minutes, 60) * 6f;
    }

    static float pressure(int kPa) {
        return (Math.clamp(kPa, 0, 1000) - 500) * 276f / 1000;
    }
}
