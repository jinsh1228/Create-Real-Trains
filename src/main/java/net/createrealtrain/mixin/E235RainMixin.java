package net.createrealtrain.mixin;

import net.createrealtrain.E235Roof;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
abstract class E235RainMixin {
    @Inject(method="isInRain",at=@At("RETURN"),cancellable=true)
    private void createrealtrain$checkShelter(CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValue()) return;
        var entity = (Entity)(Object)this;
        var head = entity.position().with(Direction.Axis.Y,entity.getBoundingBox().maxY);
        // Gameplay samples a single point. The renderer separately samples the full area of precipitation.
        if (E235Roof.near(entity.level(),head,0,1).heightAt(head.x,head.z) > head.y) result.setReturnValue(false);
    }
}
