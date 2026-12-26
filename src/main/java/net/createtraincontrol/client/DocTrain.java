package net.createtraincontrol.client;

import java.util.List;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.Create;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.trains.entity.AddTrainPacket;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.entity.CarriageContraption;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackGraphHelper;
import net.createmod.catnip.platform.CatnipServices;
import net.createtraincontrol.block.entity.UnderfloorBlockEntity;
import net.createtraincontrol.power.RailBlocks;
import net.createtraincontrol.power.RailPower;
import net.createtraincontrol.registry.CTBlocks;
import net.createtraincontrol.train.TrainElectric;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;

/** One glued, block-built carriage on the existing north-south track in a fresh DocShots world. */
final class DocTrain {
    private DocTrain() { }

    static UUID assemble(ServerLevel level, UUID owner, BlockPos rail) {
        if (System.getProperty("createtraincontrol.docShots") == null) throw new IllegalStateException("DocShots only");
        // The same wheel order as the stock northbound train, with six blocks between bogeys.
        TrackGraph graph = null;
        var wheels = new TravellingPoint[4];
        for (int i = 0; i < wheels.length; i++) {
            var at = rail.north(4 - i * 2 - (i >= 2 ? 2 : 0));
            var loc = TrackGraphHelper.getGraphLocationAt(level, at, Direction.AxisDirection.POSITIVE, new Vec3(0, 0, 1));
            if (loc == null || graph != null && loc.graph != graph) throw new IllegalStateException("Missing track at " + at);
            graph = loc.graph;
            var start = graph.locateNode(loc.edge.getFirst());
            var end = graph.locateNode(loc.edge.getSecond());
            var edge = graph.getConnectionsFrom(start).get(end);
            if (edge == null || edge.isTurn() || edge.getDirection(true).z > -.999) {
                throw new IllegalStateException("Expected straight north-south line at " + at);
            }
            wheels[i] = new TravellingPoint(start, end, edge, loc.position, false);
        }
        var from = rail.offset(-1, 1, -5);
        var to = rail.offset(1, 4, 5);
        for (var pos : BlockPos.betweenClosed(from, to)) {
            if (!level.getBlockState(pos).isAir()) throw new IllegalStateException("Car body obstructed at " + pos);
        }
        build(level, rail);
        var body = new CarriageContraption(Direction.SOUTH);
        var glue = new SuperGlueEntity(level, SuperGlueEntity.span(from, to));
        level.addFreshEntity(glue);
        try {
            if (!body.assemble(level, rail.north(3).above()) || !body.getBlocks().containsKey(new BlockPos(0, 3, 3))) {
                throw new IllegalStateException("Create did not assemble the roof collector");
            }
            body.removeBlocksFromWorld(level, BlockPos.ZERO);
            body.expandBoundsAroundAxis(Direction.Axis.Y);
        } catch (AssemblyException e) {
            throw new IllegalStateException("Create could not assemble the custom carriage", e);
        } finally {
            glue.discard();
        }
        var bogey = AllBlocks.SMALL_BOGEY.get();
        var car = new Carriage(new CarriageBogey(bogey, false, new CompoundTag(), wheels[0], wheels[1]),
            new CarriageBogey(bogey, false, new CompoundTag(), wheels[2], wheels[3]), 6);
        var train = new Train(UUID.randomUUID(), owner, graph, List.of(car), List.of(), true, 0);
        train.name = Component.literal("CRT 01");
        car.setContraption(level, body);
        train.collectInitiallyOccupiedSignalBlocks();
        Create.RAILWAYS.addTrain(train);
        Create.RAILWAYS.markTracksDirty();
        CatnipServices.NETWORK.sendToAllClients(new AddTrainPacket(train));
        return train.id;
    }

    private static void build(ServerLevel level, BlockPos rail) {
        var bogey = AllBlocks.SMALL_BOGEY.getDefaultState().setValue(BlockStateProperties.HORIZONTAL_AXIS, Direction.Axis.Z);
        var rim = Blocks.SMOOTH_STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM);
        for (int z = -5; z <= 5; z++) {
            int end = Math.abs(z);
            for (int x = -1; x <= 1; x++) {
                var p = rail.offset(x, 1, z);
                if (x == 0) {
                    level.setBlock(p, switch (z) {
                        case -3, 3 -> bogey;
                        case -1, 1 -> RailBlocks.MOTOR.get().defaultBlockState();
                        case 0 -> CTBlocks.UNDERFLOOR_SIC.get().defaultBlockState();
                        case 2 -> CTBlocks.UNDERFLOOR_COMPRESSOR.get().defaultBlockState();
                        default -> Blocks.POLISHED_ANDESITE.defaultBlockState();
                    }, 3);
                    if (level.getBlockEntity(p) instanceof UnderfloorBlockEntity machine) {
                        machine.setMaterial(Blocks.POLISHED_ANDESITE.defaultBlockState());
                        machine.setConsumedItem(Blocks.POLISHED_ANDESITE.asItem().getDefaultInstance());
                    }
                    if (end == 5) {
                        level.setBlock(p.above(), AllBlocks.TRAIN_CONTROLS.getDefaultState()
                            .setValue(BlockStateProperties.HORIZONTAL_FACING, z < 0 ? Direction.SOUTH : Direction.NORTH), 3);
                    }
                } else {
                    level.setBlock(p, (end == 3 ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.CYAN_TERRACOTTA).defaultBlockState(), 3);
                    level.setBlock(p.above(), (end == 3 || end == 0 ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.GRAY_STAINED_GLASS)
                        .defaultBlockState(), 3);
                }
                level.setBlock(p.above(2), x == 0 ? Blocks.SMOOTH_STONE.defaultBlockState() : rim, 3);
            }
        }
        level.setBlock(rail.above(4), RailBlocks.PANTOGRAPH.get().defaultBlockState(), 3);
    }

    static UUID switchArm(UUID id, net.minecraft.server.level.ServerPlayer player) {
        var train=Create.RAILWAYS.trains.get(id);
        if (train==null || !player.getUUID().equals(train.owner)) throw new IllegalStateException("Missing staged train");
        var car=train.carriages.getFirst().anyAvailableEntity();
        var mount=car.getContraption().getBlocks().entrySet().stream()
            .filter(e -> e.getValue().state().is(RailBlocks.PANTOGRAPH.get())).findFirst().orElseThrow();
        var pos=mount.getKey();
        boolean before=net.createtraincontrol.power.PantographBlock.enabled(mount.getValue().state());
        boolean used=car.handlePlayerInteraction(player,pos,Direction.UP,net.minecraft.world.InteractionHand.OFF_HAND);
        boolean after=net.createtraincontrol.power.PantographBlock.enabled(car.getContraption().getBlocks().get(pos).state());
        LogUtils.getLogger().info("DOC SHOTS custom switch: used={}, auto={} -> {}",used,before,after);
        if (!used || before==after) throw new IllegalStateException("Collector switch did not change state");
        return id;
    }

    /** Sample the real world contact after Create has spawned the saved carriage entity. */
    static void report(UUID id) {
        var train = Create.RAILWAYS.trains.get(id);
        if (train == null) throw new IllegalStateException("Custom train not registered");
        var car = train.carriages.getFirst().anyAvailableEntity();
        if (car == null || car.getContraption() == null) throw new IllegalStateException("Custom carriage not loaded");
        var actor = car.getContraption().getActors().stream()
            .filter(a -> a.getLeft().state().is(RailBlocks.PANTOGRAPH.get())).findFirst().orElseThrow();
        var base = car.toGlobalVector(Vec3.atBottomCenterOf(actor.getLeft().pos()), 1);
        LogUtils.getLogger().info("DOC SHOTS custom car: pantograph base={}, cars={}, wired={}, height={}, voltage={} V",
            base, TrainElectric.get(train).pantographs, RailPower.wired(train), RailPower.height(car,actor.getLeft().pos()), RailPower.voltage(train));
    }
}
