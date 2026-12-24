package net.createrealtrain.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.createrealtrain.client.ImpactFragments;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EnderDragonRenderer;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The dragon has a dedicated renderer and does not fire RenderLivingEvent. */
@Mixin(EnderDragonRenderer.class)
abstract class DragonImpactMixin {
    @Inject(method="render(Lnet/minecraft/world/entity/boss/enderdragon/EnderDragon;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at=@At("HEAD"),cancellable=true)
    private void createrealtrain$fragments(EnderDragon dragon,float yaw,float partial,PoseStack pose,
                                           MultiBufferSource buffers,int light,CallbackInfo ci) {
        if (ImpactFragments.replaced(dragon)) ci.cancel();
    }
}
