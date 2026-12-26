package net.createrealtrain.platform;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static net.createrealtrain.platform.PlatformChimes.Line.*;
import static org.junit.jupiter.api.Assertions.*;

class PlatformChimesTest {
    private final PlatformChimes.Speaker east = new PlatformChimes.Speaker(new Vec3(1, 0, 0), false, TOHOKU);
    private final PlatformChimes.Speaker west = new PlatformChimes.Speaker(new Vec3(3, 0, 0), false, TOKAIDO);
    private final PlatformChimes.Speaker adjacent = new PlatformChimes.Speaker(new Vec3(8, 0, 0), false, TOKAIDO);
    private final PlatformChimes.Speaker local = new PlatformChimes.Speaker(new Vec3(5, 0, 0), true, YAMANOTE);

    @Test void differentLinesKeepTheirNearestSpeaker() {
        var changes = new PlatformChimes.Changes();
        changes.add(east, true);
        changes.add(west, true);
        changes.add(adjacent, true);
        changes.add(local, true);
        assertSame(east, changes.nearest(Vec3.ZERO, true, TOHOKU));
        assertSame(west, changes.nearest(Vec3.ZERO, true, TOKAIDO));
        assertSame(local, changes.nearest(Vec3.ZERO, true, YAMANOTE));
        assertSame(adjacent, changes.nearest(adjacent.position(), true, TOKAIDO));
        assertNull(changes.nearest(Vec3.ZERO, false, TOKAIDO));
        assertNull(changes.nearest(new Vec3(99, 0, 0), true, TOKAIDO));
    }

    @Test void staggeredSignalsDeduplicateOnlyOnTheirOwnLine() {
        var opening = new PlatformChimes.Cue(null, west, true, 50);
        assertTrue(opening.suppresses(adjacent, true, 54));
        assertFalse(opening.suppresses(adjacent, true, 55));
        assertFalse(opening.suppresses(adjacent, false, 52));
        assertFalse(opening.suppresses(east, true, 52));
        assertFalse(opening.suppresses(local, true, 52));
    }

    @Test void reversingOnlyCancelsTheMotorWhileTheBarrierIsMoving() {
        var changes = new PlatformChimes.Changes();
        var start = new PlatformChimes.Cue(null, west, true, 10);
        assertTrue(start.reversing(west, false, 197, changes));
        assertFalse(start.reversing(west, false, 198, changes));
        assertFalse(start.reversing(west, true, 30, changes));
        var end = new PlatformChimes.Cue(null, west, false, 10);
        assertTrue(end.reversing(west, true, 201, changes));
        assertFalse(end.reversing(west, true, 202, changes));
    }

    @Test void cancelOldSpeakerWhenTheNearestOneChangesOnReversal() {
        var opening = new PlatformChimes.Cue(null, west, true, 50);
        var changes = new PlatformChimes.Changes();
        changes.add(adjacent, false);
        assertFalse(opening.reversing(adjacent, false, 60, changes));
        changes.add(west, false);
        var nearest = changes.nearest(adjacent.position(), false, TOKAIDO);
        assertSame(adjacent, nearest);
        assertTrue(opening.reversing(nearest, false, 60, changes));
        assertFalse(opening.reversing(east, false, 60, changes));
        assertTrue(opening.reversing(nearest, false, 170, changes));
        assertFalse(opening.reversing(nearest, false, 50 + ShinkansenGate.J_OPEN_TICKS, changes));
        var eastOpening = new PlatformChimes.Cue(null, east, true, 50);
        assertTrue(eastOpening.reversing(east, false, 169, changes));
        assertFalse(eastOpening.reversing(east, false, 170, changes));
        changes.add(west, true);
        assertFalse(opening.reversing(nearest, false, 60, changes));
    }
}
