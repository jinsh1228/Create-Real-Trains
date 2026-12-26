package net.createrealtrain.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.OrientedContraptionEntity;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import net.createrealtrain.E235Layout;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = AbstractContraptionEntity.class, remap = false)
abstract class E235PassengerMixin {
    @ModifyExpressionValue(method = "removePassenger", at = @At(value = "INVOKE",
        target = "Lcom/simibubi/create/content/contraptions/AbstractContraptionEntity;getPassengerPosition(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 createrealtrain$standBesideDriverSeat(Vec3 seatPosition, Entity passenger) {
        if (!(passenger instanceof Player)) return seatPosition;
        var car = (AbstractContraptionEntity)(Object)this;
        var c = car.getContraption();
        if (c == null) return seatPosition;
        var exit = E235Layout.driverSeatExit(c, c.getSeatOf(passenger.getUUID()));
        return exit == null ? seatPosition : car.toGlobalVector(exit, 1);
    }

    @Inject(method = "getPassengerPosition", at = @At("HEAD"), cancellable = true)
    private void createrealtrain$alignCushion(Entity passenger, float partialTicks, CallbackInfoReturnable<Vec3> result) {
        AbstractContraptionEntity car = (AbstractContraptionEntity)(Object)this;
        var contraption = car.getContraption();
        if (contraption == null) return;
        var rider = passenger.getUUID();
        Vec3 cushion = E235Layout.seatCushion(contraption, contraption.getSeatOf(rider));
        if (cushion == null) return;
        if (passenger instanceof OrientedContraptionEntity && contraption.getBearingPosOf(rider) != null) return;

        if (car instanceof com.simibubi.create.content.trains.entity.CarriageContraptionEntity vehicle
            && net.createrealtrain.E5.number(contraption) == 10) {
            int seat = contraption.getSeatOf(rider).getY() - 9;
            cushion = cushion.add(0, 0, .23 * E235Layout.COMPACT_SCALE * net.createrealtrain.E5Seats.recline(vehicle, seat, partialTicks));
        }

        if (car instanceof com.simibubi.create.content.trains.entity.CarriageContraptionEntity vehicle
                && net.createrealtrain.N700S.number(contraption) != 0) {
            int index = contraption.getSeatOf(rider).getY() - 9;
            int number = net.createrealtrain.N700S.number(contraption);
            double travel = E235Layout.COMPACT_SCALE * net.createrealtrain.N700SSeats.recline(vehicle,index,partialTicks);
            boolean green = net.createrealtrain.N700S.green(number);
            cushion = cushion.add(0, -(green ? .095 : .037)*travel, green ? .063*travel : 0);
        }

        // Virtual E235 seat keys have no block. Resolve them before block-based seat hooks run.
        double height = passenger.getBoundingBox().getYsize();
        double seatOffset = height - passenger.getVehicleAttachmentPoint(car).y
            + .125 - SeatEntity.getCustomEntitySeatOffset(passenger);
        Vec3 local = cushion.add(0, seatOffset - .5, 0);
        result.setReturnValue(car.toGlobalVector(local, partialTicks).add(0, .5 - height, 0));
    }
}

