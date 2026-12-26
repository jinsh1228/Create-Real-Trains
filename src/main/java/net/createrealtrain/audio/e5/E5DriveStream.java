package net.createrealtrain.audio.e5;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import javax.sound.sampled.AudioFormat;
import net.createtraincontrol.client.sound.VvvfAudio;
import net.createtraincontrol.train.sound.VvvfSynth;
import net.minecraft.client.sounds.AudioStream;

/** CC BY field recordings and U12 equipment texture with speed-dependent U1/U19 spectral peaks.
 * The mixer reads immutable samples and volatile controls only. See docs/e5.md. */
public final class E5DriveStream implements AudioStream {
    private static final int RATE = 24_000;
    private static final boolean TRIAL = System.getProperty("createtraincontrol.docShots") != null;
    private static final AudioFormat FORMAT = new AudioFormat(RATE, 16, 1, true, false);
    private static final short[] PLATFORM = samples("platform");
    private static final short[] OPEN = samples("open");
    private static final short[] DEPARTURE = samples("departure");
    private static final short[] ROLLING = samples("rolling");
    private static final short[] BRAKING = samples("braking");
    private static final short[] NOSE = samples("nose");
    private static final short[] EXCITATION = samples("excitation");
    private static final short[] MOTOR = samples("motor");
    private static final short[] RUSH = samples("rush");
    private static final AudioFormat STEREO = new AudioFormat(RATE, 16, 2, true, false);
    private final E5PassBy encounter;
    private final Supplier<E5CabinMix> listener;
    private double floor, floorPan, traction, air, minus, plus, across, frontPan, oppositeLow;
    private double departureRead, rollingRead, brakingRead, brake, enclosure;
    private double motorRead, rushRead, motorGain, windLow;
    private final ByteBuffer pcm = ByteBuffer.allocateDirect(3072).order(ByteOrder.LITTLE_ENDIAN);
    private final Supplier<VvvfSynth.Control> controls;
    private final DoubleSupplier gain;
    private final DoubleSupplier cabin;
    private double wheelPhase, carrier, platformRead, openRead, filtered, drive, speed, level;
    private double regenMix, lowerPhase, upperPhase;
    private boolean closed;
    private int jitterTime, seed = 514;
    private double deviation, deviationTarget;

    // One cycle reconstructed from five harmonics of the recorded U12 equipment noise.
    private static double tone(double phase) {
        double cycles = phase / Math.TAU;
        return sample(EXCITATION, (cycles - Math.floor(cycles)) * EXCITATION.length % EXCITATION.length);
    }

    // E5 inductor measurement, pattern 1. The spread and changeover speeds are estimates.
    private double pulse(double hz) {
        if (--jitterTime <= 0) {
            seed = 1664525 * seed + 1013904223;
            deviationTarget = seed * (36.0 / 2147483648.0);
            jitterTime = 43 + (seed & 63);
        }
        deviation += .045 * (deviationTarget - deviation);
        double unipolar = Math.clamp((hz - 18) / 14, 0, 1);
        double synchronous = Math.clamp((hz - 87) / 14, 0, 1);
        double single = Math.clamp((hz - 123) / 16, 0, 1);
        carrier = (carrier + Math.TAU * (500 + .5 * deviation) / RATE) % Math.TAU;
        double fundamental = Math.sin(wheelPhase);
        // The 500 Hz dipolar's dominant band is the second carrier harmonic.
        double dipole = .27 * tone(carrier + 2 * fundamental) + tone(2 * carrier - fundamental);
        double unipole = tone(2 * carrier + 2.2 * fundamental) + .32 * tone(4 * carrier - fundamental);
        double pulses = tone(3 * wheelPhase) * (1 - single) + single * tone(wheelPhase);
        return (1 - synchronous) * ((1 - unipolar) * dipole + unipolar * unipole) + synchronous * pulses;
    }

    private static double fade(double x) {
        double t = Math.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    // Only peak frequencies and elapsed times were measured in the cabins. Speeds,
    // relative levels and which peaks are load-dependent are listening estimates.
    private double runningBands(double kmh, double equipment) {
        if (kmh < 53) {
            // U1: 130 -> 215 Hz in 5.5 s at the game's 1.7 km/h/s starting acceleration.
            // The descent changes slope near 177 Hz. Round the knee over 1 km/h.
            double launch = 130.08 + (kmh - 14) * (84.72 / 9.35);
            double descent = 177.47 + (kmh - 18) * (11.11 - 4.763 * fade(kmh - 17.5));
            double lower = launch + (descent - launch) * regenMix;
            double upper = 373 + 1.25 * descent;
            lowerPhase = (lowerPhase + Math.TAU * lower / RATE) % Math.TAU;
            upperPhase = (upperPhase + Math.TAU * upper / RATE) % Math.TAU;
            return fade((kmh - 2) / 7) * fade((53 - kmh) / 26)
                    * (.054 * tone(lowerPhase) + .031 * regenMix * tone(upperPhase));
        }
        if (kmh < 90) return 0;
        // U19: paired lines rose by 54.1 Hz in 18 s and 179.8 Hz in 24 s.
        // Reuse the phase accumulators only beyond the silent gap. Keep the upper
        // line sinusoidal to avoid folding the U12 fifth harmonic above Nyquist.
        double offset = Math.min(kmh, 320) - 200;
        double lower = 738.72 + offset * (54.1 / 15);
        double upper = 1884.74 + offset * (179.82 / 20);
        lowerPhase = (lowerPhase + Math.TAU * lower / RATE) % Math.TAU;
        upperPhase = (upperPhase + Math.TAU * upper / RATE) % Math.TAU;
        return fade((kmh - 90) / 60) * (1 + .48 * equipment)
                * (.034 * tone(lowerPhase) + (.025 - .009 * regenMix) * Math.sin(upperPhase));
    }

    public E5DriveStream(Supplier<VvvfSynth.Control> controls, DoubleSupplier gain, DoubleSupplier cabin) {
        this(controls, gain, cabin, new E5PassBy());
    }

    public E5DriveStream(Supplier<VvvfSynth.Control> controls, DoubleSupplier gain, DoubleSupplier cabin,
                         E5PassBy encounter) {
        this(controls, gain, cabin, encounter, null);
    }

    /** Stereo buffers in the passenger's frame avoid world-source lag at high speed. */
    public E5DriveStream(Supplier<VvvfSynth.Control> controls, DoubleSupplier gain, DoubleSupplier cabin,
                         E5PassBy encounter, Supplier<E5CabinMix> listener) {
        this.listener = listener;
        this.encounter = encounter;
        this.controls = controls;
        this.gain = gain;
        this.cabin = cabin;
    }

    private static short[] samples(String name) {
        try (var stream = E5DriveStream.class.getResourceAsStream("/net/createrealtrain/audio/e5/" + name + ".pcm")) {
            if (stream == null) {
                throw new IOException("Missing E5 sample " + name);
            }
            var data = ByteBuffer.wrap(stream.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
            short[] result = new short[data.remaining()];
            data.get(result);
            return result;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static double sample(short[] data, double cursor) {
        int i = (int) cursor;
        int j = i + 1 == data.length ? 0 : i + 1;
        return (data[i] + (data[j] - data[i]) * (cursor - i)) / 32768.0;
    }

    @Override public AudioFormat getFormat() { return listener == null ? FORMAT : STEREO; }

    @Override public synchronized ByteBuffer read(int bytes) {
        if (closed) {
            return null;
        }
        pcm.clear();
        var control = controls.get();
        var room = listener == null ? null : listener.get();
        int count = room == null ? Math.clamp(bytes / 2, 0, pcm.capacity() / 2)
                : Math.clamp(bytes / 4, 0, 640); // four queued stereo buffers span at most 107 ms
        double requested = control.powered() ? control.load() * control.supplyRatio() : 0;
        double target = control.speedMps();
        boolean inside = room != null || cabin.getAsDouble() > .5;
        int noseStart = encounter.reserve(count, NOSE.length, inside);
        int noseRead = noseStart;
        if (TRIAL && noseStart == 0 && count > 0) com.mojang.logging.LogUtils.getLogger().info(
                "E5 audio: pass {} started at {} km/h, {} frames", encounter.sequence(), target * 3.6, NOSE.length);
        double brakeDemand = control.braking() ? control.load() : 0;
        double volume = Math.clamp(gain.getAsDouble(), 0, 2);
        for (int i = 0; i < count; i++) {
            speed += (target - speed) * .001;
            drive += (requested - drive) * .0007;
            regenMix += ((control.braking() ? 1 : 0) - regenMix) * .0007;
            level += ((target > .02 ? 1 : 0) - level) * .002;
            // The motor slider must not turn off the independent pass, wind or rolling layers.
            motorGain += (volume - motorGain) * .001;
            double fraction = Math.clamp(speed / (320 / 3.6), 0, 1);
            double cross = Math.clamp((speed - 40) / 34, 0, 1);
            double roll = sample(PLATFORM, platformRead) * (1 - cross) + .56 * sample(OPEN, openRead) * cross;
            platformRead = (platformRead + Math.clamp(speed / 75, .32, 1.1)) % PLATFORM.length;
            openRead = (openRead + Math.clamp(speed / 88.89, .45, 1.04)) % OPEN.length;
            // Rolling noise survives coasting. The low-speed squeal is gated separately from the air release.
            brake += (brakeDemand - brake) * .00052;
            enclosure += ((inside ? 1 : 0) - enclosure) * .001;
            double slow = Math.clamp((45 - speed) / 24, 0, 1);
            double moving = Math.clamp(speed / 1.55, 0, 1);
            double friction = Math.clamp((19 - speed) / 10, 0, 1) * brake;
            double bed = sample(ROLLING, rollingRead) * (.066 + .24 * Math.min(1, speed / 22))
                + sample(DEPARTURE, departureRead) * (.08 + .24 * drive) * (1 - brake)
                    * Math.clamp((13 - speed) / 8, 0, 1)
                + sample(BRAKING, brakingRead) * friction * .185;
            departureRead = (departureRead + .96 + .07 * drive) % DEPARTURE.length;
            rollingRead = (rollingRead + Math.clamp(.46 + speed / 33, .46, 1.32)) % ROLLING.length;
            brakingRead = (brakingRead + .991 + .015 * brake) % BRAKING.length;
            double blast = noseRead < NOSE.length ? NOSE[noseRead++] / 32768.0 : 0;
            // Two distinct recorded passes, with unsynchronised loops. Air turbulence builds up
            // at line speed and continues during coasting, even after the nose has gone by.
            double rush = sample(RUSH, rushRead);
            rushRead = (rushRead + .72 + .29 * fraction) % RUSH.length;
            double wind = roll * (.16 * Math.sqrt(fraction) + .67 * fraction * fraction);
            double exterior = wind * (1 - .74 * slow) + bed * moving * slow
                    + blast * .86 * fraction;
            filtered += (exterior - filtered) * (.85 - .67 * enclosure);
            windLow += (rush - windLow) * .21;
            double turbulence = (rush + (windLow - rush) * .62 * enclosure)
                    * fraction * (.26 + .64 * fraction);
            // 860 mm wheel and 82:31 gear. Slip, PWM bands and cabin attenuation are approximations.
            double shaft = speed * (82. / 31) / (.86 * Math.PI);
            double hz = Math.max(0, 2 * shaft + (2 - 4 * regenMix) * drive);
            wheelPhase = (wheelPhase + Math.TAU * hz / RATE) % Math.TAU;
            // U12 field recording for the equipment texture, with measured harmonics following
            // shaft speed under traction and regeneration. No powered whine in neutral.
            double equipment = sample(MOTOR, motorRead);
            motorRead = (motorRead + .91 + fraction * .23 + drive * .025) % MOTOR.length;
            double motor = (.42 * equipment + .056 * tone(wheelPhase * 2)
                + .038 * tone(wheelPhase * 6) + .056 * pulse(hz) + runningBands(speed * 3.6, equipment))
                * drive * moving * (1 - .24 * fraction) * motorGain;
            if (room == null) {
                put(level * (filtered * (1 - .28 * enclosure) + turbulence + motor * (1 - .16 * enclosure)));
                continue;
            }
            // Smooth walking past the partitions and rotations of the listener independently of train speed.
            floor += (room.floor() - floor) * .0012;
            floorPan += (room.floorPan() - floorPan) * .0012;
            traction += (room.drive() - traction) * .0012;
            air += (room.air() - air) * .0012;
            minus += (room.minusWindow() - minus) * .0012;
            plus += (room.plusWindow() - plus) * .0012;
            across += (room.across() - across) * .0012;
            frontPan += (room.frontPan() - frontPan) * .0012;
            double opposite = sample(RUSH, (rushRead + RUSH.length * .413) % RUSH.length);
            oppositeLow += (opposite - oppositeLow) * .21;
            double otherAir = (opposite * .38 + oppositeLow * .62) * fraction * (.26 + .64 * fraction);
            double underfloor = filtered * .72 * floor + motor * .84 * traction;
            // Decorrelated sides of the vehicle. Rotate the field into the listener's left and right ears.
            double leftAir = turbulence * minus, rightAir = otherAir * plus;
            double common = .61 * air * (leftAir + rightAir);
            double side = .35 * air * across * (rightAir - leftAir) + common * frontPan;
            put(level * (underfloor * (1 - floorPan) + common - side));
            put(level * (underfloor * (1 + floorPan) + common + side));
        }
        if (TRIAL && noseStart < NOSE.length && noseRead == NOSE.length) {
            com.mojang.logging.LogUtils.getLogger().info("E5 audio: end of nose sample {}", encounter.sequence());
        }
        VvvfAudio.STREAM_FRAMES.addAndGet(count);
        VvvfAudio.STREAM_READS.incrementAndGet();
        if (control.braking() && control.powered()) {
            VvvfAudio.BRAKE_FRAMES.addAndGet(count);
        }
        return pcm.flip();
    }

    private void put(double value) {
        double peak = Math.abs(value);
        if (peak > .77) value = Math.copySign(.77 + .21 * Math.tanh((peak - .77) / .21), value);
        pcm.putShort((short) (value * 32767));
    }

    @Override public synchronized void close() { closed = true; }
}
