package net.createrealtrain.platform;

import com.simibubi.create.AllItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class AlarmBlock extends Block implements EntityBlock {
    static final DirectionProperty FACE = BlockStateProperties.HORIZONTAL_FACING;
    static final BooleanProperty ACTIVE = BlockStateProperties.POWERED;
    static final BooleanProperty LIT = BlockStateProperties.LIT;
    final boolean signal;

    AlarmBlock(Properties props, boolean signal) {
        super(props);
        this.signal = signal;
        registerDefaultState(defaultBlockState().setValue(FACE, Direction.NORTH).setValue(ACTIVE, false).setValue(LIT, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
        b.add(FACE,ACTIVE,LIT);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACE,ctx.getHorizontalDirection().getOpposite());
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACE, rotation.rotate(state.getValue(FACE)));
    }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACE)));
    }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        if (signal) return box(1,0,1,15,16,15);
        return switch (s.getValue(FACE)) {
            case NORTH -> box(3,1,9,13,15,16);
            case SOUTH -> box(3,1,0,13,15,7);
            case WEST -> box(9,1,3,16,15,13);
            default -> box(0,1,3,7,15,13);
        };
    }
    @Override public BlockEntity newBlockEntity(BlockPos at, BlockState state) { return new AlarmUnit(at,state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world, BlockState s, BlockEntityType<T> type) {
        if (type != PlatformAlarm.TYPE.get()) return null;
        if (world.isClientSide)
            return signal ? (w,p,b,e) -> AlarmSound.tick((AlarmUnit)e) : null;
        return (w,p,b,e) -> ((AlarmUnit)e).tick((ServerLevel)w);
    }
    @Override protected void neighborChanged(BlockState s, Level world, BlockPos at, Block block, BlockPos from, boolean moved) {
        if (world instanceof ServerLevel level && world.getBlockEntity(at) instanceof AlarmUnit unit) unit.update(level);
    }
    @Override protected boolean isSignalSource(BlockState state) { return true; }
    @Override protected int getSignal(BlockState s, BlockGetter world, BlockPos pos, Direction side) {
        // Minecraft queries from the receiver towards the source. Read only the rear, output only the front.
        return s.getValue(ACTIVE) && side == s.getValue(FACE).getOpposite() ? 15 : 0;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level world, BlockPos pos, Player p, BlockHitResult hit) {
        if (p instanceof ServerPlayer player && world.getBlockEntity(pos) instanceof AlarmUnit unit)
            unit.interact(player, p.isShiftKeyDown());
        return InteractionResult.sidedSuccess(world.isClientSide);
    }
    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level world, BlockPos pos, Player p,
                                                        InteractionHand hand, BlockHitResult hit) {
        if (!AllItems.WRENCH.isIn(stack)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (p instanceof ServerPlayer player && world.getBlockEntity(pos) instanceof AlarmUnit unit)
            unit.interact(player,true);
        return ItemInteractionResult.sidedSuccess(world.isClientSide);
    }
    @Override protected void onRemove(BlockState s, Level world, BlockPos pos, BlockState to, boolean moved) {
        if (!s.is(to.getBlock()) && world instanceof ServerLevel level && !signal) {
            AlarmState.get(level.getServer()).set(level,pos,null);
        }
        super.onRemove(s,world,pos,to,moved);
    }
}
