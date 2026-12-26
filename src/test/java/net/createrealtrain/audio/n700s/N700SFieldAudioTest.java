package net.createrealtrain.audio.n700s;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashSet;
import java.util.concurrent.atomic.AtomicReference;
import net.createrealtrain.audio.E235Horn;
import net.createrealtrain.audio.e5.E5CabinMix;
import net.createrealtrain.audio.e5.E5PassBy;
import net.createtraincontrol.train.sound.VvvfSynth.Control;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class N700SFieldAudioTest {
    private static final int RATE = 24_000;
    private static final Control LINE_SPEED = new Control(300 / 3.6, 1, true, false);

    private static short[] read(N700SDriveStream stream, int frames) {
        var format = stream.getFormat();
        assertEquals(RATE, format.getSampleRate(), 0);
        assertEquals(16, format.getSampleSizeInBits());
        assertFalse(format.isBigEndian());
        int channels = format.getChannels();
        short[] samples = new short[frames * channels];
        int peak = 0;
        for (int i = 0; i < samples.length;) {
            // Odd byte requests and the last partial block must not split a stereo frame.
            int request = Math.min(8191, (samples.length - i) * 2 + 1);
            var bytes = stream.read(request);
            assertNotNull(bytes);
            assertTrue(bytes.isDirect());
            assertEquals(ByteOrder.LITTLE_ENDIAN, bytes.order());
            assertTrue(bytes.remaining() > 0 && bytes.remaining() <= request);
            assertEquals(0, bytes.remaining() % format.getFrameSize());
            while (bytes.hasRemaining()) {
                short value = bytes.getShort();
                samples[i++] = value;
                peak = Math.max(peak, Math.abs((int) value));
            }
        }
        assertTrue(peak <= 32_280, "PCM limiter headroom lost, peak " + peak);
        return samples;
    }

    private static double rms(short[] samples) {
        double sum = 0;
        for (short value : samples) sum += (double) value * value;
        return Math.sqrt(sum / samples.length);
    }

    private static short[] mono(Control control, double gain, E5PassBy pass) {
        try (var stream = new N700SDriveStream(() -> control, () -> gain, () -> 0, pass)) {
            assertEquals(1, stream.getFormat().getChannels());
            return read(stream, RATE * 2);
        }
    }

    private static double energy(short[] samples, int center) {
        // Goertzel bins over the final second. Use a band, as the reference was recorded on board.
        double energy = 0;
        for (int hz = center - 40; hz <= center + 40; hz++) {
            double c = 2 * Math.cos(Math.TAU * hz / RATE), a = 0, b = 0;
            for (int i = samples.length - RATE; i < samples.length; i++) {
                double v = samples[i] + c * a - b;
                b = a;
                a = v;
            }
            energy += a * a + b * b - c * a * b;
        }
        return energy;
    }

    @Test void poweredCabinHasTwoRisingOrdersAtFukuyamaAndNoResidualWhenPowerIsCut() {
        for (double speed : new double[]{26.1, 30.0}) {
            short[] powered;
            try (var stream = new N700SDriveStream(() -> new Control(speed, 1, true, false), () -> 1, () -> 1)) {
                powered = read(stream, RATE * 2);
            }
            short[] coasting;
            try (var stream = new N700SDriveStream(() -> new Control(speed, 1, false, false), () -> 1, () -> 1)) {
                coasting = read(stream, RATE * 2);
            }
            for (int center : new int[]{(int)(39.9 * speed), (int)(19.11 * speed + 62.5)}) {
                assertTrue(energy(powered, center) > 1.5 * energy(coasting, center), "Missing " + center + " Hz");
            }
        }
    }

    private static void approach(E5PassBy pass) {
        for (int distance = 80; distance >= 20; distance -= 4) {
            pass.track(distance, LINE_SPEED.speedMps(), false);
        }
    }

    @Test
    void fullLoadPassAndBrakingStayWithinPcmRangeAndStopFadesToSilence() {
        var control = new AtomicReference<>(new Control(0, 1, true, false));
        var pass = new E5PassBy();
        var stream = new N700SDriveStream(control::get, () -> 2, () -> 0, pass);
        try (stream) {
            assertEquals(0, rms(read(stream, RATE)));
            control.set(LINE_SPEED);
            approach(pass);
            assertTrue(rms(read(stream, RATE * 5)) > 1000);
            control.set(new Control(7, 1, true, true));
            assertTrue(rms(read(stream, RATE * 5)) > 1000);
            control.set(new Control(0, 1, false, true, 0));
            read(stream, RATE);
            assertEquals(0, rms(read(stream, RATE * 2)));
            control.set(new Control(5, .7, true, false));
            assertTrue(rms(read(stream, RATE)) > 1000);
        }
        assertNull(stream.read(256));
    }

    @Test
    void supplyAndMotorSliderOnlyGateTraction() {
        var coast = mono(new Control(7, 0, false, false), 1, new E5PassBy());
        var traction = new Control(7, .95, true, false);
        assertTrue(rms(coast) > 700);
        assertArrayEquals(coast, mono(traction, 0, new E5PassBy()));
        assertArrayEquals(coast, mono(new Control(7, .95, true, false, 0), 1, new E5PassBy()));
        assertTrue(rms(mono(traction, 1, new E5PassBy())) > 1.1 * rms(coast));
        var noSupplyBrake = mono(new Control(7, 1, false, true, 0), 1, new E5PassBy());
        assertTrue(rms(noSupplyBrake) > 1.05 * rms(coast));
    }

    private static short[] cabin(E5PassBy pass, double across) {
        var room = E5CabinMix.at(true, 2.32, 0, -16, 16, across, 0, false);
        try (var stream = new N700SDriveStream(() -> LINE_SPEED, () -> 2, () -> 1, pass, () -> room)) {
            assertEquals(2, stream.getFormat().getChannels());
            return read(stream, RATE * 2);
        }
    }

    @Test
    void switchingPlatformCabinAndBackDoesNotReplayTheNoseOrSwapSpeakers() {
        var pass = new E5PassBy();
        approach(pass);
        assertEquals(1, pass.sequence());
        try (var outside = new N700SDriveStream(() -> LINE_SPEED, () -> 1, () -> 0, pass)) {
            read(outside, RATE / 4);
        }
        // VvvfAudio reopens a stream when the point of view moves through a door.
        short[] inside = cabin(pass, 1);
        assertTrue(rms(inside) > 1000);
        assertArrayEquals(cabin(new E5PassBy(), 1), inside);
        short[] turned = cabin(new E5PassBy(), -1);
        assertFalse(Arrays.equals(inside, turned));
        for (int i = 0; i < inside.length; i += 2) {
            assertEquals(inside[i], turned[i + 1]);
            assertEquals(inside[i + 1], turned[i]);
        }
        short[] baseline = mono(LINE_SPEED, 1, new E5PassBy());
        assertArrayEquals(baseline, mono(LINE_SPEED, 1, pass));
        approach(pass);
        assertEquals(2, pass.sequence());
        assertFalse(Arrays.equals(baseline, mono(LINE_SPEED, 1, pass)));
        assertArrayEquals(baseline, mono(LINE_SPEED, 1, pass));
    }

    @Test
    void recordedHornSustainsSwitchesToEmergencyAndFullyReleases() {
        var horn = new E235Horn(false, true);
        int frames = 2 * E235Horn.RATE;
        var block = ByteBuffer.allocate(frames * 2).order(ByteOrder.LITTLE_ENDIAN);
        double normal = 0;
        for (var mode : new E235Horn.Mode[]{E235Horn.Mode.NORMAL, E235Horn.Mode.EMERGENCY}) {
            horn.set(mode);
            horn.render(block.clear(), frames, 1);
            assertTrue(horn.active());
            short[] data = new short[frames];
            block.flip().asShortBuffer().get(data);
            for (short value : data) assertTrue(Math.abs((int) value) < 31_000);
            double sustain = rms(Arrays.copyOfRange(data, E235Horn.RATE, frames));
            assertTrue(sustain > 1000);
            if (mode == E235Horn.Mode.NORMAL) normal = sustain;
            else assertTrue(sustain > 1.1 * normal);
        }
        horn.set(E235Horn.Mode.OFF);
        horn.render(block.clear(), 1200, 1);
        assertTrue(horn.active());
        horn.render(block.clear(), frames, 1);
        assertFalse(horn.active());
        assertEquals(0, block.getShort(block.position() - 2));
    }

    @Test
    void gateEffectsMatchEachDirectionOfTravel() throws IOException {
        for (String action : new String[]{"open", "close"}) {
            String path = "/assets/create_real_trains/sounds/platform/n700s_gate_" + action + ".ogg";
            try (var input = getClass().getResourceAsStream(path)) {
                assertNotNull(input);
                byte[] data = input.readAllBytes();
                var page = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
                int offset = 0;
                long samples = 0;
                while (offset < data.length) {
                    assertEquals(0x5367674f, page.getInt(offset));
                    if ((data[offset + 5] & 4) != 0) samples = page.getLong(offset + 6);
                    int segments = Byte.toUnsignedInt(data[offset + 26]);
                    int body = offset + 27 + segments;
                    if (offset == 0) {
                        assertEquals(1, data[body + 11]);
                        assertEquals(RATE, page.getInt(body + 12));
                    }
                    for (int i = 0; i < segments; i++) body += Byte.toUnsignedInt(data[offset + 27 + i]);
                    offset = body;
                }
                assertEquals((action.equals("open") ? 188L : 192L) * RATE / 20, samples);
            }
        }
    }

    @Test
    void effectsHaveDistinctMonoVorbisStreamsAndEnoughFramesForTheMechanism() throws IOException {
        var hashes = new HashSet<Integer>();
        for (String id : new String[]{"open", "close", "interior_open", "interior_close",
                "crew_open", "crew_close", "release", "power_restore"}) {
            String path = "/assets/create_real_trains/sounds/n700s/" + id + ".ogg";
            try (var input = getClass().getResourceAsStream(path)) {
                assertNotNull(input, id);
                byte[] data = input.readAllBytes();
                assertTrue(hashes.add(Arrays.hashCode(data)), id);
                var ogg = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
                int offset = 0;
                long samples = 0;
                while (offset < data.length) {
                    assertEquals(0x5367674f, ogg.getInt(offset), id); // OggS
                    int segments = Byte.toUnsignedInt(data[offset + 26]);
                    int body = offset + 27 + segments;
                    if (offset == 0) {
                        assertArrayEquals(new byte[]{1, 'v','o','r','b','i','s'}, Arrays.copyOfRange(data, body, body + 7));
                        assertEquals(1, data[body + 11], id);
                        assertEquals(RATE, ogg.getInt(body + 12), id);
                    }
                    if ((data[offset + 5] & 4) != 0) samples = ogg.getLong(offset + 6);
                    for (int i = 0; i < segments; i++) body += Byte.toUnsignedInt(data[offset + 27 + i]);
                    offset = body;
                }
                assertEquals(data.length, offset, id);
                int ticks = switch (id) {
                    case "open" -> 90;
                    case "close" -> 92;
                    case "release", "power_restore" -> 20;
                    default -> 9;
                };
                assertTrue(samples >= ticks * RATE / 20L, id);
            }
        }
    }
}
