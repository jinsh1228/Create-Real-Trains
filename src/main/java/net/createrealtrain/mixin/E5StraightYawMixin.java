package net.createrealtrain.mixin;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.client.Minecraft;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import net.createrealtrain.E5;
import net.createrealtrain.Shinkansen;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Reject a transient inversion of the two client wheel anchors on straight track. */
@Mixin(value = CarriageContraptionEntity.class, remap = false)
abstract class E5StraightYawMixin {
    @Unique private static int crt$yawSamples;


    @Inject(method = "tickContraption", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/trains/entity/Carriage$DimensionalCarriageEntity;alignEntity(Lcom/simibubi/create/content/trains/entity/CarriageContraptionEntity;)V",
            shift = At.Shift.AFTER))
    private void crt$straightHeading(CallbackInfo ci) {
        var car = (CarriageContraptionEntity)(Object)this;
        if (!car.level().isClientSide || car.firstPositionUpdate || !car.validForRender || car.tickCount < 8
                || Math.abs(Mth.wrapDegrees(car.yaw - car.prevYaw)) < 179.9f
                || Math.abs(car.pitch) > .01f || Math.abs(car.prevPitch) > .01f
                || car.getContraption() == null || Shinkansen.number(car.getContraption()) == 0) return;
        var member = car.getCarriage();
        if (member == null || !member.isOnTwoBogeys() || member.train == null
                || member.train.graph == null || member.train.derailed) return;
        var dim = member.getDimensional(car.level());
        if (dim.pivot != null) return;
        var first = member.leadingBogey();
        var last = member.trailingBogey();
        if (first.getDimension() != car.level().dimension() || last.getDimension() != car.level().dimension()) return;

        // Rotation in alignEntity is atan2(front.z - back.z, front.x - back.x) + 180°.
        // Check all four tracks, not just the apparent direction of movement:
        // braking, driving backwards and looking over a shoulder must remain free.
        double yaw = Math.toRadians(car.prevYaw - 180);
        Vec3 axis = new Vec3(Math.cos(yaw), 0, Math.sin(yaw));
        if (!crt$parallel(first.leading(), axis) || !crt$parallel(first.trailing(), axis)
                || !crt$parallel(last.leading(), axis) || !crt$parallel(last.trailing(), axis)) return;
        Vec3 step = car.position().subtract(car.xo, car.yo, car.zo);
        if (step.lengthSqr() > 88 * 88 || step.cross(axis).lengthSqr() > .04) return;
        // The two rotation anchors must actually have exchanged order. Keep the
        // previous heading before Create applies the yaw delta to seated players.
        var a = dim.rotationAnchors.getFirst();
        var b = dim.rotationAnchors.getSecond();
        if (a == null || b == null || a.subtract(b).dot(axis) >= 0) return;
        var rider = Minecraft.getInstance().player;
        if (crt$yawSamples < 10 && System.getProperty("createtraincontrol.docShots") != null
                && rider != null && rider.getVehicle() == car) {
            crt$yawSamples++;
            LogUtils.getLogger().info("E5 straight yaw #{} car={} tick={} yaw={} -> {} span={}m signed={}m expected={}m step={}m front={} rear={}",
                    crt$yawSamples, Shinkansen.number(car.getContraption()), car.tickCount, car.prevYaw, car.yaw,
                    a.distanceTo(b), a.subtract(b).dot(axis), member.bogeySpacing, step.dot(axis), a, b);
        }
        car.yaw = car.prevYaw;
    }

    @Unique
    private static boolean crt$parallel(TravellingPoint wheel, Vec3 axis) {
        var edge = wheel.edge;
        return edge != null && !edge.isInterDimensional() && !edge.isTurn()
                && Math.abs(edge.getDirection(true).dot(axis)) > .999995;
    }
}
