package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235Auxiliary;
import net.createrealtrain.E5Baggage;
import net.createrealtrain.E5InteriorLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

/** Displays the synced stacks on the two surfaces built by e5_cabin_trim.luggage. */
final class E5BaggageRenderer {
    private E5BaggageRenderer() {}

    static void draw(CarriageContraptionEntity car, int number, Vec3 eye, PoseStack pose,
                     MultiBufferSource buffers, int light, E235Auxiliary.Supply supply) {
        int side = E5InteriorLayout.baggageSide(number);
        if (side == 0 || side * eye.x > 1.5 || Math.abs(eye.y - 3.2) > 4) return;
        double z = E5InteriorLayout.baggageZ(number);
        // Behind the opaque luggage window and the wood end screens nothing
        // is visible. Cull before requesting stacks, models or item buffers.
        if (eye.distanceToSqr(1.65 * side, 3.19, z) > 12 * 12 || IrisShaders.shadowPass()) return;
        var stacks = E5Baggage.visible(car);
        int slots = Math.min(9, stacks.size());
        if (slots == 0) return;
        int count = 0;
        for (int i = 0; i < slots; i++) if (!stacks.get(i).isEmpty()) count++;
        if (count == 0) return;

        int minimum = supply == E235Auxiliary.Supply.NORMAL ? 15 :
                      supply == E235Auxiliary.Supply.RESERVE ? 8 : 0;
        int lighting = LightTexture.pack(Math.max(minimum, LightTexture.block(light)), LightTexture.sky(light));
        var renderer = Minecraft.getInstance().getItemRenderer();
        double span = number == 9 ? .88 : 1.05;
        int index = 0;
        for (int i = 0; i < slots; i++) {
            var stack = stacks.get(i);
            if (stack.isEmpty()) continue;
            // Keep every occupied slot visible from the aisle, even with all nine filled.
            int row = index % 2, column = index / 2;
            int columns = (count + 1 - row) / 2;
            double cell = span / columns;
            double depth = (row == 0 ? 1.45 : 1.29) + .031 * (column % 2);
            double top = row == 0 ? 2.121 : 3.217;
            double along = z + side * (column - (columns - 1) * .5) * cell;
            var baked = renderer.getModel(stack, car.level(), null, car.getId() * 9 + i);
            // FIXED preserves item display overrides such as the short trident
            // model. Compensate the stock half-size transform of block items.
            var fixed = baked.getTransforms().getTransform(ItemDisplayContext.FIXED);
            float extent = Math.max(.5f, Math.max(Math.abs(fixed.scale.x()),
                    Math.max(Math.abs(fixed.scale.y()), Math.abs(fixed.scale.z()))));
            float size = (float) Math.min(row == 1 ? .38 : .67, cell * .855);
            float scale = size / extent;
            pose.pushPose();
            pose.translate(side * depth, top + .008 + scale * Math.abs(fixed.scale.y()) * .5, along);
            // Angle the luggage a little so blocks show their depth, with no per-frame motion.
            pose.mulPose(Axis.YP.rotationDegrees(-side * 90f + ((i * 7 + 3) % 17 - 8)));
            pose.scale(scale, scale, scale);
            pose.translate(-fixed.translation.x(), -fixed.translation.y(), -fixed.translation.z());
            renderer.render(stack, ItemDisplayContext.FIXED, false, pose, buffers, lighting,
                    OverlayTexture.NO_OVERLAY, baked);
            pose.popPose();
            index++;
        }
    }
}
