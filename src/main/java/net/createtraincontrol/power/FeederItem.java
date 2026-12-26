package net.createtraincontrol.power;

import java.util.List;

import com.simibubi.create.content.trains.track.ITrackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.state.BlockState;

/** Reusable lead selector. The pending endpoint belongs to this stack, never to a global player slot. */
public final class FeederItem extends Item {
    private static final String SOURCE = "FeederSource";
    private static final String DIMENSION = "FeederDimension";
    private static final String MESSAGE = "power.create_real_trains.feeder.";
    public static final int MAX_DISTANCE = 48;

    public FeederItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable(MESSAGE + "hint"));
        tooltip.add(Component.translatable(MESSAGE + "section_hint"));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return super.isFoil(stack) || stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).contains(SOURCE);
    }

    // Both the transformer and Create track can handle clicks before Item.useOn runs.
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        return useOn(context);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        var stack = context.getItemInHand();
        var clicked = context.getClickedPos();
        var state = context.getLevel().getBlockState(clicked);
        boolean plant = state.getBlock() instanceof RailBlocks.Plant || state.getBlock() instanceof SubstationPart;
        boolean track = state.getBlock() instanceof ITrackBlock;
        var custom = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        boolean cancel = player.isShiftKeyDown() && custom.contains(SOURCE);
        if (!plant && !track && !cancel) return InteractionResult.PASS;
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        if (cancel) {
            clear(stack);
            player.displayClientMessage(Component.translatable("power.create_real_trains.cancelled"), true);
            return InteractionResult.CONSUME;
        }
        if (!allowed(level, player, clicked, context.getClickedFace(), stack)) return feedback(player, "denied");
        String dimension = level.dimension().location().toString();
        if (plant) {
            BlockPos root = owner(level, clicked, state);
            if (root == null) return feedback(player, "missing");
            if (!allowed(level, player, root, Direction.UP, stack)) return feedback(player, "denied");
            if (player.isShiftKeyDown()) {
                RailPower.disconnectFeeder(level, root);
                return feedback(player, "auto");
            }
            CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> {
                data.putLong(SOURCE, root.asLong());
                data.putString(DIMENSION, dimension);
            });
            return feedback(player, "start");
        }

        var data = custom.copyTag();
        if (!data.contains(SOURCE, Tag.TAG_LONG)) {
            var grid = RailPower.grid(level);
            var node = grid.wires.get(clicked);
            if (node == null || node.broken) return feedback(player, "unwired");
            if (player.isShiftKeyDown()) {
                // Do not place a deliberate phase break in the stopping zone or on a turnout.
                // Removing a pre-existing one remains possible if the layout changes.
                if (node.section == LineGrid.Section.AUTO && (node.keepClear() || node.links.size() != 2)) {
                    return feedback(player, "section_clearance");
                }
                node.section = switch (node.section) {
                    case AUTO -> LineGrid.Section.AIR;
                    case AIR -> LineGrid.Section.NEUTRAL;
                    case NEUTRAL -> LineGrid.Section.AUTO;
                };
                grid.invalidate();
            }
            grid.rebuild();
            String mode = node.neutral ? "neutral" : node.boundary ? "air" : "ordinary";
            if (node.feed != null && node.feed.parent != null && node.feed.parent.conflict) mode = "conflict";
            String selection = node.section == LineGrid.Section.AUTO ? "automatic" : "manual";
            return feedback(player, "section_status", Component.translatable(MESSAGE + selection),
                Component.translatable(MESSAGE + mode), Math.round(grid.voltage(node, level.getGameTime())),
                node.feed == null ? 0 : Math.round(node.distance));
        }
        var source = BlockPos.of(data.getLong(SOURCE));
        if (!dimension.equals(data.getString(DIMENSION)) || source.equals(clicked)) {
            clear(stack);
            return feedback(player, "missing");
        }
        if (source.distSqr(clicked) > MAX_DISTANCE * MAX_DISTANCE) return feedback(player, "range", MAX_DISTANCE);
        if (!level.hasChunkAt(source) || !(level.getBlockEntity(source) instanceof RailBlocks.PlantEntity)) {
            clear(stack);
            return feedback(player, "missing");
        }
        if (!allowed(level, player, source, Direction.UP, stack)) return feedback(player, "denied");
        // A failed second click is retryable, and never drops an existing connection.
        if (!RailPower.connectFeeder(level, source, clicked)) return feedback(player, "unwired");
        clear(stack);
        return feedback(player, "linked");
    }

    private static BlockPos owner(ServerLevel level, BlockPos clicked, BlockState state) {
        var root = clicked;
        if (state.getBlock() instanceof SubstationPart) {
            int index = state.getValue(SubstationPart.PART);
            if (!SubstationPart.occupied(index)) return null;
            root = SubstationPart.center(clicked, index);
            if (!level.hasChunkAt(root) || !level.getBlockState(root).is(RailBlocks.SUBSTATION.get())) return null;
        }
        return level.getBlockEntity(root) instanceof RailBlocks.PlantEntity ? root : null;
    }

    private static boolean allowed(ServerLevel level, Player player, BlockPos pos, Direction face, ItemStack stack) {
        return player.mayBuild() && level.getWorldBorder().isWithinBounds(pos)
            && level.mayInteract(player, pos) && player.mayUseItemAt(pos, face, stack);
    }

    private static void clear(ItemStack stack) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> {
            data.remove(SOURCE);
            data.remove(DIMENSION);
        });
    }

    private static InteractionResult feedback(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable(MESSAGE + key, args), true);
        return InteractionResult.CONSUME;
    }
}
