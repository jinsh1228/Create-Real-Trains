package net.createrealtrain.integration;

import com.simibubi.create.content.trains.entity.Train;
import net.createtraincontrol.displayboard.BoardMedia;
import net.createtraincontrol.displayboard.DisplayBoardBlockEntity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;

/** Copy a clip address, never a chunk reference. Old E235MediaSource tags are deliberately ignored. */
public final class MediaLink {
    private static final String KEY = "CRTAdVideo";
    public static final int VIDEO = 5;

    private MediaLink() { }

    public static InteractionResult bind(UseOnContext context) {
        var player = context.getPlayer();
        var level = context.getLevel();
        var pos = context.getClickedPos();
        if (player == null || !player.isShiftKeyDown()
                || !(level.getBlockEntity(pos) instanceof DisplayBoardBlockEntity panel)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            var board = panel.controller();
            if (board == null || !board.mayChangeMedia(player, pos)
                    || board.activeMedia() != DisplayBoardBlockEntity.VIDEO) {
                player.displayClientMessage(Component.translatable("message.create_real_trains.media_remote_source"), true);
                return InteractionResult.FAIL;
            }
            String url = board.videoUrl();
            if (!url.isEmpty() && !BoardMedia.allowed(url)) {
                return InteractionResult.FAIL;
            }
            CustomData.update(DataComponents.CUSTOM_DATA, context.getItemInHand(), data -> set(data, url));
            player.displayClientMessage(Component.translatable(url.isEmpty()
                ? "message.create_real_trains.media_train_cleared" : "message.create_real_trains.media_train_linked"), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    public static void set(CompoundTag data, String url) {
        if (BoardMedia.allowed(url)) {
            data.putString(KEY, url);
        } else {
            data.remove(KEY);
        }
    }

    static String address(CompoundTag data) {
        return data == null ? "" : data.getString(KEY);
    }

    public static void copyToBody(ItemStack stack, CompoundTag body) {
        set(body, address(stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag()));
    }

    public static void copyToItem(CompoundTag body, ItemStack stack) {
        if (BoardMedia.allowed(address(body))) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> set(data, address(body)));
        }
    }

    public static CompoundTag displaySource(Train train, CompoundTag body) {
        if (train != null && !train.carriages.isEmpty()) {
            var data = train.carriages.getFirst().leadingBogey().bogeyData;
            if (data.getInt(PassengerInfo.AD) == VIDEO && data.contains(KEY)) {
                return data;
            }
        }
        return body;
    }
}
