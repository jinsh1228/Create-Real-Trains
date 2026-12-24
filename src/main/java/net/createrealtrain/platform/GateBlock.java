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

final class GateBlock extends Block implements EntityBlock {
    static final DirectionProperty REAR = BlockStateProperties.HORIZONTAL_FACING;
    static final IntegerProperty SLICE = IntegerProperty.create("section", 0, 35);
    static final IntegerProperty ROW = IntegerProperty.create("row", 0, 2);
    private static final ThreadLocal<Boolean> REMOVING = ThreadLocal.withInitial(() -> false);

    GateBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(REAR,Direction.SOUTH).setValue(SLICE,17).setValue(ROW,0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
        b.add(REAR, SLICE, ROW);
    }

    static BlockPos anchor(BlockPos pos, BlockState state) {
        return pos.relative(state.getValue(REAR), -PlatformDoors.first(state.getValue(REAR)) - state.getValue(SLICE)).below(state.getValue(ROW));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(SLICE) == -PlatformDoors.first(state.getValue(REAR)) && state.getValue(ROW) == 0 ? new GateBank(pos,state) : null;
    }

    @Override @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (type != PlatformDoors.BANK.get()) return null;
        return (world,pos,s,entity) -> ((GateBank) entity).tick();
    }

    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter world, BlockPos at, CollisionContext context) {
        if (!(world.getBlockEntity(anchor(at,s)) instanceof GateBank bank)) return fallback(s);
        return bank.shape(at, s);
    }

    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter world, BlockPos at, CollisionContext context) {
        return getShape(s,world,at,context);
    }

    private static VoxelShape fallback(BlockState s) {
        double h = Math.min(1, PlatformDoors.HEIGHT-s.getValue(ROW));
        return s.getValue(REAR).getAxis() == Direction.Axis.Z ? Shapes.box(.37,0,0,.63,h,1) : Shapes.box(0,0,.37,1,h,.63);
    }

    @Override protected void neighborChanged(BlockState s, Level world, BlockPos at, Block block, BlockPos from, boolean moved) {
        if (!world.isClientSide && world.getBlockEntity(anchor(at,s)) instanceof GateBank bank) bank.powerDirty = true;
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level world, BlockPos pos, Player p, BlockHitResult hit) {
        if (!p.mayBuild()) return InteractionResult.PASS;
        if (!world.isClientSide && world.getBlockEntity(anchor(pos,s)) instanceof GateBank bank) bank.button(p,hit.getLocation());
        return InteractionResult.sidedSuccess(world.isClientSide);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level world, BlockPos pos, Player p,
                                                        InteractionHand hand, BlockHitResult hit) {
        if (stack.is(net.minecraft.tags.ItemTags.SHOVELS) && p.mayBuild() && world.mayInteract(p,pos)) {
            if (!world.isClientSide && world.getBlockEntity(anchor(pos,s)) instanceof GateBank bank) bank.clearSnow(hit.getLocation());
            return ItemInteractionResult.sidedSuccess(world.isClientSide);
        }
        if (!AllItems.WRENCH.isIn(stack) || !p.isShiftKeyDown()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!p.mayBuild() || !world.mayInteract(p,pos)) return ItemInteractionResult.FAIL;
        if (!world.isClientSide) recover(world,pos,s,p);
        return ItemInteractionResult.sidedSuccess(world.isClientSide);
    }

    @Override public BlockState playerWillDestroy(Level world, BlockPos at, BlockState s, Player p) {
        BlockState result = super.playerWillDestroy(world,at,s,p);
        if (!world.isClientSide) recover(world,at,s,p);
        return result;
    }

    private static void recover(Level level, BlockPos at, BlockState s, Player p) {
        var anchor = anchor(at,s);
        if (!(level.getBlockEntity(anchor) instanceof GateBank)) return;
        removeBank(level,anchor,s.getValue(REAR));
        if (!p.getAbilities().instabuild) {
            var kit = new ItemStack(PlatformDoors.KIT.get());
            if (!p.getInventory().add(kit)) p.drop(kit,false);
        }
    }

    @Override protected void onRemove(BlockState old, Level level, BlockPos pos, BlockState replacement, boolean moved) {
        if (!level.isClientSide && !replacement.is(this) && !REMOVING.get()) removeBank(level,anchor(pos,old),old.getValue(REAR));
        super.onRemove(old,level,pos,replacement,moved);
    }

    static void removeBank(Level level, BlockPos controller, Direction facing) {
        if (REMOVING.get()) return;
        REMOVING.set(true);
        try {
            for (int u = PlatformDoors.first(facing); u <= PlatformDoors.last(facing); u++) for (int h = 0; h < PlatformDoors.ROWS; h++) {
                var pos = controller.relative(facing,u).above(h);
                var s = level.getBlockState(pos);
                if (s.is(PlatformDoors.GATE.get()) && anchor(pos,s).equals(controller)) {
                    level.setBlock(pos,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),PlatformDoors.FLAGS);
                }
            }
        } finally { REMOVING.remove(); }
    }

    @Override public ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(PlatformDoors.KIT.get());
    }
}


