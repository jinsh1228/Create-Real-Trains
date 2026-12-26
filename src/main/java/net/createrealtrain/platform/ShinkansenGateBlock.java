package net.createrealtrain.platform;

import com.simibubi.create.AllItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Eight collision cells and a single controller at the bottom centre of the opening. */
public final class ShinkansenGateBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty SECTION = IntegerProperty.create("section", 0, 3);
    public static final IntegerProperty ROW = IntegerProperty.create("row", 0, 1);
    private static final ThreadLocal<Boolean> REMOVING = ThreadLocal.withInitial(() -> false);

    ShinkansenGateBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(SECTION, 1).setValue(ROW, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SECTION, ROW);
    }

    public static BlockPos anchor(BlockPos pos, BlockState state) {
        return pos.relative(state.getValue(FACING).getClockWise(), 1 - state.getValue(SECTION)).below(state.getValue(ROW));
    }

    static ShinkansenGate controller(BlockGetter world, BlockPos pos, BlockState state) {
        var anchor = anchor(pos, state);
        if (world instanceof Level level && !level.hasChunkAt(anchor)) return null;
        if (world.getBlockEntity(anchor) instanceof ShinkansenGate gate && gate.getBlockState().is(state.getBlock())
                && gate.facing() == state.getValue(FACING)) return gate;
        return null;
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(SECTION) == 1 && state.getValue(ROW) == 0 ? new ShinkansenGate(pos, state) : null;
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel server) || type != ShinkansenGates.TYPE.get()) return null;
        return (world, pos, value, entity) -> ((ShinkansenGate) entity).tick(server);
    }

    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        var gate = controller(world, pos, state);
        if (gate != null) return gate.shape(state);
        double top = state.getValue(ROW) == 0 ? 1 : .60;
        return state.getValue(FACING).getAxis() == Direction.Axis.Z
            ? Shapes.box(0, 0, .35, 1, top, .65) : Shapes.box(.35, 0, 0, .65, top, 1);
    }

    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state, world, pos, context);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moved) {
        if (!level.isClientSide) {
            var gate = controller(level, pos, state);
            if (gate != null) gate.powerDirty = true;
        }
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.mayBuild() || !level.mayInteract(player, pos)) return InteractionResult.PASS;
        if (!level.isClientSide) {
            var gate = controller(level, pos, state);
            if (gate != null) gate.button(player);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                        Player player, InteractionHand hand, BlockHitResult hit) {
        boolean dismantle = player.isShiftKeyDown();
        if (!AllItems.WRENCH.isIn(stack) || !dismantle && !state.is(ShinkansenGates.N700S.get()))
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!player.mayBuild() || !level.mayInteract(player, pos)) return ItemInteractionResult.FAIL;
        if (!level.isClientSide) {
            if (dismantle) recover(level, pos, state, player);
            else {
                var gate = controller(level, pos, state);
                if (gate != null) gate.cycleStyle(player);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        var result = super.playerWillDestroy(level, pos, state, player);
        if (!level.isClientSide) recover(level, pos, state, player);
        return result;
    }

    private void recover(Level level, BlockPos pos, BlockState state, Player player) {
        if (controller(level, pos, state) == null) return;
        remove(level, anchor(pos, state), state.getValue(FACING));
        if (!player.getAbilities().instabuild) player.getInventory().placeItemBackInInventory(new ItemStack(this));
    }

    @Override protected void onRemove(BlockState old, Level level, BlockPos pos, BlockState replacement, boolean moved) {
        if (!level.isClientSide && !replacement.is(this) && !REMOVING.get())
            remove(level, anchor(pos, old), old.getValue(FACING));
        super.onRemove(old, level, pos, replacement, moved);
    }

    void remove(Level level, BlockPos anchor, Direction facing) {
        if (REMOVING.get()) return;
        REMOVING.set(true);
        try {
            for (int col = -1; col <= 2; col++) for (int row = 0; row < 2; row++) {
                var pos = anchor.relative(facing.getClockWise(), col).above(row);
                var state = level.getBlockState(pos);
                if (state.is(this) && state.getValue(FACING) == facing && anchor(pos, state).equals(anchor))
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), PlatformDoors.FLAGS);
            }
        } finally {
            REMOVING.remove();
        }
    }
}
