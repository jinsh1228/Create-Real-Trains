package net.createtraincontrol.item;

import java.util.List;
import net.createtraincontrol.power.TrackWiring;
import net.createtraincontrol.power.CatenarySettings;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import com.simibubi.create.content.trains.track.ITrackBlock;

/** Reuses the old spool registry ID. Each kit holds its own dimension-qualified start point. */
public final class HighCapacitySpoolItem extends Item {
    private static final String START = "RailWireStart";
    private static final String DIMENSION = "RailWireDimension";

    public HighCapacitySpoolItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        if (stack.is(net.createtraincontrol.registry.CTItems.SHINKANSEN_SPOOL.get())) {
            tooltip.add(Component.translatable("power.create_real_trains.shinkansen_hint"));
        }
        tooltip.add(Component.translatable("machine.create_real_trains.train.wire_rating"));
        tooltip.add(Component.translatable("power.create_real_trains.configure"));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return CatenarySettings.open(level, player, hand);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return super.isFoil(stack) || stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().contains(START);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        var pos = context.getClickedPos();
        var stack = context.getItemInHand();
        if (player == null || !player.mayBuild() || !player.mayUseItemAt(pos, context.getClickedFace(), stack)) {
            return InteractionResult.PASS;
        }
        boolean rail = context.getLevel().getBlockState(pos).getBlock() instanceof ITrackBlock;
        if (!rail && !player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        if (!(context.getLevel() instanceof ServerLevel level)) {
            return InteractionResult.SUCCESS;
        }
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        String dim = level.dimension().location().toString();
        BlockPos first = tag.contains(START) && dim.equals(tag.getString(DIMENSION)) ? BlockPos.of(tag.getLong(START)) : null;
        tag.remove(START);
        tag.remove(DIMENSION);
        String action;
        int count = 0;
        if (player.isShiftKeyDown()) {
            if (!rail || pos.equals(first)) {
                action = "cancelled";
            } else {
                count = TrackWiring.disconnect(level, first == null ? pos : first, pos, player);
                action = count > 0 ? "cut" : "missing";
            }
        } else if (first == null) {
            if (TrackWiring.repair(level, pos)) {
                action = "repaired";
            } else {
                action = "start";
                tag.putLong(START, pos.asLong());
                tag.putString(DIMENSION, dim);
            }
        } else {
            int spacing = CatenarySettings.read(stack).spacing();
            count = stack.is(net.createtraincontrol.registry.CTItems.SHINKANSEN_SPOOL.get())
                ? TrackWiring.connectShinkansen(level, first, pos, player, spacing)
                : TrackWiring.connect(level, first, pos, player, spacing);
            action = count > 0 ? "wired" : "missing";
        }
        CustomData.set(DataComponents.CUSTOM_DATA, stack, tag);
        player.displayClientMessage(Component.translatable("power.create_real_trains." + action, count), true);
        return InteractionResult.SUCCESS;
    }
}
