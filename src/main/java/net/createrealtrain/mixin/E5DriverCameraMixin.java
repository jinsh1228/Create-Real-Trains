package net.createrealtrain.mixin;

import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E5;
import net.createrealtrain.client.E5Shots;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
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
        if (detached || viewer != Minecraft.getInstance().player
                || !(viewer.getVehicle() instanceof CarriageContraptionEntity car)
                || car.firstPositionUpdate || !car.validForRender || car.isRemoved()) return;
        var c = car.getContraption();
        if (c == null || c.getSeats().isEmpty()) return;
        int number = E5.number(c);
        if ((number != 1 && number != 10) || !c.getSeats().getLast().equals(c.getSeatOf(viewer.getUUID()))) return;
        Vec3 seat = car.getPassengerPosition(viewer, partial);
        if (seat == null) return;
        Vec3 actual = getPosition();
        double eye = actual.y - Mth.lerp(partial, viewer.yo, viewer.getY());
        // Create rotates the seat at partial tick but translates it by the
        // CURRENT anchor. The renderer translates by the interpolated anchor.
        double back = 1.0 - partial;
        Vec3 target = seat.add((car.xOld - car.getX()) * back, (car.yOld - car.getY()) * back,
                        (car.zOld - car.getZ()) * back)
                .add(0, eye - .125 + SeatEntity.getCustomEntitySeatOffset(viewer), 0);
        double error = actual.distanceToSqr(target);
        if (error > .0001 && error < 144) setPosition(target);
        E5Shots.camera(error, getPosition().distanceToSqr(target), car, partial);
    }
}
