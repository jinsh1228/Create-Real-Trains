package net.createrealtrain.client;

import java.util.HashMap;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PassengerDoorAudioTest {
    @Test void onlyOnePlaybackForAConsistAndCommand() {
        var train = UUID.randomUUID();
        var groups = new HashMap<PassengerDoorAudio.Stroke, PassengerDoorAudio.Sources>();
        for (int car = 1; car <= 16; car++) {
            var group = groups.computeIfAbsent(new PassengerDoorAudio.Stroke(train, 500, true),
                key -> new PassengerDoorAudio.Sources());
            var door = new PassengerDoorAudio.Door(car, 4);
            Vec3 pos = new Vec3(3, 2, 32 * car);
            group.put(door, () -> pos);
        }
        assertEquals(1, groups.size());
        assertFalse(groups.containsKey(new PassengerDoorAudio.Stroke(train, 500, false)));
        assertFalse(groups.containsKey(new PassengerDoorAudio.Stroke(train, 501, true)));
        assertFalse(groups.containsKey(new PassengerDoorAudio.Stroke(UUID.randomUUID(), 500, true)));
        var sources = groups.values().iterator().next();
        assertEquals(new Vec3(3, 2, 96), sources.nearest(new Vec3(3, 2, 99)));
        assertEquals(new Vec3(3, 2, 128), sources.nearest(new Vec3(3, 2, 121)));
    }

    @Test void reversingOneLeafKeepsOtherCarriagesAudible() {
        var sources = new PassengerDoorAudio.Sources();
        var near = new PassengerDoorAudio.Door(9, 0);
        var far = new PassengerDoorAudio.Door(10, 0);
        var across = new PassengerDoorAudio.Door(9, 4);
        var listener = new Vec3(2, 0, 4);
        var otherCar = new Vec3(2, 0, 13);
        var otherSide = new Vec3(-2, 0, 4);
        sources.put(far, () -> otherCar);
        sources.put(across, () -> otherSide);
        sources.put(near, () -> listener);
        assertSame(listener, sources.nearest(listener));
        sources.remove(near);
        assertSame(otherSide, sources.nearest(listener));
        sources.remove(across);
        assertSame(otherCar, sources.nearest(listener));
        sources.put(far, () -> null);
        assertNull(sources.nearest(listener));
        assertTrue(sources.empty());
    }
}
