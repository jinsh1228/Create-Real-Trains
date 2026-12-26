package net.createtraincontrol.power;

import com.simibubi.create.AllBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.registry.CTBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LegacyElectrificationGameTests {
    private static CompoundTag at(BlockPos pos, String key) {
        var tag = new CompoundTag();
        tag.putIntArray(key, new int[]{pos.getX(), pos.getY(), pos.getZ()});
        return tag;
    }

    private static CompoundTag list(String key, CompoundTag... entries) {
        var tag = new CompoundTag();
        var list = new ListTag();
        for (var entry : entries) list.add(entry);
        tag.put(key, list);
        return tag;
    }

    private static CompoundTag point(BlockPos a, BlockPos b) {
        var node = list("Connections", at(b, "Pos"));
        node.merge(at(a, "From"));
        return node;
    }

    private static CompoundTag cable(BlockPos a, int portA, BlockPos b, int portB) {
        var end = at(b, "Pos");
        end.putInt("ID", portB);
        end.putString("WireType", "electroenergetics:iron_bus");
        var node = list("ConnectedNodes", end);
        node.merge(at(a, "Pos"));
        node.putInt("ID", portA);
        return node;
    }

    private static CompoundTag device(BlockPos pos, String id, int volts) {
        var tag = at(pos, "Pos");
        tag.putString("ID", id);
        var data = new CompoundTag();
        data.putDouble("Voltage", volts);
        tag.put("Data", data);
        return tag;
    }

    @GameTest(template = "test_empty")
    public static void legacySpansRespectGapsAxisLevelsAndExistingSaves(GameTestHelper h) {
        var a = new BlockPos(-30, -54, -32);
        var b = a.south(18);
        var c = b.south(18);
        var d = c.south(18);
        var network = list("Catenary", point(a, b), point(b, a), point(c, d), point(d, c),
            point(a.east(3), b.east(3)), point(b.east(3), a.east(3)),
            point(a.west(3), b.west(3)), point(b.west(3), a.west(3)),
            point(a.east(5), b.east(5)));
        var wires = new LegacyWires(network);
        var start = Vec3.atBottomCenterOf(a.below(6));
        wires.edge(start, start.add(0, 0, 54), 4);
        wires.edge(start.add(5, 0, 0), start.add(5, 0, 54)); // incomplete old cable
        wires.edge(start.add(3, 0, 0), start.add(3, 0, 54));
        wires.edge(start.add(3, -5, 0), start.add(3, -5, 54)); // stacked line
        wires.edge(start.add(-4, 0, 0), start.add(2, 0, 0)); // level crossing
        var grid = new LineGrid();
        grid.legacy.plan(grid, wires, network, new CompoundTag());
        h.assertTrue(grid.wires.size() == 38 && wires.converted == 2
                && !grid.wires.containsKey(b.below(6).south()) && grid.wires.get(b.below(6)).links.size() == 1,
            "Two actual spans retain the unwired interval and skip uncertain or unrelated track");
        var first = grid.wires.get(a.below(6));
        h.assertTrue(first.support && first.clear && first.height == 6 && grid.feeds.isEmpty(),
            "Keep mast position and station clearance, never fabricate a source");
        for (var rail : List.copyOf(grid.wires.keySet())) grid.cut(rail);
        var registry = h.getLevel().registryAccess();
        var loaded = LineGrid.load(grid.save(new CompoundTag(), registry), registry);
        loaded.legacy.plan(loaded, wires, network, new CompoundTag());
        var existing = LineGrid.load(new CompoundTag(), registry);
        h.assertTrue(loaded.wires.isEmpty() && !loaded.legacy.eligible(loaded) && !existing.legacy.eligible(existing),
            "A deleted line stays deleted. Existing native saves without markers are authoritative too");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void legacySupplyRequiresBothPolesAndSurvivesUnloadedChunks(GameTestHelper h) {
        var anchor = new BlockPos(8, -54, 688);
        var far = anchor.south(18);
        var root = new BlockPos(17, -57, 688);
        var ground = root.east(2).below();
        var network = list("Catenary", point(anchor, far), point(far, anchor));
        network.merge(list("Nodes", cable(root, 1, anchor, 0), cable(anchor, 0, root, 1),
            cable(root, 0, ground, 0), cable(ground, 0, root, 0)));
        var devices = list("Devices", device(root, "electroenergetics:creative_battery", 1500),
            device(anchor, "electroenergetics:connector", 0), device(ground, "electroenergetics:ground", 0));
        var wires = new LegacyWires(network);
        wires.edge(Vec3.atBottomCenterOf(anchor.below(6)), Vec3.atBottomCenterOf(far.below(6)));
        var grid = new LineGrid();
        grid.legacy.plan(grid, wires, network, devices);
        var registry = h.getLevel().registryAccess();
        var restored = LineGrid.load(grid.save(new CompoundTag(), registry), registry);
        var saved = restored.save(new CompoundTag(), registry).getCompound("LegacyElectrification");
        var jobs = saved.getList("Pending", Tag.TAG_COMPOUND);
        h.assertTrue(jobs.size() == 1 && restored.feeds.isEmpty() && !restored.legacy.eligible(restored)
                && LegacySource.read(jobs.getCompound(0)).terminals().equals(List.of(anchor.below(6))),
            "Only pending, physically connected equipment is serialized, with no premature power");
        network.getList("Nodes", Tag.TAG_COMPOUND).remove(3);
        var rejected = new ArrayList<LegacySource>();
        LegacySource.plan(network, devices, Map.of(anchor, anchor.below(6)), rejected, new ArrayList<>());
        h.assertTrue(rejected.isEmpty(), "A stale one-way connection to ground cannot supply trains");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void legacyStationProtectsGlassAndSuppliesRackOnly(GameTestHelper h) {
        var level = h.getLevel();
        var grid = RailPower.grid(level);
        var old = h.absolutePos(new BlockPos(4, 2, 4));
        var rack = old.west(2);
        var target = old.above();
        var network = list("Nodes", cable(old, 0, rack, 0), cable(old, 1, rack, 1),
            cable(rack, 0, old, 0), cable(rack, 1, old, 1));
        var devices = list("Devices", device(old, "electroenergetics:creative_battery", 120),
            device(rack, "create_frontier_science:resistive_load", 0));
        var jobs = new ArrayList<LegacySource>();
        LegacySource.plan(network, devices, Map.of(), jobs, new ArrayList<>());
        h.assertTrue(jobs.size() == 1 && jobs.getFirst().station(), "Recognize a 120 V station circuit");
        level.setBlockAndUpdate(old.east(), Blocks.GLASS_PANE.defaultBlockState());
        level.setBlockAndUpdate(rack, CTBlocks.SERVER_RACK.get().defaultBlockState());
        var result = jobs.getFirst().install(level, grid);
        h.assertTrue(result == LegacySource.Result.INSTALLED && target.equals(grid.cables.get(rack))
                && level.getBlockState(target).is(RailBlocks.SUBSTATION.get())
                && level.getBlockState(target.west()).is(AllBlocks.CREATIVE_MOTOR.get())
                && level.getBlockState(old.east()).is(Blocks.GLASS_PANE),
            "Move a station source up one block without destroying its glass wall: " + result);
        h.runAfterDelay(12, () -> {
            grid.rebuild();
            var feed = grid.feeds.get(target);
            h.assertTrue(feed != null && !feed.fixture && feed.capacity > 0 && feed.tap == null
                    && RailPower.stationSupply(level, rack, 20),
                "The actual motor powers the station, never a nearby rail");
            level.removeBlock(target.west(), false);
            h.runAfterDelay(12, () -> {
                h.assertTrue(!RailPower.stationSupply(level, rack, 20), "Disconnecting the motor removes supply");
                level.removeBlock(target, false);
                h.assertTrue(!grid.cables.containsKey(rack), "Normal removal releases the converted cable");
                h.succeed();
            });
        });
    }

    @GameTest(template = "test_empty")
    public static void legacyMotorPowersSeveralTapsWithinOneRealBudget(GameTestHelper h) {
        var level = h.getLevel();
        var grid = RailPower.grid(level);
        var root = h.absolutePos(new BlockPos(4, 2, 4));
        var taps = List.of(root.south(2), root.north(2));
        for (var rail : taps) grid.put(rail, Vec3.atBottomCenterOf(rail), 6, false, true);
        level.setBlockAndUpdate(root.above(3), Blocks.IRON_BLOCK.defaultBlockState());
        var job = new LegacySource(root, false, taps);
        h.assertTrue(job.install(level, grid) == LegacySource.Result.OCCUPIED
                && level.getBlockState(root.above(3)).is(Blocks.IRON_BLOCK) && !grid.feeds.containsKey(root),
            "An obstructed traction plant is not moved or replaced");
        level.removeBlock(root.above(3), false);
        h.assertTrue(job.install(level, grid) == LegacySource.Result.INSTALLED, "Install on empty legacy site");
        h.runAfterDelay(12, () -> {
            var registry = level.registryAccess();
            var copy = LineGrid.load(grid.save(new CompoundTag(), registry), registry);
            copy.feeds.keySet().removeIf(pos -> !pos.equals(root));
            copy.rebuild();
            var feed = copy.feeds.get(root);
            h.assertTrue(feed != null && !feed.fixture && feed.capacity > 0 && feed.capacity <= 4096
                    && taps.stream().allMatch(pos -> copy.wires.get(pos).feed == feed),
                "Both lines share one real, bounded source after reload");
            var display = new ArrayList<WireView.Span>();
            LegacySource.appendBus(display, 4, Vec3.atCenterOf(root), feed, copy);
            h.assertTrue(display.size() == 4 && display.stream().filter(span -> span.flags() == 64).count() == 1
                    && taps.stream().allMatch(pos -> display.stream().anyMatch(span -> span.b().equals(copy.wires.get(pos).wire))),
                "One feeder and an overhead bus visibly serve both tracks within the packet limit");
            var second = root.west(3);
            copy.publish(second, 600, false, 100);
            copy.feeds.get(second).manual = taps.getLast();
            copy.rebuild();
            h.assertTrue(feed.conflict && copy.feeds.get(second).conflict,
                "Conflicting voltage at a secondary bus tap trips both sources");
            h.assertTrue(RailPower.connectFeeder(level, root, taps.getLast()) && grid.feeds.get(root).bus.isEmpty(),
                "An explicit feeder edit replaces the old distribution bus");
            level.removeBlock(root.west(), false);
            level.removeBlock(root, false);
            for (var pos : taps) grid.cut(pos);
            h.succeed();
        });
    }
}
