package net.createrealtrain.audio.e5;

import net.createtraincontrol.train.sound.VvvfSynth.Control;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class E5CabinMixTest {
    @Test
    void aWalkToTheEndDoorsStaysInsideButThePlatformAndSolidNoseDoNot() {
        assertTrue(E5CabinMix.contains(false, -.55, 4.1, -7.5));
        assertTrue(E5CabinMix.contains(true, 2.34, 4.3, -19.45));
        assertTrue(E5CabinMix.contains(true, 0, 4.1, 22.2));
        assertTrue(E5CabinMix.contains(false, 0, 4.1, 22.2));
        assertFalse(E5CabinMix.contains(false, 0, 4, -14));
        assertFalse(E5CabinMix.contains(true, 2.2, 4, 22.2));
        assertFalse(E5CabinMix.contains(true, 3.1, 4, -19.45));
        assertFalse(E5CabinMix.contains(true, 0, 6.6, 3));
    }

    private static E5CabinMix seat(double x, double z, double right, double along, boolean tunnel) {
        return E5CabinMix.at(true, x, z, -17.565, 17.565, right, along, tunnel);
    }

    @Test
    void deckUnderfloorAndUnpoweredCabHaveDifferentLevels() {
        var centre = seat(0, 0, 1, 0, false);
        var atBogie = seat(0, 15.4, 1, 0, false);
        assertTrue(atBogie.floor() > centre.floor());
        assertTrue(seat(0, 19, 1, 0, false).air() > centre.air());
        assertTrue(seat(0, 0, 1, 0, true).air() > centre.air());
        var driver = E5CabinMix.at(false, -.55, -7, 4.47, 15.38, 0, 1, false);
        assertTrue(driver.drive() < centre.drive() * .5);
        assertTrue(driver.frontPan() < 0);
        assertTrue(seat(0, -12, 0, 1, false).floorPan() < 0);
        assertTrue(seat(0, 12, 0, 1, false).floorPan() > 0);
    }

    private static short[][] render(E5CabinMix room) {
        var pulse = new E5PassBy();
        pulse.track(26, 80, false);
        pulse.track(22, 80, false);
        short[][] out = new short[2][48000];
        try (var stream = new E5DriveStream(() -> new Control(83.33, .6, true, false),
                () -> 1, () -> 1, pulse, () -> room)) {
            assertEquals(2, stream.getFormat().getChannels());
            int frame = 0;
            while (frame < out[0].length) {
                var pcm = stream.read(Math.min(8192, 4 * (out[0].length - frame))).asShortBuffer();
                assertTrue(pcm.hasRemaining());
                assertEquals(0, pcm.remaining() % 2);
                while (pcm.hasRemaining()) {
                    out[0][frame] = pcm.get();
                    out[1][frame++] = pcm.get();
                }
            }
        }
        assertEquals(36960, pulse.reserve(0, 36960, false));
        return out;
    }

    private static double energy(short[] pcm) {
        double value = 0;
        for (int i = 6000; i < pcm.length; i++) value += (double) pcm[i] * pcm[i];
        return value;
    }

    @Test
    void cameraRotationMirrorsWindowsWithoutChangingTheTrainOrSpeed() {
        var left = render(seat(-2.34, 0, 1, 0, false));
        var middle = render(seat(0, 0, 1, 0, false));
        var right = render(seat(2.34, 0, 1, 0, false));
        var turned = render(seat(2.34, 0, -1, 0, false));
        assertTrue(energy(left[0]) > 1.2 * energy(left[1]));
        assertTrue(energy(right[1]) > 1.2 * energy(right[0]));
        assertEquals(1, energy(middle[0]) / energy(middle[1]), .1);
        assertArrayEquals(right[0], turned[1]);
        assertArrayEquals(right[1], turned[0]);
    }
}
