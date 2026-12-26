package net.createtraincontrol.power;

import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ShinkansenPowerGameTests {
    @GameTest(template = "test_empty")
    public static void cycleAndReloadParentAndRelay(GameTestHelper h) {
        var level = h.getLevel();
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setShiftKeyDown(true);
        var registry = level.registryAccess();
        int[] nominal = {1_500, 20_000, 600, 25_000, 25_000};
        for (boolean relay : new boolean[] {false, true}) {
            var pos = h.absolutePos(new BlockPos(3, 2, 3));
            var state = (relay ? RailBlocks.RELAY : RailBlocks.SUBSTATION).get().defaultBlockState();
            level.setBlockAndUpdate(pos, state);
            try {
                var plant = (RailBlocks.PlantEntity) level.getBlockEntity(pos);
                var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
                for (int i = 0; i < nominal.length; i++) {
                    var tag = new CompoundTag();
                    plant.write(tag, registry, false);
                    var reloaded = new RailBlocks.PlantEntity(pos, state);
                    reloaded.read(tag, registry, false);
                    h.assertTrue(tag.getInt("Mode") == i && reloaded.nominal() == nominal[i]
                        && plant.nominal() == nominal[i], "Stable voltage mode " + i);
                    if (i == 3) {
                        h.assertTrue(reloaded.label().equals("AC 25 kV 50 Hz"), "Identify the new AC system");
                    }
                    if (i == 4) {
                        h.assertTrue(reloaded.label().equals("AC 25 kV 60 Hz"), "Restored N700S frequency");
                        var feed = RailPower.grid(level).feeds.get(pos);
                        h.assertTrue(feed.sixtyHz && RailPower.acceptsStockFeed(105, feed)
                            && !RailPower.acceptsStockFeed(3, feed), "E5 cannot use a 60 Hz plant");
                    }
                    int impact = relay ? 0 : i == 4 ? 80 : i == 3 ? 48 : 16;
                    reloaded.setSpeed(-256);
                    h.assertTrue(reloaded.calculateStressApplied() == impact && reloaded.rotaryKW() == 256 * impact,
                        "Shaft output matches the stress consumed at full reverse RPM");
                    state.useWithoutItem(level, player, hit);
                }
                h.assertTrue(plant.nominal() == 1_500 && RailPower.grid(level).feeds.get(pos).nominal == 1_500,
                    "The fifth click returns the live terminal to the original DC mode");
            } finally {
                level.removeBlock(pos, false);
            }
        }
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void acRelayLoadRegenAndPersistence(GameTestHelper h) {
        var grid = new LineGrid();
        var parent = new BlockPos(3, 0, 0);
        var relay = new BlockPos(3, 0, 100);
        LineGrid.Contact previous = null;
        for (int z = 0; z <= 100; z++) {
            var rail = new BlockPos(0, 0, z);
            var node = grid.put(rail, Vec3.atBottomCenterOf(rail).add(0, .125, 0), 6, false, z % 24 == 0);
            node.shinkansen = true;
            grid.join(previous, node);
            previous = node;
        }
        grid.publish(parent, 25_000, false, 12_288);
        grid.feeds.get(parent).manual = BlockPos.ZERO;
        grid.publish(relay, 20_000, true, 0);
        grid.rebuild();
        var end = grid.wires.get(new BlockPos(0, 0, 100));
        h.assertTrue(!grid.feeds.get(relay).on() && end.feed == grid.feeds.get(parent),
            "A 20 kV relay cannot be fed from the 25 kV parent");
        double idle = grid.voltage(end, 0);
        end.feed.next = 10_500;
        grid.settle();
        h.assertTrue(idle < 25_000 && grid.voltage(end, 0) < idle && grid.voltage(end, 0) > 24_950,
            "A loaded 25 kV line has AC-scale sag over the 100-block run");
        grid.publish(relay, 25_000, true, 0);
        grid.rebuild();
        h.assertTrue(end.feed.relay && grid.voltage(end, 0) == 25_000, "A matched relay restarts distance");
        end.feed.next = 10_000;
        grid.feeds.get(parent).next = 5_360;
        grid.settle();
        h.assertTrue(grid.voltage(end, 0) == 20_000 && end.feed.nominal == 25_000,
            "The 12,288 kW source limits both loads without changing the AC system");
        end.feed.next = -3_000;
        grid.feeds.get(parent).next = 14_000;
        grid.settle();
        h.assertTrue(grid.voltage(end, 0) == 25_000, "Regeneration through a relay offsets parent demand once");
        var registry = h.getLevel().registryAccess();
        var saved = LineGrid.load(grid.save(new CompoundTag(), registry), registry);
        saved.rebuild();
        var restored = saved.wires.get(end.pos);
        h.assertTrue(restored.shinkansen && restored.feed.relay && saved.voltage(restored, 0) == 25_000
            && BlockPos.ZERO.equals(restored.feed.parent.manual), "The AC relay and selected track survive reload");
        saved.publish(parent, 1_500, false, 4_096);
        saved.rebuild();
        h.assertTrue(!saved.feeds.get(relay).on() && restored.feed == null
            && BlockPos.ZERO.equals(saved.feeds.get(parent).manual), "A switched parent retains its tap and isolates the AC relay");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void separateFiftyAndSixtyHzOnReload(GameTestHelper h) {
        var grid = new LineGrid();
        var a = new BlockPos(3,0,0);
        var b = new BlockPos(3,0,24);
        LineGrid.Contact previous = null;
        for (int z=0; z<=24; z++) {
            var rail = new BlockPos(0,0,z);
            var next = grid.put(rail, Vec3.atBottomCenterOf(rail).add(0,.125,0), 6, false, z%12==0);
            next.shinkansen = true;
            grid.join(previous,next);
            previous = next;
        }
        grid.publish(a,25_000,false,12_288,false);
        grid.publish(b,25_000,true,0,true);
        grid.rebuild();
        h.assertFalse(grid.feeds.get(b).on(), "60 Hz relay cannot use a 50 Hz plant");
        grid.publish(b,25_000,false,20_480,true);
        grid.rebuild(FeedBalance.DEFAULT);
        h.assertTrue(grid.wires.values().stream().filter(node -> node.neutral).count()==2,
            "Separate two 25 kV plants with different frequencies");
        var registry = h.getLevel().registryAccess();
        var restored = LineGrid.load(grid.save(new CompoundTag(),registry),registry);
        restored.rebuild(FeedBalance.DEFAULT);
        var west = restored.feeds.get(b);
        var east = restored.feeds.get(a);
        h.assertTrue(!east.sixtyHz && west.sixtyHz && !west.matches(east)
            && RailPower.acceptsStockFeed(112,west) && !RailPower.acceptsStockFeed(112,east)
            && RailPower.acceptsStockFeed(7,east) && !RailPower.acceptsStockFeed(7,west),
            "The two 25 kV systems survive serialization without cross-feeding");
        restored.publish(a,25_000,false,20_480,true);
        restored.rebuild(FeedBalance.DEFAULT);
        h.assertTrue(restored.wires.values().stream().noneMatch(node -> node.neutral), "Matched frequency reconnects");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void stockSystemsAndFastContact(GameTestHelper h) {
        for (int nominal : new int[] {600, 1_500, 20_000, 25_000}) {
            h.assertTrue(RailPower.acceptsStockVoltage(0, nominal) == (nominal == 1_500),
                "Suburban stock stays on 1500 V DC");
            for (int car : new int[] {3, 7}) {
                h.assertTrue(RailPower.acceptsStockVoltage(car, nominal) == (nominal == 25_000),
                    "Only 25 kV can supply E5 car " + car);
            }
        }
        double speed = 320d / 72;
        h.assertTrue(ContactArc.continuousContact(speed, 25) && ContactArc.continuousContact(-speed, 25),
            "Five samples per tick still count as continuous contact at 320 km/h");
        h.assertFalse(ContactArc.continuousContact(speed, 49) || ContactArc.continuousContact(1, 25),
            "Teleports do not count as a normal change of overhead section");
        h.assertTrue(ContactArc.chance(speed, 0, ContactArc.Weather.STORM, true) == 0,
            "A fast unloaded train does not discharge");
        h.succeed();
    }
}
