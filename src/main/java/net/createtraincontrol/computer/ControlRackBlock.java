package net.createtraincontrol.computer;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class ControlRackBlock extends ControlComputerBlock {
    public ControlRackBlock(Properties properties, boolean cabinet) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(RackStructure.CABINET, cabinet)
            .setValue(RackStructure.PART, cabinet ? RackStructure.REAR_TERMINAL : 0)
            .setValue(RackStructure.LAYERS, cabinet ? 0 : 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        RackStructure.addProperties(builder);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return RackStructure.shape(state);
    }

    /** Sneaking with empty hands at the rear terminal takes the GPU card out of the bay; otherwise the front controls. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit) {
        if (player.isShiftKeyDown() && state.getValue(RackStructure.CABINET)
                && level.getBlockEntity(pos) instanceof net.createtraincontrol.computer.ControlComputerEntity computer
                && !computer.gpuCard().isEmpty()) {
            if (!level.isClientSide) {
                var message = net.createtraincontrol.item.GpuCardItem.remove(computer, player);
                if (message != null) {
                    player.displayClientMessage(message, true);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return super.useWithoutItem(state, level, pos, player, hit);
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        return InteractionResult.PASS;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moved) {
        super.onRemove(state, level, pos, replacement, moved);
        if (!moved) {
            RackStructure.removeTier(level, pos, state, replacement);
        }
    }
}
