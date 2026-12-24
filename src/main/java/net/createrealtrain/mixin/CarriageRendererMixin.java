package net.createrealtrain.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntityRenderer;
import net.createrealtrain.client.CarRenderer;
import net.createrealtrain.E235Layout;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CarriageContraptionEntityRenderer.class, remap = false)
abstract class CarriageRendererMixin {
    @Inject(method = "render(Lcom/simibubi/create/content/trains/entity/CarriageContraptionEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("TAIL"))
    private void createrealtrain$renderBody(CarriageContraptionEntity entity, float yaw, float partialTick,
            PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (entity.validForRender && !entity.firstPositionUpdate && E235Layout.isCar(entity.getContraption())) {
            // Create's cosmetic bogey-to-bogey rod would pass through the two body-mounted coupler heads.
            var carriage = entity.getCarriage();
            if (carriage != null) carriage.bogeys.forEach(bogey -> {
                if (bogey != null) bogey.couplingAnchors.replace(anchor -> null);
            });
            CarRenderer.draw(entity, partialTick, pose, buffers, light);
        }
    }
}
