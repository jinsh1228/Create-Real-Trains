package net.createrealtrain.diy;

import com.simibubi.create.api.behaviour.interaction.MovingInteractionBehaviour;
import com.simibubi.create.api.behaviour.movement.MovementBehaviour;
import com.simibubi.create.api.contraption.BlockMovementChecks;
import net.createrealtrain.E235Layout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** All sections belong to one doorway, including on rotating and translating Create contraptions. */
public final class PassengerDoorBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty SECTION = IntegerProperty.create("section", 0, 3);
    public static final IntegerProperty ROW = IntegerProperty.create("row", 0, 2);
    public static final IntegerProperty STEP = IntegerProperty.create("step", 0, 8);
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN, LIT = BlockStateProperties.LIT;
    public static final double GATE_APERTURE = 2.525, GATE_HEIGHT = 1.39;
    private static final double DOOR_TOP = 3.92 * E235Layout.COMPACT_SCALE;
    final boolean platform;

    public PassengerDoorBlock(Properties properties, boolean platform) {
        super(properties);
        this.platform = platform;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
            .setValue(SECTION, 0).setValue(ROW, 0).setValue(STEP, 0).setValue(OPEN, false).setValue(LIT, false));
    }

    public static void registerBehaviours(PassengerDoorBlock block) {
        MovingInteractionBehaviour.REGISTRY.register(block, new PassengerDoorMovement.Interaction());
        MovementBehaviour.REGISTRY.register(block, new PassengerDoorMovement());
        BlockMovementChecks.registerAttachedCheck((s, level, pos, direction) -> {
            if (!s.is(block)) return BlockMovementChecks.CheckResult.PASS;
            var otherPos = pos.relative(direction);
            var other = level.getBlockState(otherPos);
            if (other.is(block) && s.getValue(FACING) == other.getValue(FACING)
                    && anchor(pos, s).equals(anchor(otherPos, other))) return BlockMovementChecks.CheckResult.SUCCESS;
            return BlockMovementChecks.CheckResult.PASS;
        });
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SECTION, ROW, STEP, OPEN, LIT);
    }

    int width() { return platform ? 4 : 2; }
    int rows() { return platform ? 2 : 3; }
    public static BlockPos anchor(BlockPos pos, BlockState state) {
        return pos.relative(state.getValue(FACING).getClockWise(), -state.getValue(SECTION)).below(state.getValue(ROW));
    }
    static boolean isAnchor(BlockState state) { return state.getValue(SECTION) == 0 && state.getValue(ROW) == 0; }
    static boolean matches(BlockState base, BlockState part, int column, int row) {
        return part.is(base.getBlock()) && base.getValue(FACING) == part.getValue(FACING)
            && part.getValue(SECTION) == column && part.getValue(ROW) == row;
    }
    static BlockPos part(BlockPos base, BlockState state, int column, int row) {
        return base.relative(state.getValue(FACING).getClockWise(), column).above(row);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var base = context.getClickedPos();
        var state = defaultBlockState().setValue(FACING, context.getHorizontalDirection());
        var level = context.getLevel();
        for (int c = 0; c < width(); c++) for (int r = 0; r < rows(); r++) {
            var pos = part(base, state, c, r);
            if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || !level.getBlockState(pos).canBeReplaced(context)) return null;
            if (context.getPlayer() != null && !level.mayInteract(context.getPlayer(), pos)) return null;
        }
        return state;
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (level.isClientSide) return;
        for (int c = 0; c < width(); c++) for (int r = 0; r < rows(); r++)
            if (c != 0 || r != 0) level.setBlock(part(pos, state, c, r), state.setValue(SECTION, c).setValue(ROW, r), UPDATE_ALL);
        level.scheduleTick(pos, this, 1);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isAnchor(state) ? new PassengerDoorController(pos, state) : null;
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != DiyPassengerDoors.CONTROLLER.get()) return null;
        return (world, pos, s, entity) -> {
            var controller = (PassengerDoorController)entity;
            if (controller.motion.contains("At")) PassengerDoorDrive.stationary(controller).advance();
        };
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.mayInteract(player, pos)) return InteractionResult.PASS;
        if (!level.isClientSide && level.getBlockEntity(anchor(pos, state)) instanceof PassengerDoorController controller)
            PassengerDoorDrive.stationary(controller).toggle();
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block source, BlockPos other, boolean moved) {
        if (!level.isClientSide) level.scheduleTick(anchor(pos, state), this, 1);
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        super.onRemove(state, level, pos, next, moving);
        if (state.is(next.getBlock()) || level.isClientSide) return;
        var base = anchor(pos, state);
        for (int c = 0; c < width(); c++) for (int r = 0; r < rows(); r++)
            level.scheduleTick(part(base, state, c, r), this, 1);
    }

    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        var base = anchor(pos, state);
        if (!level.isClientSide && !base.equals(pos) && matches(state, level.getBlockState(base), 0, 0))
            level.destroyBlock(base, !player.isCreative(), player);
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var base = anchor(pos, state);
        boolean whole = true;
        for (int c = 0; c < width(); c++) for (int r = 0; r < rows(); r++) {
            var p = part(base, state, c, r);
            if (!level.isLoaded(p)) { level.scheduleTick(pos, this, 20); return; }
            whole &= matches(state, level.getBlockState(p), c, r);
        }
        if (!whole) {
            for (int c = 0; c < width(); c++) for (int r = 0; r < rows(); r++) {
                var p = part(base, state, c, r);
                if (matches(state, level.getBlockState(p), c, r)) level.destroyBlock(p, c == 0 && r == 0);
            }
        } else if (isAnchor(state) && level.getBlockEntity(base) instanceof PassengerDoorController controller) {
            PassengerDoorDrive.stationary(controller).checkPower();
        }
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING))).setValue(SECTION, width() - 1 - state.getValue(SECTION));
    }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext context) {
        int w = width(), column = s.getValue(SECTION), row = s.getValue(ROW);
        double height = platform ? GATE_HEIGHT : 3.32 * E235Layout.COMPACT_SCALE;
        double aperture = platform ? GATE_APERTURE : 2.25 * E235Layout.COMPACT_SCALE;
        double post = (w - aperture) / 2, seam = w / 2d - s.getValue(STEP) * aperture / 16;
        double frameBack = platform ? .367 : .384, frameFront = platform ? .633 : .582;
        VoxelShape framing = Shapes.or(slice(s, 0, post, 0, height, frameBack, frameFront),
            slice(s, w-post, w, 0, height, frameBack, frameFront));
        if (!platform) framing = Shapes.or(framing, slice(s, 0, w, height, DOOR_TOP, frameBack, frameFront));
        if (column >= w || row >= rows()) return Shapes.empty();
        double back = platform ? .43 : .477, front = platform ? .57 : .528;
        return Shapes.or(framing, slice(s, post, seam, 0, height, back, front),
            slice(s, w-seam, w-post, 0, height, back, front));
    }

    private static VoxelShape slice(BlockState s, double left, double right, double bottom, double top, double back, double front) {
        int c = s.getValue(SECTION), r = s.getValue(ROW);
        double x0 = Math.max(0, left-c), x1 = Math.min(1, right-c);
        double y0 = Math.max(0, bottom-r), y1 = Math.min(1, top-r);
        if (x1-x0 < 1e-6 || y1-y0 < 1e-6) return Shapes.empty();
        return switch (s.getValue(FACING)) {
            case EAST -> Shapes.box(1-front, y0, x0, 1-back, y1, x1);
            case SOUTH -> Shapes.box(1-x1, y0, 1-front, 1-x0, y1, 1-back);
            case WEST -> Shapes.box(back, y0, 1-x1, front, y1, 1-x0);
            default -> Shapes.box(x0, y0, back, x1, y1, front);
        };
    }
}
