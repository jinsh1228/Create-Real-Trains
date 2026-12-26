package net.createtraincontrol.wayside;

import com.simibubi.create.Create;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.trains.track.TrackTargetingBehaviour;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import java.util.List;
import net.createtraincontrol.registry.CTTrains;
import net.createtraincontrol.train.RoutePoint;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class RouteController extends Block implements IBE<RouteController.Box>, IWrenchable {
    private static final VoxelShape CASE = box(2, 0, 2, 14, 16, 14);

    RouteController() {
        super(Properties.of().strength(2.5f).noOcclusion().sound(SoundType.METAL));
        registerDefaultState(defaultBlockState().setValue(Module.FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(Module.FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(Module.FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(Module.FACING, rotation.rotate(state.getValue(Module.FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(Module.FACING)));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return CASE;
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        IBE.onRemove(state, level, pos, next);
    }

    @Override public Class<Box> getBlockEntityClass() { return Box.class; }
    @Override public BlockEntityType<Box> getBlockEntityType() { return Wayside.BOX.get(); }

    public static final class Box extends SmartBlockEntity implements TransformableBlockEntity, IHaveGoggleInformation {
        public TrackTargetingBehaviour<RoutePoint> target;

        public Box(BlockPos pos, BlockState state) {
            super(Wayside.BOX.get(), pos, state);
        }

        @Override public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
            target = new TrackTargetingBehaviour<>(this, CTTrains.ROUTE);
            behaviours.add(target);
        }

        @Override public void transform(BlockEntity be, StructureTransform transform) {
            target.transform(be, transform);
        }

        @Override public void tick() {
            super.tick();
            if (level == null || level.isClientSide) return;
            var point = target.getEdgePoint();
            if (point == null) return;
            boolean stop = level.hasNeighborSignal(worldPosition);
            if (point.held() != stop) {
                point.hold(stop);
                Create.RAILWAYS.markTracksDirty();
            }
        }

        int aspect() {
            var point = target.getEdgePoint();
            return point == null ? 0 : point.lamps();
        }

        @Override public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
            tooltip.add(Component.translatable("block.create_real_trains.route_controller"));
            tooltip.add(Component.translatable(target.getEdgePoint() == null
                ? "machine.create_real_trains.speed_limit.no_track" : "wayside.create_real_trains.controller_hint"));
            return true;
        }
    }
}
