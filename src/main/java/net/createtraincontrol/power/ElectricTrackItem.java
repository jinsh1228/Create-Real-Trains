package net.createtraincontrol.power;

import java.util.Map;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.trains.track.ITrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockItem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;

/** Create owns placement, material costs, turn geometry and the resulting track block. */
public final class ElectricTrackItem extends TrackBlockItem {
    public ElectricTrackItem(Properties properties) {
        super(AllBlocks.TRACK.get(), properties);
    }

    // The ordinary Create track must remain the canonical item for picking or breaking that block.
    @Override public void registerBlocks(Map<Block, Item> items, Item item) { }
    @SuppressWarnings("removal")
    @Override public void removeFromBlockToItemMap(Map<Block, Item> items, Item item) { }
    @Override public String getDescriptionId() { return "item.create_real_trains.electrified_track"; }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player.isShiftKeyDown() && player.getItemInHand(hand).has(AllDataComponents.TRACK_CONNECTING_FROM)) {
            return super.use(level, player, hand);
        }
        return CatenarySettings.open(level, player, hand);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(CatenarySettings.text("configure"));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level)) {
            return super.useOn(context);
        }
        var settings = CatenarySettings.read(context.getItemInHand());
        if (!settings.automatic()) {
            return super.useOn(context);
        }
        var clicked = context.getClickedPos();
        var player = context.getPlayer();
        boolean connecting = player != null && context.getHand() == InteractionHand.MAIN_HAND;
        var from = connecting ? context.getItemInHand().get(AllDataComponents.TRACK_CONNECTING_FROM) : null;
        var state = level.getBlockState(clicked);
        boolean rail = state.getBlock() instanceof ITrackBlock;
        if (connecting && (from == null && rail || from != null && player.isShiftKeyDown())) {
            return super.useOn(context); // Selecting or cancelling does not place any track.
        }
        var target = from == null ? new BlockPlaceContext(context).getClickedPos()
            : rail || state.canBeReplaced() ? clicked : clicked.relative(context.getClickedFace());
        var result = super.useOn(context);
        if (result.consumesAction() && level.getBlockState(target).getBlock() instanceof ITrackBlock) {
            TrackWiring.placed(level, from == null ? target : from.pos(), target, player, settings.spacing());
        }
        return result;
    }
}
