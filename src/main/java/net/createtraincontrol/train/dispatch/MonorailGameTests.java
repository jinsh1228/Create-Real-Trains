package net.createtraincontrol.train.dispatch;

import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.registry.CTBlocks;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import com.simibubi.create.content.trains.bogey.AbstractBogeyBlock;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.graph.TrackGraphHelper;
import com.simibubi.create.content.trains.graph.TrackGraphLocation;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import net.createtraincontrol.train.dispatch.DispatchPlanPayload.Status;
import net.createtraincontrol.gametest.TrainTractionGameTests;
import net.createtraincontrol.power.RailBlocks;
import net.createtraincontrol.power.RailPower;
import net.createtraincontrol.train.MonorailPower;
import net.createtraincontrol.train.TrainTraction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MonorailGameTests {
    @GameTest(template = "test_monorail", timeoutTicks = 180)
    public static void nativeMonorailStationsAndBothBogeyOrientations(GameTestHelper helper) {
        if (net.createtraincontrol.registry.CTBlocks.MONORAIL_FEED == null) {
            helper.succeed(); // only with Create: Steam 'n' Rails (-PwithSteamNRails)
            return;
        }
        Block regular = block("railways", "track_monorail");
        Block feeder = CTBlocks.MONORAIL_FEED.get();
        BlockPos feederBlock = new BlockPos(5, 2, 5);
        BlockPos feederPos = helper.absolutePos(feederBlock);
        for (int x = 2; x <= 22; x++) {
            helper.setBlock(new BlockPos(x, 2, 5), (x == 5 ? feeder : regular).defaultBlockState().setValue(TrackBlock.SHAPE, TrackShape.XO));
        }
        var level = helper.getLevel();
        var bogey = (AbstractBogeyBlock<?>) block("railways", "mono_bogey");
        var motor = RailBlocks.MOTOR.get().defaultBlockState();
        var gear = CTBlocks.UNDERFLOOR_IGBT.get().defaultBlockState();
        var standing = TrainTractionGameTests.rigWithBogey(helper, 1, () -> new CarriageBogey(bogey, false, new CompoundTag()), gear, motor);
        var hanging = TrainTractionGameTests.rigWithBogey(helper, 1, () -> new CarriageBogey(bogey, true, new CompoundTag()), gear, motor);
        var trains = List.of(standing, hanging);
        helper.runAfterDelay(18, () -> {
            helper.assertTrue(level.getRecipeManager().byKey(CreateTrainControl.location("monorail_feed")).isPresent(),
                "The optional survival recipe is loaded with Steam 'n' Rails");
            var a = station(helper, 6, "Monorail A");
            var b = station(helper, 14, "Monorail B");
            var c = station(helper, 19, "Monorail C");
            var section = new DispatchTracks.Section(UUID.randomUUID(), a.id, c.id, DispatchTracks.Mode.DOUBLE, null, true, Map.of(), List.of());
            var candidates = DispatchTrackRoute.find(section, Map.of(a.id, a, b.id, b, c.id, c), level.dimension().location().toString());
            helper.assertTrue(candidates.size() == 2 && candidates.getFirst().to().equals(b.id) && candidates.getLast().to().equals(c.id),
                "Physical route registration discovers the intermediate station on ordinary monorail beams");
            var owner = UUID.randomUUID();
            var player = FakePlayerFactory.get(level, new GameProfile(owner, "MonorailDispatcher"));
            var line = new DispatchData.Line(UUID.randomUUID(), owner, level.dimension().location().toString(), feederPos);
            line.route = UUID.randomUUID();
            var lines = new DispatchData();
            lines.lines.put(line.computer, line);
            var plans = new DispatchPlans();
            var edit = new JsonObject();
            edit.add("track", section.json());
            try {
                helper.assertTrue(plans.edit(line, player, 0, "track_save", edit) == Status.SAVED, "The dispatch editor saves a monorail route");
                DispatchTracks.refresh(lines, plans, level.getGameTime());
                var diagram = DispatchTracks.diagram(line, List.of());
                helper.assertTrue(diagram.stations().size() == 3 && !diagram.segments().isEmpty(),
                    "The traffic monitor draws all three monorail stations on the saved route");
            } finally {
                DispatchTracks.invalidate();
                DispatchTracks.refresh(DispatchData.get(level.getServer()), DispatchPlans.get(level.getServer()), level.getGameTime());
            }
            var path = java.util.stream.IntStream.rangeClosed(2, 22)
                .mapToObj(x -> helper.absolutePos(new BlockPos(x, 2, 5))).toList();
            var source = RailPower.testPath(level, path, 6, 1500);
            try {
                for (int index = 0; index < trains.size(); index++) {
                    var train = trains.get(index).train();
                    var on = position(helper, 8 + 8 * index);
                    var edge = on.graph.getConnection(on.edge.map(on.graph::locateNode));
                    helper.assertTrue(MonorailPower.isMonorail(edge), "The normal and feed tracks use the same native gauge");
                    train.graph = on.graph;
                    var car = train.carriages.getFirst();
                    for (var point : List.of(car.getLeadingPoint(), car.getTrailingPoint())) {
                        point.edge = edge;
                        point.node1 = edge.node1;
                        point.node2 = edge.node2;
                        point.position = on.position;
                    }
                    car.presentConductors = net.createmod.catnip.data.Couple.create(true, true);
                    TrainTraction.update(level, train);
                    helper.assertTrue(TrainTraction.state(train).potentialWatts > 0,
                        "Both bogey orientations accept beam supply without roof collectors");
                }
                RailPower.setVoltage(level, source, 0);
                for (var rig : trains) {
                    TrainTraction.update(level, rig.train());
                    helper.assertTrue(TrainTraction.state(rig.train()).potentialWatts == 0,
                        "Disconnecting the supply removes traction from both trains");
                }
            } finally {
                RailPower.clearTestPath(level, source, path);
                trains.forEach(rig -> TrainTraction.invalidate(rig.train()));
            }
            helper.succeed();
        });
    }

    private static TrackGraphLocation position(GameTestHelper helper, int x) {
        var point = TrackGraphHelper.getGraphLocationAt(helper.getLevel(), helper.absolutePos(new BlockPos(x, 2, 5)),
            Direction.AxisDirection.NEGATIVE, TrackShape.XO.getAxes().getFirst());
        helper.assertTrue(point != null, "The placed rail must belong to Create's real track graph");
        return point;
    }

    private static GlobalStation station(GameTestHelper helper, int x, String name) {
        var position = position(helper, x);
        var edge = position.graph.getConnection(position.edge.map(position.graph::locateNode));
        var station = EdgePointType.STATION.create();
        station.setId(UUID.randomUUID());
        var forward = edge.node1.getLocation().getLocation().x < edge.node2.getLocation().getLocation().x;
        station.setLocation(forward ? position.edge : position.edge.swap(), forward ? position.position : edge.getLength() - position.position);
        station.blockEntityPos = helper.absolutePos(new BlockPos(x, 2, 6));
        station.blockEntityDimension = helper.getLevel().dimension();
        station.name = name;
        position.graph.addPoint(EdgePointType.STATION, station);
        return station;
    }

    private static Block block(String namespace, String path) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(namespace, path));
    }
}
