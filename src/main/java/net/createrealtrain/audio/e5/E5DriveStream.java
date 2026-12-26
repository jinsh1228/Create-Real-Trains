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

/** CC BY field recordings plus load-dependent resynthesis of a U12 departure spectrum.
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
    private final E5PassBy encounter;
    private double departureRead, rollingRead, brakingRead, brake, enclosure;
    private final ByteBuffer pcm = ByteBuffer.allocateDirect(3072).order(ByteOrder.LITTLE_ENDIAN);
    private final Supplier<VvvfSynth.Control> controls;
    private final DoubleSupplier gain;
    private final DoubleSupplier cabin;
    private double wheelPhase, carrier, platformRead, openRead, filtered, drive, speed, level;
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

    public E5DriveStream(Supplier<VvvfSynth.Control> controls, DoubleSupplier gain, DoubleSupplier cabin) {
        this(controls, gain, cabin, new E5PassBy());
    }

    public E5DriveStream(Supplier<VvvfSynth.Control> controls, DoubleSupplier gain, DoubleSupplier cabin,
                         E5PassBy encounter) {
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

    @Override public AudioFormat getFormat() { return FORMAT; }

    @Override public synchronized ByteBuffer read(int bytes) {
        if (closed) {
            return null;
        }
        pcm.clear();
        var control = controls.get();
        int count = Math.clamp(bytes / 2, 0, pcm.capacity() / 2);
        double requested = control.powered() ? control.load() * control.supplyRatio() : 0;
        double target = control.speedMps();
        boolean inside = cabin.getAsDouble() > .5;
        int noseStart = encounter.reserve(count, NOSE.length, inside);
        int noseRead = noseStart;
        if (TRIAL && noseStart == 0 && count > 0) com.mojang.logging.LogUtils.getLogger().info(
                "E5 audio: pass {} started at {} km/h, {} frames", encounter.sequence(), target * 3.6, NOSE.length);
        double brakeDemand = control.braking() ? control.load() : 0;
        double volume = Math.clamp(gain.getAsDouble(), 0, 2);
        for (int i = 0; i < count; i++) {
            speed += (target - speed) * .001;
            drive += (requested - drive) * .0007;
            level += ((target > .02 ? volume : 0) - level) * .002;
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
            double wind = roll * (.18 * Math.sqrt(fraction) + .92 * fraction * fraction);
            double exterior = wind * (1 - .74 * slow) + bed * moving * slow
                    + blast * .86 * fraction;
            filtered += (exterior - filtered) * (.85 - .785 * enclosure);
            // 860 mm wheel and 82:31 gear. Slip, PWM bands and cabin attenuation are approximations.
            double shaft = speed * (82. / 31) / (.86 * Math.PI);
            double hz = Math.max(0, 2 * shaft + (control.braking() ? -2 : 2) * drive);
            wheelPhase = (wheelPhase + Math.TAU * hz / RATE) % Math.TAU;
            double motor = (.068 * tone(wheelPhase * 2) + .03 * tone(wheelPhase * 6)
                + .043 * pulse(hz)) * drive * (1 - .62 * fraction);
            double value = level * (filtered * (1 - .20 * enclosure) + motor * (1 - .44 * enclosure));
            pcm.putShort((short) (Math.clamp(value, -.99, .99) * 32767));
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

    @Override public synchronized void close() { closed = true; }
}
