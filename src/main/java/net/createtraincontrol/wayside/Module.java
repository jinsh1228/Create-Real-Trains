package net.createtraincontrol.wayside;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

public class Module extends Block {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    final Kind kind;
    private final VoxelShape alongX;
    private final VoxelShape alongZ;

    Module(Kind kind) {
        super(Properties.of().strength(2.5f).noOcclusion().sound(SoundType.METAL));
        this.kind = kind;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
        double w = switch (kind) {
            case BRIDGE -> 8;
            case MAST -> 4;
            case SHUNT, ROUTE, DEPARTURE, HOME, MATRIX, YARD, ATS -> 6;
            case NAME -> 3;
            default -> 4;
        };
        alongX = box(8-w, 0, 4, 8+w, 16, 12);
        alongZ = box(4, 0, 8-w, 12, 16, 8+w);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.X ? alongZ : alongX;
    }

    static final class Panel extends Module implements EntityBlock {
        Panel(Kind kind) {
            super(kind);
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext context,
                java.util.List<Component> tooltip, TooltipFlag flag) {
            super.appendHoverText(stack, context, tooltip, flag);
            if (!kind.route()) return;
            String example = switch (kind) {
                case HOME, DEPARTURE -> "←|↑|→";
                case YARD -> "33LK:1|2|3";
                default -> "1|2|14";
            };
            tooltip.add(Component.translatable("wayside.create_real_trains.route_hint", example));
            tooltip.add(Component.translatable("wayside.create_real_trains.route_select"));
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new SignalPanel(pos, state);
        }

        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            if (level.isClientSide || !kind.head() && !kind.route()) return null;
            return (world, pos, block, entity) -> {
                if (((world.getGameTime() + pos.asLong()) & 3) == 0 && entity instanceof SignalPanel panel)
                    panel.refresh();
            };
        }

        @Override
        protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                Player player, InteractionHand hand, BlockHitResult hit) {
            if ((kind != Kind.NAME && !kind.route()) || !stack.is(Items.NAME_TAG))
                return super.useItemOn(stack, state, level, pos, player, hand, hit);
            if (!player.mayBuild() || !level.mayInteract(player, pos)) return ItemInteractionResult.FAIL;
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof SignalPanel panel) {
                Component name = stack.get(DataComponents.CUSTOM_NAME);
                panel.setLabel(name == null ? "" : name.getString());
                player.displayClientMessage(Component.translatable("wayside.create_real_trains.renamed", panel.label()), true);
            }
            return ItemInteractionResult.SUCCESS;
        }
    }
}
