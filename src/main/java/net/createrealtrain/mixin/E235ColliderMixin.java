package net.createrealtrain.mixin;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.ContraptionCollider;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.DeckJump;
import net.createrealtrain.E235Layout;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=ContraptionCollider.class,remap=false)
abstract class E235ColliderMixin {
    @Shadow static Vec3 collide(Vec3 motion,Entity entity) { throw new AssertionError(); }

    @Inject(method="collideEntities",at=@At("HEAD"))
    private static void createrealtrain$leadingFace(AbstractContraptionEntity vehicle,CallbackInfo ci) {
        if (vehicle instanceof CarriageContraptionEntity car)
            net.createrealtrain.TrainImpact.beforeCollisions(car);
    }

    @Inject(method="collideEntities",at=@At("RETURN"))
    private static void createrealtrain$carry(AbstractContraptionEntity vehicle,CallbackInfo ci) {
        if (vehicle instanceof CarriageContraptionEntity car) DeckJump.carry(car,E235ColliderMixin::collide);
    }

    @Inject(method="handleDamageFromTrain",at=@At("HEAD"),cancellable=true)
    private static void createrealtrain$body(Level level,AbstractContraptionEntity vehicle,Vec3 motion,
            Entity victim,Vec3 velocity,@Coerce Object side,CallbackInfoReturnable<Vec3> result) {
        if (!(vehicle instanceof CarriageContraptionEntity) || !(victim instanceof LivingEntity)) return;
        var c=vehicle.getContraption();
        if (c==null || !E235Layout.isCar(c)) return;
        // The server owns frontal hits. Never send a second hit from the local
        // player, or count an airborne passenger's landing against a partition.
        var p=vehicle.toLocalVector(victim.position(),1).subtract(E235Layout.center(c));
        double s=E235Layout.horizontalScale(c);
        if (Math.abs(p.z)>16*s || Math.abs(p.x)<2.5*s && p.y>1.75*E235Layout.heightScale(c))
            result.setReturnValue(velocity);
    }
}
