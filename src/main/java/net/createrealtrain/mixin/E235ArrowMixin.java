package net.createrealtrain.mixin;

import net.createrealtrain.E235Shell;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractArrow.class)
abstract class E235ArrowMixin extends Projectile {
    @Shadow protected boolean inGround;
    @Shadow public abstract boolean isNoPhysics();

    E235ArrowMixin(EntityType<? extends Projectile> type, Level level) { super(type,level); }

    @Inject(method="tick",at=@At("HEAD"),cancellable=true)
    private void createrealtrain$reflectFromCarriage(CallbackInfo callback) {
        if (inGround || isNoPhysics() || level().isClientSide) return;
        var start = position();
        var velocity = getDeltaMovement();
        var hull = E235Shell.movingHit(level(),start,start.add(velocity));
        if (hull == null) return;
        var vanilla = ProjectileUtil.getHitResultOnMoveVector(this,this::canHitEntity);
        if (vanilla.getType() != HitResult.Type.MISS
                && start.distanceToSqr(vanilla.getLocation()) <= velocity.lengthSqr()*hull.travel()*hull.travel()) return;
        var normal = hull.normal();
        var reflected = velocity.subtract(normal.scale(2*velocity.dot(normal))).scale(.23);
        setPos(hull.position().add(normal.scale(.065)));
        setDeltaMovement(reflected);
        hurtMarked = true;
        callback.cancel();
    }

    @Inject(method="onHitEntity",at=@At("HEAD"),cancellable=true)
    private void createrealtrain$protectPassengerAtWindow(EntityHitResult result, CallbackInfo callback) {
        if (level().isClientSide || isNoPhysics()) return;
        // Vanilla selects targets using an inflated hitbox. A seated passenger's hitbox may
        // extend through glass before this tick's physical flight segment even reaches it.
        var victim = result.getEntity();
        var bounds = victim.getBoundingBox();
        double contactY = Math.clamp(position().y,bounds.minY,bounds.maxY);
        var inside = new Vec3(victim.getX(),contactY,victim.getZ());
        if (E235Shell.firstHit(level(),position(),inside) != null) {
            discard();
            callback.cancel();
        }
    }
}
