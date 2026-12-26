package net.createrealtrain.mixin;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E5Riding;
import net.createrealtrain.client.E5RiderView;
import net.createrealtrain.client.E5Shots;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class E5DriverCameraMixin {
    @Shadow protected abstract void setPosition(Vec3 p);
    @Shadow public abstract Vec3 getPosition();

    @Inject(method = "setup", at = @At("TAIL"))
    private void crt$driverSeat(BlockGetter level, Entity viewer, boolean detached, boolean mirrored,
                                float partial, CallbackInfo ci) {
        if (detached || !(viewer instanceof Player player) || player != Minecraft.getInstance().player
                || !(viewer.getVehicle() instanceof CarriageContraptionEntity car)
                || car.firstPositionUpdate || !car.validForRender || car.isRemoved()) return;
        Vec3 feet = E5RiderView.feet(car, player, partial);
        if (feet == null) return;
        Vec3 target = feet.add(0, player.getEyeHeight(), 0);
        double error = getPosition().distanceToSqr(target);
        if (!Double.isFinite(error)) return;
        setPosition(target);
        if (E5Riding.driver(car, player)) E5Shots.camera(error, getPosition().distanceToSqr(target), car, partial);
    }
}
