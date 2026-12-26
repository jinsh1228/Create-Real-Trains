package net.createtraincontrol.timetable;

import java.util.List;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.trains.track.TrackTargetingBehaviour;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.CenteredSideValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.filtering.FilteringBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;

public final class LegacyAnchor extends Block implements IBE<LegacyAnchor.Entity>, IWrenchable {
    private static final BooleanProperty ENABLED = BooleanProperty.create("enabled");
    private static final BooleanProperty HAS_INPUT = BooleanProperty.create("has_input");

    LegacyAnchor() {
        super(Properties.ofFullCopy(Blocks.COPPER_BLOCK));
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.POWERED, false)
            .setValue(ENABLED, true).setValue(HAS_INPUT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.POWERED, ENABLED, HAS_INPUT);
    }

    @Override public Class<Entity> getBlockEntityClass() { return Entity.class; }
    @Override public BlockEntityType<? extends Entity> getBlockEntityType() { return LegacyFixtures.ANCHOR_TYPE.get(); }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        var stack = new ItemStack(this);
        if (builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Entity entity) {
            // Re-select the track when placing. Never carry a live observer UUID to another position.
            var data = new CompoundTag();
            data.putInt("CrtCostSteps", entity.setting.getValue());
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        }
        return List.of(stack);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity player, ItemStack stack) {
        super.setPlacedBy(level, pos, state, player, stack);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof Entity entity) {
            var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            entity.setting.setValue(data.contains("CrtCostSteps", Tag.TAG_INT) ? Math.clamp(data.getInt("CrtCostSteps"), 0, 100) : 5);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        IBE.onRemove(state, level, pos, next);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof Entity marker) {
            player.displayClientMessage(Component.translatable("create_real_trains.route.anchor", marker.cost()), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return direction.getAxis().isHorizontal() && state.getValue(BlockStateProperties.POWERED) ? 15 : 0;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof Entity marker)) return 0;
        int cost = marker.cost();
        return cost > 0 ? 1 + cost * 14 / 1000 : 0;
    }

    static int effective(int steps, int power) {
        return Math.clamp(steps, 0, 100) * 10 * (15 - Math.clamp(power, 0, 15)) / 15;
    }

    public static final class Entity extends SmartBlockEntity {
        private TrackTargetingBehaviour<LegacyPenalty> targeting;
        private ScrollValueBehaviour setting;
        private int last = -1;
        private LegacyPenalty current;
        private long nextNotify;
        private CompoundTag archive;

        Entity(BlockPos pos, BlockState state) {
            super(LegacyFixtures.ANCHOR_TYPE.get(), pos, state);
        }

        @Override
        public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
            targeting = new TrackTargetingBehaviour<>(this, LegacyPenalty.TYPE);
            behaviours.add(targeting);
            var filter = new FilteringBehaviour(this, new CenteredSideValueBoxTransform((state, face) -> face.getAxis().isHorizontal()));
            filter.withCallback(stack -> {
                if (level == null || level.isClientSide) return;
                var marker = targeting.getEdgePoint();
                if (marker != null) marker.setFilterAndNotify(level, stack);
            });
            behaviours.add(filter);
            setting = new ScrollValueBehaviour(Component.translatable("create_real_trains.route.cost"), this,
                new CenteredSideValueBoxTransform((state, face) -> face.getAxis().isVertical()));
            setting.between(0, 100).withFormatter(value -> Integer.toString(value * 10)).requiresWrench();
            setting.value = 5;
            behaviours.add(setting);
        }

        @Override
        protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
            if (!clientPacket && tag.contains("CrtNavigatorData", Tag.TAG_COMPOUND)) {
                archive = tag.getCompound("CrtNavigatorData").copy();
            } else if (!clientPacket && tag.getString("id").equals("createrailwaysnavigator:penalty_anchor_block_entity")) {
                archive = tag.copy();
            }
            super.read(tag, registries, clientPacket);
            if (!tag.contains("ScrollValue", Tag.TAG_INT)) setting.value = 5;
        }

        @Override
        protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
            super.write(tag, registries, clientPacket);
            if (!clientPacket && archive != null) tag.put("CrtNavigatorData", archive.copy());
        }

        int input() {
            if (level == null) return 0;
            return Math.max(level.getSignal(worldPosition.above(), Direction.UP), level.getSignal(worldPosition.below(), Direction.DOWN));
        }

        int cost() {
            return effective(setting.getValue(), input());
        }

        @Override
        public void tick() {
            super.tick();
            if (level == null || level.isClientSide) return;
            var marker = targeting.getEdgePoint();
            if (marker == null) return;
            int input = input();
            int cost = effective(setting.getValue(), input);
            var state = getBlockState();
            var next = state.setValue(ENABLED, cost > 0).setValue(HAS_INPUT, input > 0)
                .setValue(BlockStateProperties.POWERED, marker.passing());
            if (next != state) level.setBlock(worldPosition, next, Block.UPDATE_ALL);
            if (marker != current || last != cost && level.getGameTime() >= nextNotify) {
                marker.update(level, cost);
                level.updateNeighbourForOutputSignal(worldPosition, state.getBlock());
                current = marker;
                nextNotify = level.getGameTime() + 20;
                last = cost;
            }
        }
    }
}
