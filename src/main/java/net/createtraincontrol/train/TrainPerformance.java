package net.createtraincontrol.train;

import net.minecraft.nbt.CompoundTag;

/** Fixed, assembly-time power/speed tables. Runtime reads only interpolate the saved tables. */
public final class TrainPerformance {
    public static final int STEPS = 32;
    public static final double REFERENCE_ACCELERATION = 3.0 / 3.6;
    public static final double MAX_ACCELERATION = 5.0 / 3.6;
    public static final double BRAKING_ACCELERATION = 4.0 / 3.6;
    private static final double START_VELOCITY = 6;
    private static final double ROLLING_RESISTANCE = 40_000 * 9.81 * .0025;
    private static final double AERODYNAMIC_DRAG = 14;
    private final int shinkansenCars;
    private final double kilograms;
    private final double ratedWatts;
    private final double secondsTo95;
    private final float[] speeds;
    private final float[] accelerations;

    private TrainPerformance(double kilograms, double ratedWatts, double secondsTo95, float[] speeds, float[] accelerations, int shinkansenCars) {
        this.shinkansenCars = shinkansenCars;
        this.kilograms = kilograms;
        this.ratedWatts = ratedWatts;
        this.secondsTo95 = secondsTo95;
        this.speeds = speeds;
        this.accelerations = accelerations;
    }

    public static TrainPerformance assemble(double kilograms, double ratedWatts) {
        return assemble(kilograms, ratedWatts, 0);
    }

    /** Zero keeps the original CRT train curve, including for saves written before E5 support. */
    public static TrainPerformance assemble(double kilograms, double ratedWatts, int shinkansenCars) {
        return assemble(kilograms, ratedWatts, shinkansenCars, net.createrealtrain.E5.MAX_KMH,
            net.createrealtrain.E5.START * 400);
    }

    /** Timetables, driving and indicated speeds share one immutable section-specific table. */
    static TrainPerformance assemble(double kilograms, double ratedWatts, int shinkansenCars,
                                     int limitKmh, double startingMps2) {
        kilograms = Math.max(1, kilograms);
        float[] speeds = new float[STEPS + 1];
        float[] accelerations = new float[(STEPS + 1) * (STEPS + 1)];
        for (int p = 1; p <= STEPS; p++) {
            double watts = ratedWatts * p * p / (STEPS * STEPS);
            double low = 0, high = shinkansenCars > 0 ? limitKmh / 3.6 : Math.cbrt(watts / AERODYNAMIC_DRAG);
            for (int i = 0; i < 24; i++) {
                double v = (low + high) / 2;
                if (resistance(v, kilograms, shinkansenCars) * Math.max(v, START_VELOCITY) <= watts) {
                    low = v;
                } else {
                    high = v;
                }
            }
            speeds[p] = ratedWatts > 0 ? (float)(low / 20) : 0;
        }
        for (int p = 1; p <= STEPS; p++) {
            for (int s = 0; s <= STEPS; s++) {
                double v = speeds[STEPS] * 20 * s / STEPS;
                accelerations[p * (STEPS + 1) + s] = (float)(acceleration(kilograms, ratedWatts * p * p / (STEPS * STEPS), v, shinkansenCars, startingMps2) / 400);
            }
        }
        double time = ratedWatts > 0 ? 0 : -1;
        double target = speeds[STEPS] * 20 * .95;
        for (int i = 0; ratedWatts > 0 && i < 256; i++) {
            double v = target * (i + .5) / 256;
            time += target / 256 / Math.max(1e-9, acceleration(kilograms, ratedWatts, v, shinkansenCars, startingMps2));
        }
        return new TrainPerformance(kilograms, ratedWatts, time, speeds, accelerations, shinkansenCars);
    }

    private static double acceleration(double mass, double watts, double v, int shinkansenCars, double startingMps2) {
        if (shinkansenCars > 0) {
            double force = watts / Math.max(v, START_VELOCITY) - resistance(v, mass, shinkansenCars);
            return Math.clamp(force / mass, 0, startingMps2);
        }
        if (watts <= workBudget(mass, 0, v, shinkansenCars)) {
            return 0;
        }
        double low = 0, high = MAX_ACCELERATION;
        for (int i = 0; i < 24; i++) {
            double a = (low + high) / 2;
            if (workBudget(mass, a, v, shinkansenCars) <= watts) {
                low = a;
            } else {
                high = a;
            }
        }
        return low;
    }

    public static double accelerationLoss(double acceleration) {
        double ratio = Math.max(0, acceleration) / REFERENCE_ACCELERATION;
        return 1 + .5 * ratio * ratio;
    }

    private static double workBudget(double mass, double acceleration, double velocity, int shinkansenCars) {
        return (mass * acceleration + resistance(velocity, mass, shinkansenCars)) * Math.max(velocity, START_VELOCITY)
            * (shinkansenCars > 0 ? 1 : accelerationLoss(acceleration));
    }

    static double dieselWorkPerTick(double watts, double speed) {
        // The traction table uses a speed floor to model starting force. Charge for work at the actual speed,
        // with a 1 m/s equivalent minimum for the losses of pulling away from rest.
        double velocity = Math.abs(speed) * 20;
        return watts / 20 * Math.min(1, Math.max(1, velocity) / START_VELOCITY);
    }

    /** Base-efficiency output budget including extra acceleration losses, without a runtime solve. */
    public double requestedWatts(double availableWatts, double speed, double target) {
        return requestedWatts(availableWatts, speed, target, 0);
    }

    /** The resistance is what the grade and the curve take from the drive, in blocks/tick²; negative on a descent. */
    public double requestedWatts(double availableWatts, double speed, double target, double resistance) {
        double v = Math.abs(speed) * 20;
        double t = Math.abs(target);
        if (availableWatts <= 0 || t < 1e-6 && v < 1e-5
            || speed != 0 && target != 0 && Math.signum(speed) != Math.signum(target)
            || t < Math.abs(speed) - 1e-6) {
            return 0;
        }
        double acceleration = Math.min(MAX_ACCELERATION, accelerationAt(availableWatts, speed) * 400);
        acceleration = Math.min(acceleration, Math.max(0, t - Math.abs(speed)) * 400 + resistance * 400);
        // Holding a speed down a descent takes less than on level track, and nothing once gravity does all of it.
        double idle = Math.clamp(workBudget(kilograms, Math.min(0, resistance * 400), v, shinkansenCars), 0, availableWatts);
        if (acceleration <= 1e-9) {
            return idle;
        }
        double wanted = acceleration / 400;
        double previous = 0;
        for (int p = 1; p <= STEPS; p++) {
            double power = ratedWatts * p * p / (STEPS * STEPS);
            double next = accelerationAt(power, speed);
            if (next >= wanted) {
                double coordinate = p - 1 + Math.clamp((wanted - previous) / Math.max(1e-12, next - previous), 0, 1);
                return Math.min(availableWatts, Math.max(idle, ratedWatts * coordinate * coordinate / (STEPS * STEPS)));
            }
            previous = next;
        }
        return availableWatts;
    }

    private static double resistance(double v, double mass, int shinkansenCars) {
        if (shinkansenCars > 0) {
            // JICA 12345716_01, Table 1.31. kgf/t with V in km/h, converted to N for the consist.
            double kmh = v * 3.6;
            return 9.80665 * ((1.60 + .035 * kmh) * mass / 1000
                + (.0197 + .00241 * shinkansenCars) * kmh * kmh);
        }
        return ROLLING_RESISTANCE + AERODYNAMIC_DRAG * v * v;
    }

    public double kilograms() {
        return kilograms;
    }

    public double ratedWatts() {
        return ratedWatts;
    }

    public double secondsTo95() {
        return secondsTo95;
    }

    public double nominalSpeed() {
        return speeds[STEPS];
    }

    public double maximumSpeed(double watts) {
        double p = coordinate(watts);
        int i = Math.min(STEPS - 1, (int)p);
        return lerp(p - i, speeds[i], speeds[i + 1]);
    }

    /** Unopposed drag in blocks/tick² when the E5 is below its holding power.
     * The existing acceleration tables contain only non-negative changes. */
    public double shinkansenDrag(double watts, double speed) {
        if (shinkansenCars <= 0 || speed == 0) return 0;
        double v = Math.abs(speed) * 20;
        double force = Math.max(0, watts) / Math.max(START_VELOCITY, v);
        return Math.max(0, resistance(v, kilograms, shinkansenCars) - force) / kilograms / 400;
    }

    public boolean shinkansen() {
        return shinkansenCars > 0;
    }

    public double accelerationAt(double watts, double speed) {
        if (ratedWatts <= 0 || speeds[STEPS] <= 0 || watts <= workBudget(kilograms, 0, Math.abs(speed) * 20, shinkansenCars)) {
            return 0;
        }
        double p = coordinate(watts);
        double s = Math.clamp(Math.abs(speed) / speeds[STEPS] * STEPS, 0, STEPS);
        int pi = Math.min(STEPS - 1, (int)p), si = Math.min(STEPS - 1, (int)s);
        double a = lerp(s - si, accelerations[pi * (STEPS + 1) + si], accelerations[pi * (STEPS + 1) + si + 1]);
        double b = lerp(s - si, accelerations[(pi + 1) * (STEPS + 1) + si], accelerations[(pi + 1) * (STEPS + 1) + si + 1]);
        return lerp(p - pi, a, b);
    }

    private double coordinate(double watts) {
        return ratedWatts > 0 ? Math.sqrt(Math.clamp(watts / ratedWatts, 0, 1)) * STEPS : 0;
    }

    private static double lerp(double fraction, double a, double b) {
        return a + fraction * (b - a);
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putInt("Version", 3);
        if (shinkansenCars > 0) {
            tag.putInt("ShinkansenCars", shinkansenCars);
        }
        tag.putDouble("Kilograms", kilograms);
        tag.putDouble("RatedWatts", ratedWatts);
        tag.putDouble("SecondsTo95", secondsTo95);
        tag.putIntArray("SpeedTable", bits(speeds));
        tag.putIntArray("AccelerationTable", bits(accelerations));
        return tag;
    }

    private static int[] bits(float[] values) {
        int[] bits = new int[values.length];
        for (int i = 0; i < bits.length; i++) {
            bits[i] = Float.floatToIntBits(values[i]);
        }
        return bits;
    }

    private static float[] values(int[] bits, int length) {
        if (bits.length != length) {
            throw new IllegalArgumentException("Invalid saved train performance table length");
        }
        float[] values = new float[length];
        for (int i = 0; i < length; i++) {
            values[i] = Float.intBitsToFloat(bits[i]);
            if (!Float.isFinite(values[i]) || values[i] < 0) {
                throw new IllegalArgumentException("Invalid saved train performance value");
            }
        }
        return values;
    }

    public static TrainPerformance load(CompoundTag tag) {
        double mass = tag.getDouble("Kilograms"), power = tag.getDouble("RatedWatts"), time = tag.getDouble("SecondsTo95");
        if (!Double.isFinite(mass) || mass < 1 || !Double.isFinite(power) || power < 0 || !Double.isFinite(time) || time < -1) {
            throw new IllegalArgumentException("Invalid saved train performance");
        }
        float[] savedSpeeds = values(tag.getIntArray("SpeedTable"), STEPS + 1);
        float[] savedAccelerations = values(tag.getIntArray("AccelerationTable"), (STEPS + 1) * (STEPS + 1));
        if (tag.getInt("Version") < 3) {
            // One-time physics migration uses saved measurements; never reads the carriage blocks.
            return assemble(mass, power);
        }
        for (float acceleration : savedAccelerations) {
            if (acceleration > MAX_ACCELERATION / 400 + 1e-9) {
                throw new IllegalArgumentException("Saved train acceleration exceeds the physical limit");
            }
        }
        return new TrainPerformance(mass, power, time, savedSpeeds, savedAccelerations,
            Math.clamp(tag.getInt("ShinkansenCars"), 0, 32));
    }
}
