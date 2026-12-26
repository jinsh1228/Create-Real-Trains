package net.createrealtrain.mixin;

import com.simibubi.create.content.trains.entity.Train;
import net.createrealtrain.E235Recovery;
import net.createrealtrain.E235Interaction;
import net.createrealtrain.E235Formation;
import net.createrealtrain.E235Power;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Train.class, remap = false)
abstract class E235TrainMixin {
    @Unique private double createrealtrain$previousTrackSpeed = Double.NaN;
    @Unique private double createrealtrain$beforeStationAlarm;

    @Inject(method = "tick", at = @At("HEAD"), order = 800)
    private void createrealtrain$checkPlatform(Level level, CallbackInfo ci) {
        if (level.isClientSide) return;
        Train train = (Train)(Object)this;
        createrealtrain$beforeStationAlarm = train.speed;
        net.createrealtrain.platform.PlatformBrake.survey(train);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void createrealtrain$updateAuxiliary(Level level, CallbackInfo ci) {
        Train train = (Train)(Object)this;
        net.createrealtrain.platform.StationPassengerDoors.tick(train, level);
        net.createrealtrain.E235Auxiliary.tick(train,level);
        if (Double.isNaN(createrealtrain$previousTrackSpeed)) createrealtrain$previousTrackSpeed = train.speed;
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/entity/Train;tickPassiveSlowdown()V"))
    private void createrealtrain$secureDoorsBeforeTraction(Level level, CallbackInfo ci) {
        Train train = (Train)(Object)this;
        if (net.createrealtrain.E235Variant.rapid(train))
            train.speed=net.createrealtrain.E235Variant.cap(train,train.speed,createrealtrain$previousTrackSpeed);
        if (net.createrealtrain.N700S.batteryRunning(train)) {
            train.speed = net.createrealtrain.N700S.batteryCap(train.speed);
        } else if (E235Formation.isStock(train) && !E235Power.energized(train) && !net.createrealtrain.E235Variant.running(train)) {
            double allowed = Math.signum(train.speed) == Math.signum(createrealtrain$previousTrackSpeed)
                ? Math.abs(createrealtrain$previousTrackSpeed) : 0;
            train.speed = Math.copySign(Math.min(Math.abs(train.speed),allowed),train.speed);
        }
        if (net.createrealtrain.E5Coupling.jRescue(train)) {
            double limit = net.createrealtrain.E5Coupling.J_RESCUE_KMH / 72d;
            train.speed = Math.clamp(train.speed, -limit, limit);
        }
        E235Interaction.guardDeparture(train,level.getGameTime());
        net.createrealtrain.E235Clearance.guard(train,level);
        if (!level.isClientSide)
            net.createrealtrain.platform.PlatformBrake.apply(train,createrealtrain$beforeStationAlarm);
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void createrealtrain$rememberTrackSpeed(Level level, CallbackInfo ci) {
        createrealtrain$previousTrackSpeed = ((Train)(Object)this).speed;
    }

    @Inject(method = "disassemble", at = @At("HEAD"), cancellable = true)
    private void createrealtrain$packCar(Direction direction, BlockPos track, CallbackInfoReturnable<Boolean> result) {
        Train train = (Train)(Object)this;
        if (E235Formation.isStock(train)) result.setReturnValue(E235Recovery.stationPack(train, track.above(2)));
    }
}

