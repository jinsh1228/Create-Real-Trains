package net.createtraincontrol.power;

import com.simibubi.create.api.behaviour.interaction.MovingInteractionBehaviour;
import com.simibubi.create.api.behaviour.movement.MovementBehaviour;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.contraptions.render.ContraptionMatrices;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.foundation.virtualWorld.VirtualRenderWorld;
import net.createtraincontrol.train.TrainElectric;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** A roof-mounted collector on a player-built carriage. The state travels with the block. */
public final class PantographBlock extends Block implements EntityBlock, IWrenchable {
    public static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty STOWED=BooleanProperty.create("stowed");
    private static final VoxelShape FOLDED=box(0,0,0,16,6.4,16);

    PantographBlock() {
        super(RailBlocks.metal());
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(STOWED,false));
    }

    static void register() {
        var block=RailBlocks.PANTOGRAPH.get();
        MovingInteractionBehaviour.REGISTRY.register(block,new Switch());
        MovementBehaviour.REGISTRY.register(block,new Arm());
    }

    public static boolean enabled(BlockState state) {
        return state.is(RailBlocks.PANTOGRAPH.get()) && !state.getValue(STOWED);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACING,STOWED);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        return defaultBlockState().setValue(FACING,c.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state,Rotation r) {
        return state.setValue(FACING,r.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state,Mirror mirror) {
        return state.setValue(FACING,mirror.mirror(state.getValue(FACING)));
    }

    @Override protected VoxelShape getShape(BlockState s,BlockGetter world,BlockPos pos,CollisionContext ctx) {
        return FOLDED;
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Base(pos,state); }

    public static final class Base extends BlockEntity {
        Base(BlockPos pos,BlockState state) { super(RailBlocks.COLLECTOR.get(),pos,state); }
    }

    private static BlockState toggle(BlockState state,Player player) {
        var next=state.cycle(STOWED);
        player.displayClientMessage(Component.translatable("message.create_real_trains.pantograph_"+
            (enabled(next) ? "auto" : "stowed")),true);
        return next;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isSpectator() || !player.mayBuild() || !level.mayInteract(player,pos) ||
            !player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide) level.setBlockAndUpdate(pos,toggle(state,player));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static final class Switch extends MovingInteractionBehaviour {
        @Override public boolean handlePlayerInteraction(Player player,InteractionHand hand,BlockPos pos,
                                                         AbstractContraptionEntity entity) {
            if (!(entity instanceof CarriageContraptionEntity car) || player.isSpectator() || !player.mayBuild()
                || !player.getItemInHand(hand).isEmpty() || !entity.canInteractWithBlock(player,pos,player.blockInteractionRange()+1))
                return false;
            var info=entity.getContraption().getBlocks().get(pos);
            if (info==null || !info.state().is(RailBlocks.PANTOGRAPH.get())) return false;
            if (!entity.level().isClientSide) {
                car.setBlock(pos,new StructureBlockInfo(pos,toggle(info.state(),player),info.nbt()));
                TrainElectric.invalidate(car);
            }
            return true;
        }
    }

    private static final class Arm implements MovementBehaviour {
        @Override public boolean disableBlockEntityRendering() { return true; }
        @Override @OnlyIn(Dist.CLIENT)
        public void renderInContraption(MovementContext ctx,VirtualRenderWorld world,ContraptionMatrices matrices,MultiBufferSource out) {
            PantographArm.moving(ctx,matrices,out);
        }
    }
}
