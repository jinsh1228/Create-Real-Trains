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
        var event = new E5PassBy();
        if (pass > 0) {
            event.track(26, 80, false);
            event.track(22, 80, false);
        }
        var stream = new E5DriveStream(() -> new Control(speed, load, load > 0, brake),
                () -> 1, () -> inside ? 1 : 0, event);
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
