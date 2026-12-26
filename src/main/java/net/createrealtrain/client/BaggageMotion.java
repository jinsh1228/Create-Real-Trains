package net.createrealtrain.client;

/** Visual response only. Positive train speed points towards car 1, opposite local Z. */
public final class BaggageMotion {
    private double phase, strength, wave;
    private double lean, rate;

    public static double acceleration(double previous, double current, long gapTicks) {
        // OnboardSystems samples the server every five ticks. Network arrival jitter
        // must not turn the same brake application into different apparent forces.
        double a = (current - previous) * 4;
        return gapTicks < 0 || gapTicks > 15 || !Double.isFinite(a) || Math.abs(a) > 6 ? 0 : a;
    }

    void step(double dt, double speed, double acceleration) {
        dt = Math.clamp(dt, 0, .2);
        double running = Math.min(1, Math.abs(speed) * .25);
        double target = running * (.22 + .78 * Math.min(1, Math.abs(speed) * .01125));
        strength += (target - strength) * (1 - Math.exp(-dt * 6));
        if (strength < .001 && target == 0) strength = 0;
        phase += dt * (5.3 + .052 * Math.min(89, Math.abs(speed)));
        wave = .61 * Math.sin(phase) + .18 * Math.sin(phase * 2.14 + .7);

        // Exact underdamped response around the apparent vertical. The factor models
        // restraint by the shelf, adjacent luggage and friction. It is an art setting.
        double rest = Math.clamp(.36 * Math.atan(acceleration / 9.81), -.075, .075);
        double x = lean - rest;
        double decay = Math.exp(-5.4 * dt);
        double c = Math.cos(9.6 * dt), s = Math.sin(9.6 * dt);
        double b = (rate + 5.4 * x) / 9.6;
        lean = rest + decay * (x * c + b * s);
        rate = decay * ((9.6 * b - 5.4 * x) * c - (9.6 * x + 5.4 * b) * s);
        if (rest == 0 && Math.abs(lean) < .00001 && Math.abs(rate) < .0001) lean = rate = 0;
    }

    double lean() { return Math.clamp(lean, -.075, .075); }

    float tilt(double offset, float give) {
        return (float) ((wave + .21 * Math.sin(phase * 1.39 + offset)) * strength * give);
    }
}
