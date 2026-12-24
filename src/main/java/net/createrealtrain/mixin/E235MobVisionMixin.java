package net.createrealtrain.mixin;

import net.createrealtrain.E235Shell;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class E235MobVisionMixin {
    @Inject(method="hasLineOfSight",at=@At("RETURN"),cancellable=true)
    private void createrealtrain$checkCarriageBetweenEyes(Entity target, CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValue() || !((Object)this instanceof Mob mob)) return;
        if (E235Shell.firstHit(mob.level(),mob.getEyePosition(),target.getEyePosition()) != null) result.setReturnValue(false);
    }
}
