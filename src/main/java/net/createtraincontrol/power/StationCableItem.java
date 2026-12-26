package net.createtraincontrol.power;

import java.util.List;
import net.createtraincontrol.computer.ControlComputerEntity;
import net.createtraincontrol.displayboard.DisplayBoardBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** A reusable lead for a single station device. The selection travels with the reel, never the player. */
public final class StationCableItem extends Item {
    public static final int RANGE = 48;
    private static final String SOURCE = "StationCableSource";
    private static final String DIMENSION = "StationCableDimension";

    public StationCableItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable("power.create_real_trains.cable_hint"));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return super.isFoil(stack) || stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
            .contains(SOURCE);
    }

    /** Only the actual station power port accepts a cable, even on multi-panel screens and racks. */
    public static boolean isTerminal(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        var entity = level.getBlockEntity(pos);
        return entity instanceof DisplayBoardBlockEntity board && board.energy(null) != null
            || entity instanceof ControlComputerEntity computer && computer.energy(null) != null;
    }

    static boolean inRange(BlockPos start, BlockPos end) {
        return start.distSqr(end) <= RANGE * RANGE;
    }

    private static BlockPos sourceAt(Level level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (state.is(RailBlocks.SUBSTATION_PART.get())) {
            int part = state.getValue(SubstationPart.PART);
            if (!SubstationPart.occupied(part)) return null;
            var root = SubstationPart.center(pos, part);
            if (!level.hasChunkAt(root) || !level.getBlockState(root).is(RailBlocks.SUBSTATION.get())) return null;
            return root;
        }
        return state.getBlock() instanceof RailBlocks.Plant ? pos : null;
    }

    // Substation mode switches and computer menus normally consume the click before Item.useOn.
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        return useOn(context);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        var stack = context.getItemInHand();
        var level = context.getLevel();
        var pos = context.getClickedPos();
        if (player == null || player.isSpectator() || !player.mayBuild()
                || !player.mayUseItemAt(pos, context.getClickedFace(), stack)) return InteractionResult.PASS;
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        var source = sourceAt(level, pos);
        boolean selected = data.contains(SOURCE, Tag.TAG_LONG);
        boolean terminal = isTerminal(level, pos);
        if (source == null && !terminal && !selected) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!level.mayInteract(player, pos)) return InteractionResult.FAIL;

        String dimension = level.dimension().location().toString();
        String action;
        if (player.isShiftKeyDown()) {
            action = !terminal ? "cancelled"
                : RailPower.disconnectCable(server, pos) ? "cable_disconnected" : "cable_missing";
        } else if (source != null) {
            if (!level.mayInteract(player, source) || !player.mayUseItemAt(source, context.getClickedFace(), stack))
                return InteractionResult.FAIL;
            data.putLong(SOURCE, source.asLong());
            data.putString(DIMENSION, dimension);
            CustomData.set(DataComponents.CUSTOM_DATA, stack, data);
            return message(player, "cable_start");
        } else if (!selected || !terminal) {
            return message(player, "cable_terminal");
        } else {
            var start = BlockPos.of(data.getLong(SOURCE));
            if (!dimension.equals(data.getString(DIMENSION))) {
                action = "cable_range";
            } else if (!inRange(start, pos)) {
                return message(player, "cable_range");
            } else if (!level.hasChunkAt(start) || !level.mayInteract(player, start)
                    || !player.mayUseItemAt(start, context.getClickedFace(), stack)) {
                action = "cable_missing";
            } else {
                action = RailPower.connectCable(server, start, pos) ? "cable_connected" : "cable_missing";
            }
        }
        data.remove(SOURCE);
        data.remove(DIMENSION);
        CustomData.set(DataComponents.CUSTOM_DATA, stack, data);
        return message(player, action);
    }

    private static InteractionResult message(Player player, String action) {
        player.displayClientMessage(Component.translatable("power.create_real_trains." + action), true);
        return InteractionResult.SUCCESS;
    }
}
