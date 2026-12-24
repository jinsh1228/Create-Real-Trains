package net.createrealtrain.integration;

import com.simibubi.create.content.trains.entity.Train;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** Compatibility shim that keeps legacy {@code E235MediaSource} NBT tags harmless after CMS removal. */
public final class MediaLink {
    private static final String KEY = "E235MediaSource";

    private MediaLink() {}

    public static InteractionResult bind(UseOnContext context) {
        return InteractionResult.PASS;
    }

    public static void copyToBody(ItemStack stack, CompoundTag body) {
        // Legacy CMS media links are ignored on newly spawned vehicles.
    }

    public static void copyToItem(CompoundTag body, ItemStack stack) {
        // Legacy CMS media links are ignored when packing vehicles.
    }

    public static CompoundTag displaySource(Train train, CompoundTag body) {
        if (train != null && !train.carriages.isEmpty()) {
            var data = train.carriages.getFirst().leadingBogey().bogeyData;
            if (data.contains(KEY, 10)) return data;
        }
        return body;
    }

    static BlockPos source(CompoundTag body, Level level) {
        return null;
    }
}
