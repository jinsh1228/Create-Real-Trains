package net.createrealtrain.audio.e5;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.createrealtrain.audio.E235Horn;
import net.createtraincontrol.train.sound.VvvfSynth.Control;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class E5FieldAudioTest {
    @Test
    void oneEventAtTheApproachingEndOnly() {
        var pass = new E5PassBy();
        for (int trip = 1; trip <= 2; trip++) {
            for (int i = 90; i >= 2; i -= 4) pass.track(Math.hypot(i, 6), 80, false);
            for (int i = 0; i < 90; i++) pass.track(6 + i % 4, 80, false);
            for (int i = 2; i <= 90; i += 4) pass.track(Math.hypot(i, 6), 80, false);
            assertEquals(trip, pass.sequence());
        }
    }

    @Test
    void noTriggerInsideAtLowSpeedOrOnTeleport() {
        var pass = new E5PassBy();
        for (int i = 90; i > 0; i -= 4) pass.track(i, 80, true);
        for (int i = 90; i > 0; i--) pass.track(i, 20, false);
        pass.track(90, 85, false);
        pass.track(1, 85, false);
        assertEquals(0, pass.sequence());
    }

    private static short[] render(double speed, double load, boolean brake, boolean inside, long pass) {
        return render(speed, load, brake, inside, pass, 1);
    }

    private static short[] render(double speed, double load, boolean brake, boolean inside, long pass, double gain) {
        return render(new Control(speed, load, load > 0, brake), inside, pass, gain);
    }

    private static short[] render(Control control, boolean inside, long pass, double gain) {
        var event = new E5PassBy();
        if (pass > 0) {
            event.track(26, 80, false);
            event.track(22, 80, false);
        }
        var stream = new E5DriveStream(() -> control, () -> gain, () -> inside ? 1 : 0, event);
        short[] out = new short[24000 * 2];
        for (int i = 0; i < out.length;) {
            var b = stream.read(Math.min(1274, (out.length - i) * 2)).asShortBuffer();
            assertTrue(b.hasRemaining());
            int n = b.remaining();
            b.get(out, i, n);
            i += n;
        }
        stream.close();
        assertNull(stream.read(256));
        return out;
    }

    private static double power(short[] pcm, int start, int end) {
        double total = 0;
        for (int i = start; i < end; ++i) total += (double) pcm[i] * pcm[i];
        return total / (end - start);
    }

    @Test
    void stationaryIsSilentAndCoastingIsAudible() {
        assertEquals(0, power(render(0, 1, false, false, 0), 0, 48000));
        assertTrue(power(render(12, 0, false, false, 0), 5000, 48000) > 100);
    }

    @Test
    void motorVolumeDoesNotMuteCoastingWind() {
        var coast = render(83.33, 0, false, true, 0);
        assertArrayEquals(coast, render(83.33, 0, false, true, 0, 0));
        assertTrue(power(coast, 8000, 48000) > 4_000_000);
        var powerOn = render(24, .85, false, true, 0);
        var muted = render(24, .85, false, true, 0, 0);
        assertTrue(power(powerOn, 8000, 48000) > power(muted, 8000, 48000));
        for (short sample : render(88.89, 1, false, false, 1, 2)) {
            assertTrue(Math.abs((int) sample) < 32200);
        }
    }

    // Measure the motor alone after speed/load smoothing has settled. The paired
    // render cancels rolling, wind and friction even at the highest test speed.
    private static double line(short[] on, short[] off, double hz) {
        double real = 0, imaginary = 0;
        for (int i = 0; i < 24000; i++) {
            double phase = Math.TAU * i / 24000;
            double sample = (on[i + 24000] - off[i + 24000]) * (1 - Math.cos(phase));
            real += sample * Math.cos(phase * hz);
            imaginary += sample * Math.sin(phase * hz);
        }
        // Double the positive-frequency coefficient to recover the sinusoid's peak amplitude.
        return 2 * Math.hypot(real, imaginary) / 24000;
    }

    private static void checkPeaks(double kmh, boolean brake, double... frequencies) {
        var state = new Control(kmh / 3.6, 1, true, brake);
        var on = render(state, true, 0, 1);
        var off = render(state, true, 0, 0);
        for (double hz : frequencies) {
            double peak = line(on, off, hz);
            assertTrue(peak > 300 && peak > 3 * Math.max(line(on, off, hz - 5), line(on, off, hz + 5)),
                    kmh + " km/h, " + hz + " Hz: " + peak);
        }
    }

    @Test
    void u1LaunchAndRegenerativeDescentFollowDifferentCurves() {
        checkPeaks(14, false, 130.08);
        checkPeaks(23.35, false, 214.8);
        checkPeaks(24, true, 215.55, 642.5);
        checkPeaks(18, true, 177.47, 594.8);
        checkPeaks(15, true, 144.14, 553.5);
    }

    @Test
    void u19PairedBandsTrackSpeedAndElectricalSupply() {
        checkPeaks(200, false, 738.72, 1884.74);
        checkPeaks(215, false, 792.82);
        checkPeaks(220, false, 2064.56);
        checkPeaks(200, true, 738.72, 1884.74);
        for (double kmh : new double[]{18, 200}) {
            var noSupply = new Control(kmh / 3.6, 1, true, true, 0);
            assertArrayEquals(render(noSupply, true, 0, 0), render(noSupply, true, 0, 1));
        }
    }

    @Test
    void exteriorCrewAndPartitionHaveSeparateRecordings() throws java.io.IOException {
        var samples = new java.util.HashSet<Integer>();
        for (String name : new String[]{"open", "close", "crew_open", "crew_close", "interior_open", "interior_close"}) {
            try (var stream = getClass().getResourceAsStream("/assets/create_real_trains/sounds/e5/" + name + ".ogg")) {
                assertNotNull(stream, name);
                byte[] data = stream.readAllBytes();
                assertTrue(data.length > 4096, name);
                assertArrayEquals(new byte[] {'O', 'g', 'g', 'S'}, java.util.Arrays.copyOf(data, 4));
                assertTrue(samples.add(java.util.Arrays.hashCode(data)), name);
            }
        }
    }

    @Test
    void strongerBrakingAndCabinAttenuation() {
        var weak = render(6, .2, true, false, 0);
        var strong = render(6, 1, true, false, 0);
        var inside = render(6, 1, true, true, 0);
        assertTrue(power(strong, 8000, 48000) > power(weak, 8000, 48000));
        assertTrue(power(strong, 8000, 48000) > power(inside, 8000, 48000));
    }

    @Test
    void singleNosePulseDoesNotLoopOrPlayInside() {
        var base = render(83.33, 0, false, false, 0);
        var pass = render(83.33, 0, false, false, 1);
        assertTrue(power(pass, 5000, 17500) > power(base, 5000, 17500));
        for (int i = 40000; i < pass.length; ++i) assertEquals(base[i], pass[i]);
        assertArrayEquals(render(83.33, 0, true, true, 0), render(83.33, 0, true, true, 1));
    }

    @Test
    void reopeningAnAudioStreamNeverRepeatsTheNose() {
        var event = new E5PassBy();
        event.track(26, 80, false);
        event.track(22, 80, false);
        for (int i = 0; i < 4; i++) {
            try (var stream = new E5DriveStream(() -> new Control(80, 0, false), () -> 1, () -> 0, event)) {
                for (int n = 0; n < 10; ++n) stream.read(3072);
            }
            assertEquals(Math.min(36960, (i + 1) * 15360), event.reserve(0, 36960, false));
        }
    }

    @Test
    void bothHornModesSustainAndRelease() {
        var horn = new E235Horn(true);
        var buffer = ByteBuffer.allocate(44100 * 8).order(ByteOrder.LITTLE_ENDIAN);
        for (var mode : new E235Horn.Mode[] {E235Horn.Mode.NORMAL, E235Horn.Mode.EMERGENCY}) {
            horn.set(mode);
            horn.render(buffer.clear(), 44100 * 4, 1);
            assertTrue(horn.active());
            var samples = new short[44100 * 4];
            buffer.flip().asShortBuffer().get(samples);
            for (int i = 1; i < 4; i++)
                assertTrue(power(samples, 44100 * i, 44100 * (i+1)) > 10000);
            horn.set(E235Horn.Mode.OFF);
            horn.render(buffer.clear(), 1000, 1);
            assertTrue(horn.active());
            horn.render(buffer.clear(), 44100, 1);
            assertFalse(horn.active());
        }
    }
}
