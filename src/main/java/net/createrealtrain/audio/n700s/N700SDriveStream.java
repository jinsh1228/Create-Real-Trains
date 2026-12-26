package net.createrealtrain.audio.n700s;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import javax.sound.sampled.AudioFormat;
import net.createrealtrain.audio.e5.E5CabinMix;
import net.createrealtrain.audio.e5.E5PassBy;
import net.createtraincontrol.client.sound.VvvfAudio;
import net.createtraincontrol.train.sound.VvvfSynth;
import net.minecraft.client.sounds.AudioStream;

/** J-series field recordings. The audio thread reads control snapshots only.
 * Source times, measurements and estimated transfer functions are in docs/n700s-audio.md. */
public final class N700SDriveStream implements AudioStream {
    private static final int RATE = 24_000;
    private static final AudioFormat MONO = new AudioFormat(RATE, 16, 1, true, false);
    private static final AudioFormat STEREO = new AudioFormat(RATE, 16, 2, true, false);
    private static final short[] START = bank("departure");
    private static final short[] TRACTION = bank("traction");
    private static final short[] INVERTER = bank("inverter");
    private static final short[] RUNNING = bank("rolling");
    private static final short[] WHEEL = bank("wheel");
    private static final short[] BRAKE = bank("braking");
    private static final short[] CABIN = bank("floor");
    private static final short[] NOSE = bank("nose");
    private static final short[] AIR = bank("rush");

    private static short[] bank(String id) {
        String path = "/net/createrealtrain/audio/n700s/" + id + ".pcm";
        try (var input = N700SDriveStream.class.getResourceAsStream(path)) {
            if (input == null) throw new IOException("Missing N700S recording " + path);
            byte[] bytes = input.readAllBytes();
            if (bytes.length < 4 || (bytes.length & 1) != 0) throw new IOException("Invalid " + path);
            short[] samples = new short[bytes.length / 2];
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples);
            return samples;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class Loop {
        private final short[] data;
        private double pos;
        Loop(short[] data, double offset) {
            this.data = data;
            pos = data.length * offset;
        }
        double sample(double step) {
            int i = (int) pos;
            int next = i + 1 == data.length ? 0 : i + 1;
            double v = data[i] + (pos - i) * (data[next] - data[i]);
            pos += step;
            if (pos >= data.length) pos -= data.length;
            return v / 32768.;
        }
    }

    private final Loop starting = new Loop(START, 0);
    private final Loop motor = new Loop(TRACTION, 0);
    // Independent positions avoid the two audible orders comb-filtering the J1 layer.
    private final Loop highOrder = new Loop(TRACTION, .21);
    private final Loop lowOrder = new Loop(TRACTION, .69);
    private final Loop converter = new Loop(INVERTER, .33);
    private final Loop running = new Loop(RUNNING, .21);
    private final Loop wheel = new Loop(WHEEL, 0);
    private final Loop squeal = new Loop(BRAKE, .38);
    private final Loop secondarySqueal = new Loop(BRAKE, .89);
    private final Loop cabinFloor = new Loop(CABIN, .15);
    private final Loop leftWind = new Loop(AIR, 0);
    private final Loop rightWind = new Loop(AIR, .461);

    private final Supplier<VvvfSynth.Control> controls;
    private final DoubleSupplier gain;
    private final DoubleSupplier cabin;
    private final E5PassBy encounter;
    private final Supplier<E5CabinMix> listener;
    private final ByteBuffer pcm = ByteBuffer.allocateDirect(3072).order(ByteOrder.LITTLE_ENDIAN);
    private double speed, power, braking, driveVolume, moving, seal;
    private double leftLow, rightLow, bodyLow;
    private double floor, pan, traction, air, minus, plus, across, front;
    private boolean closed;

    public N700SDriveStream(Supplier<VvvfSynth.Control> controls, DoubleSupplier gain, DoubleSupplier cabin) {
        this(controls, gain, cabin, new E5PassBy());
    }

    public N700SDriveStream(Supplier<VvvfSynth.Control> controls, DoubleSupplier gain, DoubleSupplier cabin,
                             E5PassBy encounter) {
        this(controls, gain, cabin, encounter, null);
    }

    public N700SDriveStream(Supplier<VvvfSynth.Control> controls, DoubleSupplier gain, DoubleSupplier cabin,
                             E5PassBy encounter, Supplier<E5CabinMix> listener) {
        this.controls = controls;
        this.gain = gain;
        this.cabin = cabin;
        this.encounter = encounter;
        this.listener = listener;
    }

    private static double smooth(double x) {
        double t = Math.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private void write(double v) {
        double magnitude = Math.abs(v);
        if (magnitude > .78) v = Math.copySign(.78 + .205 * Math.tanh((magnitude - .78) / .205), v);
        pcm.putShort((short) Math.round(v * 32767));
    }

    @Override public AudioFormat getFormat() {
        return listener == null ? MONO : STEREO;
    }

    @Override public synchronized ByteBuffer read(int bytes) {
        if (closed) return null;
        pcm.clear();
        VvvfSynth.Control state = controls.get();
        boolean stereo = listener != null;
        E5CabinMix room = stereo ? listener.get() : null;
        boolean inside = stereo || cabin.getAsDouble() > .5;
        int frames = Math.clamp(bytes / (stereo ? 4 : 2), 0, stereo ? 640 : 1024);
        int nose = encounter.reserve(frames, NOSE.length, inside);
        double load = state.powered() ? state.load() * state.supplyRatio() : 0;
        double brake = state.braking() ? state.load() : 0;
        double volume = gain.getAsDouble();
        volume = Double.isFinite(volume) ? Math.clamp(volume, 0, 2) : 0;
        double movingTarget = state.speedMps() > .02 ? 1 : 0;
        for (int n = 0; n < frames; n++) {
            speed += .0011 * (state.speedMps() - speed);
            power += .00065 * (load - power);
            braking += .00078 * (brake - braking);
            driveVolume += .001 * (volume - driveVolume);
            moving += .0019 * (movingTarget - moving);
            seal += .0011 * ((inside ? 1 : 0) - seal);
            double fraction = Math.min(1, speed * .012); // 300 km/h
            double crawl = smooth(speed / 1.15);
            double fast = smooth((speed - 11) / 35);
            double middle = smooth((speed - 2) / 12);
            double track = running.sample(.76 + .36 * middle + .085 * fast);
            double joints = wheel.sample(.68 + .46 * middle + .081 * fast);
            double start = starting.sample(.932 + .074 * middle);
            double friction = .83 * squeal.sample(.947 + .034 * braking)
                + .49 * secondarySqueal.sample(1.042 - .016 * braking);
            // A pneumatic brake can remain audible with no supply. Regeneration cannot.
            double rolling = track * (.31 + .30 * middle) * (1 - .56 * fast)
                + joints * middle * (.35 - .23 * fast)
                + friction * braking * (.43 - .32 * seal) * (1 - smooth((speed - 7) / 15));
            bodyLow += .151 * (rolling - bodyLow);
            double muffled = rolling + .80 * seal * (bodyLow - rolling);

            // Use the recorded order at J1 departure. Its observed slope is about
            // 20 Hz/s. Low and high ranges crossfade to the broader equipment bed.
            double order = Math.clamp((29 * speed + 5 * power * (1 - 2 * braking)) / 155, .25, 9.25);
            double fundamental = motor.sample(order);
            // J9, car 8, near Fukuyama. The 524 Hz equipment band holds at low speed.
            // Estimated vehicle speeds put the 815..1102 and 547..671 Hz sweeps
            // over the middle of the acceleration. Resample licensed J1 material.
            double locked = 1 - smooth((speed - 7) / 7);
            double equipment = converter.sample(locked * (524.34 / 506.64)
                + (1 - locked) * (.78 + .16 * middle + .17 * fast + .04 * power));
            double sweep = smooth((speed - 10) / 8) * (1 - smooth((speed - 32) / 15))
                * (.21 + .79 * seal) * (1 - .73 * braking);
            double upper = highOrder.sample(Math.clamp(39.90 * speed / 154, .5, 11.8));
            double lower = lowOrder.sample(Math.clamp((19.11 * speed + 62.5) / 154, .5, 6.4));
            double electrical = (start * .51 * (1 - middle)
                + fundamental * (.69 - .61 * fast - .155 * sweep)
                + equipment * (.11 + .35 * middle - .25 * fast + .09 * seal * locked)
                + sweep * (.42 * upper + .36 * lower))
                * power * driveVolume * (1 - .29 * braking);

            double pressure = nose < NOSE.length ? NOSE[nose++] / 32768. : 0;
            double rush = leftWind.sample(.73 + .275 * fraction);
            double wind = fraction * (.30 + .66 * fraction);
            leftLow += .155 * (rush - leftLow);
            double left = wind * (rush + .82 * seal * (leftLow - rush));
            double floorNoise = cabinFloor.sample(.60 + .42 * fraction)
                * (.25 * middle + .39 * fraction) * seal;
            double level = moving * crawl;
            if (!stereo) {
                write(level * (muffled + electrical + floorNoise + left + .88 * fraction * pressure));
                continue;
            }
            // Opposite windows receive decorrelated copies. Rotation and distance
            // from the bogies come from a tick-side immutable cabin snapshot.
            if (room != null) {
                floor += .0012 * (room.floor() - floor);
                pan += .0012 * (room.floorPan() - pan);
                traction += .0012 * (room.drive() - traction);
                air += .0012 * (room.air() - air);
                minus += .0012 * (room.minusWindow() - minus);
                plus += .0012 * (room.plusWindow() - plus);
                across += .0012 * (room.across() - across);
                front += .0012 * (room.frontPan() - front);
            }
            double other = rightWind.sample(.725 + .278 * fraction);
            rightLow += .155 * (other - rightLow);
            double right = wind * (.18 * other + .82 * rightLow);
            double under = floor * (.63 * muffled + floorNoise) + .79 * traction * electrical;
            double sum = .40 * air * (left * minus + right * plus);
            double side = .275 * air * across * (right * plus - left * minus) + front * sum;
            write(level * (under * (1 - pan) + sum - side));
            write(level * (under * (1 + pan) + sum + side));
        }
        VvvfAudio.STREAM_FRAMES.addAndGet(frames);
        VvvfAudio.STREAM_READS.incrementAndGet();
        if (state.braking() && state.powered()) VvvfAudio.BRAKE_FRAMES.addAndGet(frames);
        return pcm.flip();
    }

    @Override public synchronized void close() {
        closed = true;
    }
}
