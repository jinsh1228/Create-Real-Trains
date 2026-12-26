package net.createtraincontrol.power;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TrackWiringGameTests {
    @GameTest(template = "test_empty")
    public static void catenarySettingsRespectTheServerAndKeepOtherData(GameTestHelper h) {
        var item = BuiltInRegistries.ITEM.get(CreateTrainControl.location("electrified_track"));
        var track = new ItemStack(item, 8);
        var other = new ItemStack(item);
        CustomData.update(DataComponents.CUSTOM_DATA, track, tag -> tag.putString("OwnerNote", "keep"));
        h.assertTrue(CatenarySettings.read(track, true, 24).equals(new CatenarySettings(true, 24)),
            "Unconfigured track follows the server defaults");
        new CatenarySettings(false, 32).write(track, true, false);
        h.assertTrue(CatenarySettings.read(track, true, 24).equals(new CatenarySettings(false, 32))
            && CatenarySettings.read(other, true, 24).equals(new CatenarySettings(true, 24)), "Only the edited stack changes");
        new CatenarySettings(true, 1000).write(track, true, false);
        h.assertTrue(CatenarySettings.read(track, false, 24).equals(new CatenarySettings(false, 64)),
            "Server lock overrides a saved automatic flag and spacing cannot exceed 64");
        new CatenarySettings(false, 8).write(track, true, true);
        h.assertTrue(CatenarySettings.read(track, true, 18).equals(new CatenarySettings(true, 18))
            && track.get(DataComponents.CUSTOM_DATA).copyTag().getString("OwnerNote").equals("keep"),
            "Reset resumes following server defaults without erasing unrelated item data");
        var kit = new ItemStack(net.createtraincontrol.registry.CTItems.HIGH_CAPACITY_SPOOL.get());
        new CatenarySettings(true, 5).write(kit, true, false);
        h.assertTrue(CatenarySettings.read(kit, true, 24).equals(new CatenarySettings(false, 8)),
            "Manual kits accept the minimum spacing but never enable automatic placement");
        h.succeed();
    }

    @GameTest(template = "test_substations", timeoutTicks = 100)
    public static void wiringFollowsOnlyConnectedCreateTrack(GameTestHelper h) {
        var level = h.getLevel();
        var grid = RailPower.grid(level);
        var state = AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, TrackShape.XO);
        h.assertTrue(AllBlocks.TRACK.get().asItem() == AllBlocks.TRACK.asItem()
            && !(AllBlocks.TRACK.get().asItem() instanceof ElectricTrackItem), "Ordinary track retains its original item");
        for (int x = 1; x <= 21; x++) {
            h.setBlock(new BlockPos(x, 2, 3), state);
            h.setBlock(new BlockPos(x, 2, 6), state);
        }
        var from = h.absolutePos(new BlockPos(2, 2, 3));
        var to = h.absolutePos(new BlockPos(9, 2, 3));
        var other = h.absolutePos(new BlockPos(9, 2, 6));
        h.runAfterDelay(15, () -> {
            h.assertTrue(TrackWiring.connect(level, from, other, null) == 0 && !grid.wires.containsKey(from),
                "Parallel lines have no implicit electrical crossover");
            h.assertTrue(TrackWiring.connect(level, to, from, null) == 8,
                "Reverse selection electrifies just the selected part of the track");
            var middle = from.east(3);
            var n = grid.wires.get(middle);
            h.assertTrue(n != null && n.links.contains(middle.east()) && n.links.contains(middle.west()),
                "Contacts join along the track");
            h.assertTrue(!grid.wires.containsKey(from.west()) && !grid.wires.containsKey(to.east()),
                "Contacts stop at selected ends");
            n.broken = true;
            h.assertTrue(TrackWiring.repair(level, middle) && !n.broken, "The kit repairs damaged wire");
            h.assertTrue(TrackWiring.remove(level, middle) && !grid.wires.get(middle.east()).links.contains(middle),
                "Removing a span cuts both directions");
            if (RailBlocks.AUTO.get()) {
                TrackWiring.placed(level, middle, middle, null, 8);
            } else {
                TrackWiring.connect(level, middle, middle, null, 8);
            }
        });
        h.runAfterDelay(25, () -> {
            var n = grid.wires.get(from.east(3));
            h.assertTrue(n != null && n.links.size() == 2, "A newly placed electric rail rejoins adjacent spans after propagation");
            h.assertTrue(TrackWiring.disconnect(level, from, to, null) == 8 && !grid.wires.containsKey(from),
                "The kit removes the complete selected span");
            var far = from.east(18);
            int count = TrackWiring.connect(level, from, far, null, 8);
            h.assertTrue(count == 19
                    && grid.wires.get(from.east(8)).support && grid.wires.get(from.east(16)).support
                    && !grid.wires.get(from.east(7)).support,
                "Per-stack spacing places intermediate masts eight blocks apart: count=" + count
                    + " masts=" + java.util.stream.IntStream.rangeClosed(0,18)
                        .filter(i -> grid.wires.containsKey(from.east(i)) && grid.wires.get(from.east(i)).support)
                        .boxed().toList());
            TrackWiring.disconnect(level, far, from, null);
            h.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void savedRelaysShareTheParentAndAvoidStops(GameTestHelper h) {
        var grid = new LineGrid();
        var start = new BlockPos(2, 2, 3);
        LineGrid.Contact previous = null;
        for (int i = 0; i <= 100; i++) {
            var pos = start.east(i);
            var node = grid.put(pos, Vec3.atBottomCenterOf(pos), 6, i >= 45 && i <= 55, i % 24 == 0);
            grid.join(previous, node);
            previous = node;
        }
        grid.publish(start, 1500, false, 1000);
        grid.publish(start.east(100), 1500, true, 0);
        var lookup = h.getLevel().registryAccess();
        var loaded = LineGrid.load(grid.save(new CompoundTag(), lookup), lookup);
        loaded.rebuild();
        var relay = loaded.feeds.get(start.east(100));
        var end = loaded.wires.get(start.east(99));
        h.assertTrue(end.feed == relay && relay.parent == loaded.feeds.get(start) && loaded.voltage(end, 0) > 1400,
            "A relay on the same section redistributes the parent supply after reload");
        h.assertTrue(loaded.wires.values().stream().anyMatch(n -> n.boundary)
                && loaded.wires.values().stream().noneMatch(n -> n.boundary && n.clear),
            "The feed boundary moves away from a stopping point");
        relay.next = 2000;
        loaded.settle();
        h.assertTrue(loaded.voltage(end, 0) < 800, "Relay loads share the parent capacity");
        loaded.cut(start.east(50));
        loaded.rebuild();
        h.assertTrue(loaded.voltage(end, 0) == 0, "The disconnected relay cannot create power");
        h.succeed();
    }
}
