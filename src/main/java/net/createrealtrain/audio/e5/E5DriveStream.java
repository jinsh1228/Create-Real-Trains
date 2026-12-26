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

/** CC BY 3.0 field recordings (Tohoku Railway Movies), with a separately modelled induction drive.
 * The mixer reads immutable samples and volatile controls only. See docs/e5.md. */
public final class E5DriveStream implements AudioStream {
    private static final int RATE = 24_000;
    private static final AudioFormat FORMAT = new AudioFormat(RATE, 16, 1, true, false);
    private static final short[] PLATFORM = samples("platform");
    private static final short[] OPEN = samples("open");
    private final ByteBuffer pcm = ByteBuffer.allocateDirect(2048).order(ByteOrder.LITTLE_ENDIAN);
    private final Supplier<VvvfSynth.Control> controls;
    private final DoubleSupplier gain;
    private final DoubleSupplier cabin;
    private double wheelPhase, carrier, platformRead, openRead, filtered, drive, speed, level;
    private boolean closed;
    private int jitterTime, seed = 514;
    private double deviation, deviationTarget;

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
        double dipole = .27 * Math.sin(carrier + 2 * fundamental) + Math.sin(2 * carrier - fundamental);
        double unipole = Math.sin(2 * carrier + 2.2 * fundamental) + .32 * Math.sin(4 * carrier - fundamental);
        double pulses = Math.sin(3 * wheelPhase) * (1 - single) + single * fundamental;
        return (1 - synchronous) * ((1 - unipolar) * dipole + unipolar * unipole) + synchronous * pulses;
    }

    public E5DriveStream(Supplier<VvvfSynth.Control> controls, DoubleSupplier gain, DoubleSupplier cabin) {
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
        int count = Math.clamp(bytes / 2, 0, 768);
        double requested = control.powered() ? control.load() * control.supplyRatio() : 0;
        double target = control.speedMps();
        boolean inside = cabin.getAsDouble() > .5;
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
            filtered += (roll - filtered) * (inside ? .065 : .85);
            // 860 mm wheel and 82:31 gear. Slip, PWM bands and cabin attenuation are approximations.
            double shaft = speed * (82. / 31) / (.86 * Math.PI);
            double hz = Math.max(0, 2 * shaft + (control.braking() ? -2 : 2) * drive);
            wheelPhase = (wheelPhase + Math.TAU * hz / RATE) % Math.TAU;
            double motor = (.075 * Math.sin(wheelPhase * 2) + .036 * Math.sin(wheelPhase * 6)
                + .043 * pulse(hz)) * drive * (1 - .62 * fraction);
            double noise = filtered * (.18 * Math.sqrt(fraction) + .92 * fraction * fraction);
            double value = level * (noise + motor * (inside ? .56 : 1));
            pcm.putShort((short) (Math.clamp(value, -.99, .99) * 32767));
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
