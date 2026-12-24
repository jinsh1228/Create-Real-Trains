package net.createrealtrain.mixin;

import com.simibubi.create.content.trains.entity.CarriageContraption;
import net.createrealtrain.E235Layout;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CarriageContraption.class, remap = false)
abstract class E235GangwayFloorMixin {
    @Inject(method = "readNBT", at = @At("RETURN"))
    private void createrealtrain$updateFloorAtCoupledEnds(Level level, CompoundTag tag, boolean spawn, CallbackInfo ci) {
        E235Layout.updateSavedDeck((CarriageContraption)(Object)this);
    }
}
