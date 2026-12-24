package net.createrealtrain.diy;

import com.simibubi.create.api.contraption.BlockMovementChecks.CheckResult;
import net.createmod.catnip.math.VoxelShaper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.DOOR_HINGE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER;
import static net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER;

final class SeatEndRail extends Block {
    private static final VoxelShaper LEFT_LOWER = profile(.75, false);
    private static final VoxelShaper LEFT_UPPER = profile(.75, true);
    private static final VoxelShaper RIGHT_LOWER = profile(15.25, false);
    private static final VoxelShaper RIGHT_UPPER = profile(15.25, true);
    private static final VoxelShaper LEFT_POLE_LOWER = pole(.75, false);
    private static final VoxelShaper LEFT_POLE_UPPER = pole(.75, true);
    private static final VoxelShaper RIGHT_POLE_LOWER = pole(15.25, false);
    private static final VoxelShaper RIGHT_POLE_UPPER = pole(15.25, true);
    private final boolean grabPole;

    SeatEndRail(Properties properties, boolean grabPole) {
        super(properties);
        this.grabPole = grabPole;
        registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH)
            .setValue(DOOR_HINGE, DoorHingeSide.LEFT).setValue(DOUBLE_BLOCK_HALF, LOWER));
    }

    private static VoxelShaper pole(double x, boolean upper) {
        var stem = upper ? box(x-.55, 0, 12.2, x+.55, 16, 15.15)
                         : box(x-.55, 0, 11.7, x+.55, 16, 13.9);
        var pad = box(x-.7, upper ? 15.5 : 0, upper ? 13 : 11.5, x+.7, upper ? 16 : .5, upper ? 15.5 : 14);
        return VoxelShaper.forHorizontal(Shapes.or(stem,pad), Direction.NORTH);
    }

    private static VoxelShaper profile(double x, boolean upper) {
        VoxelShape shape = upper ? Shapes.or(
            box(x-.55, 0, 1, x+.55, 9.4, 2.8),
            box(x-.55, 8.6, 1.5, x+.55, 12.5, 5.5),
            box(x-.55, 12.1, 4.4, x+.55, 13.7, 14.8),
            box(x-.5, 0, 2.3, x+.5, 5.8, 15.2)) : Shapes.or(
            box(x-.55, 5.1, 1.1, x+.55, 16, 15.7),
            box(x-.55, 0, 12.3, x+.55, 5.1, 15));
        return VoxelShaper.forHorizontal(shape, Direction.NORTH);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HORIZONTAL_FACING, DOOR_HINGE, DOUBLE_BLOCK_HALF);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var top = pos.above();
        if (level.isOutsideBuildHeight(top) || !level.getWorldBorder().isWithinBounds(top)
                || !level.getBlockState(top).canBeReplaced(context)) return null;
        var player = context.getPlayer();
        if (player != null && !player.mayUseItemAt(top, Direction.UP, context.getItemInHand())) return null;
        Direction facing = context.getHorizontalDirection().getOpposite();
        var hit = context.getClickLocation().subtract(pos.getX()+.5, pos.getY(), pos.getZ()+.5);
        DoorHingeSide side = null;
        for (Direction towardSeat : Direction.Plane.HORIZONTAL) {
            var neighbour = level.getBlockState(pos.relative(towardSeat));
            if (!neighbour.is(DiySeats.SEAT.get())) continue;
            var seatFacing = neighbour.getValue(HORIZONTAL_FACING);
            if (grabPole ? seatFacing != towardSeat.getOpposite() : seatFacing.getAxis() == towardSeat.getAxis()) continue;
            facing = seatFacing;
            if (!grabPole) side = towardSeat == facing.getClockWise() ? DoorHingeSide.RIGHT : DoorHingeSide.LEFT;
            break;
        }
        if (side == null) {
            var right = facing.getClockWise();
            side = hit.x * right.getStepX() + hit.z * right.getStepZ() > 0 ? DoorHingeSide.RIGHT : DoorHingeSide.LEFT;
        }
        return defaultBlockState().setValue(HORIZONTAL_FACING, facing)
            .setValue(DOOR_HINGE, side);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        level.setBlock(pos.above(), state.setValue(DOUBLE_BLOCK_HALF, UPPER), UPDATE_ALL);
    }

    @Override protected BlockState updateShape(BlockState state, Direction side, BlockState neighbour, LevelAccessor level,
                                               BlockPos pos, BlockPos neighborPos) {
        DoubleBlockHalf half = state.getValue(DOUBLE_BLOCK_HALF);
        if (side == (half == LOWER ? Direction.UP : Direction.DOWN)) {
            if (!neighbour.is(this) || neighbour.getValue(DOUBLE_BLOCK_HALF) == half) return Blocks.AIR.defaultBlockState();
            return neighbour.setValue(DOUBLE_BLOCK_HALF, half);
        }
        return super.updateShape(state, side, neighbour, level, pos, neighborPos);
    }

    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative() && state.getValue(DOUBLE_BLOCK_HALF) == UPPER
            && level.getBlockState(pos.below()).is(this)) {
            level.setBlock(pos.below(), Blocks.AIR.defaultBlockState(), UPDATE_ALL | UPDATE_SUPPRESS_DROPS);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    static CheckResult connectedHalf(BlockState state, Level level, BlockPos pos, Direction direction) {
        if (!(state.getBlock() instanceof SeatEndRail)) return CheckResult.PASS;
        var half = state.getValue(DOUBLE_BLOCK_HALF);
        if (direction != (half == LOWER ? Direction.UP : Direction.DOWN)) return CheckResult.PASS;
        var neighbour = level.getBlockState(pos.relative(direction));
        return neighbour.is(state.getBlock()) && neighbour.getValue(DOUBLE_BLOCK_HALF) != half ? CheckResult.SUCCESS : CheckResult.PASS;
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(HORIZONTAL_FACING, rotation.rotate(state.getValue(HORIZONTAL_FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        return rotate(state, mirror.getRotation(state.getValue(HORIZONTAL_FACING))).cycle(DOOR_HINGE);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        boolean left = state.getValue(DOOR_HINGE) == DoorHingeSide.LEFT;
        boolean lower = state.getValue(DOUBLE_BLOCK_HALF) == LOWER;
        VoxelShaper shaper;
        if (grabPole) shaper = lower ? (left ? LEFT_POLE_LOWER : RIGHT_POLE_LOWER) : (left ? LEFT_POLE_UPPER : RIGHT_POLE_UPPER);
        else shaper = lower ? (left ? LEFT_LOWER : RIGHT_LOWER) : (left ? LEFT_UPPER : RIGHT_UPPER);
        return shaper.get(state.getValue(BlockStateProperties.HORIZONTAL_FACING));
    }
}
