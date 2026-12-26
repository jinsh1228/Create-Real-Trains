package net.createtraincontrol.power;

import java.util.ArrayList;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AirSectionGameTests {
    private static BlockPos pos(int i) { return new BlockPos(0, 0, i); }

    private static LineGrid line(int first, int last) {
        var grid = new LineGrid();
        LineGrid.Contact previous = null;
        for (int i = 0; i <= 96; i++) {
            Vec3 rail = new Vec3(.5 + .003 * (i-48) * (i-48), .125 + i * .025, i + .5);
            var node = grid.lay(pos(i), rail, 6, false, i % 24 == 0, first == 25_000);
            grid.join(previous, node);
            previous = node;
        }
        grid.publish(pos(0), first, false, 30_000);
        grid.publish(pos(96), last, false, 30_000);
        return grid;
    }

    @GameTest(template = "test_empty")
    public static void retrofitControllerMovesAutomaticOverlapWithoutEditingWire(GameTestHelper h) {
        var grid = line(1500, 1500);
        grid.rebuild();
        var original = grid.wires.values().stream().filter(n -> n.boundary).findFirst().orElseThrow();
        grid.stops.apply(grid, java.util.Set.of(original.pos));
        grid.rebuild();
        h.assertTrue(!original.boundary && original.keepClear()
                && grid.wires.values().stream().anyMatch(n -> n.boundary && !n.keepClear()),
            "A retrofitted controller moves the auto boundary clear of its stopping zone");
        grid.stops.apply(grid, java.util.Set.of());
        grid.rebuild();
        h.assertTrue(original.boundary && !original.keepClear(), "Removing the controller releases only the temporary zone");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void parallelRunsClimbWithTheTrackAndOnlyTouchAtShoeHeight(GameTestHelper h) {
        for (int v : new int[]{1_500, 25_000}) {
            var grid = line(v, v);
            var centre = grid.wires.get(pos(48));
            centre.section = LineGrid.Section.AIR;
            grid.rebuild();
            h.assertTrue(centre.boundary && centre.handover && centre.twin != null, "Doorway between two feeder districts");
            double width = v == 1_500 ? .30 : .50;
            h.assertTrue(Math.abs(centre.twin.distanceTo(centre.wire) - width) < 1e-6, "Correct clearance between independent wires");
            h.assertTrue(grid.wires.get(pos(47)).feed != grid.wires.get(pos(49)).feed, "Each side retains its supply");
            h.assertTrue(grid.hazard.contact(grid, AABB.ofSize(centre.twin, .04, .04, .04), 1) != null,
                "Second conductor participates in the physical wire index");
            var sent = new ArrayList<WireView.Span>();
            for (int i=0; i<96; i++) {
                var a = grid.wires.get(pos(i));
                var b = grid.wires.get(pos(i+1));
                WireView.append(sent, a, b);
                if (!AirOverlap.paired(a,b)) continue;
                Vec3 left = AirOverlap.point(a,b,false), right = AirOverlap.point(b,a,false);
                Vec3 other = AirOverlap.point(a,b,true), otherEnd = AirOverlap.point(b,a,true);
                h.assertTrue(Math.abs(right.y - left.y - .025) < 1e-6
                    && left.subtract(other).dot(right.subtract(otherEnd)) > 0,
                    "The approaching and departing wires do not cross on grade at " + i);
            }
            h.assertTrue(sent.stream().filter(s -> s.flags() == 130 && !s.wire()).count() == 2,
                "Both elevated ends have separate steelwork, excluded from pickup");
            h.assertTrue(sent.stream().filter(WireView.Span::secondary).count() == (v == 1_500 ? 24 : 48),
                "One suburban span, two high-speed spans");
            h.assertTrue(sent.stream().filter(WireView.Span::wire).allMatch(s -> s.compound() == (v == 25_000)),
                "Both messenger profiles carry the train's wire type");
            h.assertTrue(grid.wires.values().stream().filter(n -> n.tensionEnd)
                .allMatch(n -> n.twin.y - n.wire.y > .6 && !n.handover), "Terminations lift clear of the contact strip");
            var lookup = h.getLevel().registryAccess();
            var saved = LineGrid.load(grid.save(new CompoundTag(),lookup),lookup);
            saved.rebuild();
            h.assertTrue(saved.wires.get(pos(48)).section == LineGrid.Section.AIR
                && centre.twin.equals(saved.wires.get(pos(48)).twin), "Only the manual choice persists, geometry is rebuilt");
        }
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void incompatibleSuppliesAndManualNeutral(GameTestHelper h) {
        var g = line(1500, 20_000);
        g.rebuild(FeedBalance.DEFAULT);
        var start = g.wires.get(pos(0));
        var end = g.wires.get(pos(96));
        h.assertTrue(g.voltage(start, 0) == 1500 && g.voltage(end, 0) == 20_000,
            "Automatic neutral sections leave both feed points active");
        h.assertTrue(g.wires.values().stream().filter(n -> n.neutral && g.voltage(n, 0) == 0).count() == 2
            && g.wires.values().stream().noneMatch(n -> n.twin != null), "No parallel live wires across an AC/DC gap");
        var strict = new FeedBalance(1800,5000,30000,37500,.06,.13,true);
        g.rebuild(strict);
        h.assertTrue(g.voltage(start, 0) == 0 && g.voltage(end, 0) == 0, "Strict mode cuts both mismatched sources");
        var gap = g.wires.get(pos(35));
        gap.section = LineGrid.Section.NEUTRAL;
        g.invalidate();
        g.rebuild(strict);
        h.assertTrue(g.voltage(start, 0) == 1500 && g.voltage(end, 0) == 20_000 && g.voltage(gap, 0) == 0,
            "An explicit gap separates the circuits and resets the protection");
        var lookup = h.getLevel().registryAccess();
        var restored = LineGrid.load(g.save(new CompoundTag(),lookup),lookup);
        restored.rebuild(strict);
        h.assertTrue(restored.wires.get(pos(35)).neutral && restored.wires.get(pos(34)).feed.nominal == 1500
            && restored.wires.get(pos(36)).feed.nominal == 20_000, "A saved manual gap overrides the geometric midpoint");
        h.succeed();
    }
}
