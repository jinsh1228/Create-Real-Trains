package net.createrealtrain;

import com.simibubi.create.content.contraptions.ContraptionHandler;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** Ray tests use the same live collision shapes as the floors, glass and moving doors. */
@EventBusSubscriber(modid="create_real_trains")
public final class E235Shell {
    public record Hit(Vec3 position, Vec3 normal, double travel) {}

    private E235Shell() {}

    @SubscribeEvent
    public static void blockMeleeThroughCar(LivingIncomingDamageEvent event) {
        var source = event.getSource();
        if (!(source.getDirectEntity() instanceof Mob mob) || !source.is(DamageTypes.MOB_ATTACK)) return;
        if (firstHit(mob.level(),mob.getEyePosition(),event.getEntity().getBoundingBox().getCenter()) != null)
            event.setCanceled(true);
    }

    public static Hit firstHit(Level level, Vec3 from, Vec3 to) {
        return trace(level,from,to,false);
    }

    public static Hit movingHit(Level level, Vec3 from, Vec3 to) {
        return trace(level,from,to,true);
    }

    private static Hit trace(Level level,Vec3 from,Vec3 to,boolean moving) {
        if (!moving && from.distanceToSqr(to) < 1e-8) return null;
        Hit nearest = null;
        var swept = new AABB(from,to).inflate(.03);
        // A short ray at the far end of a car can lie an entire entity section away from its anchor.
        // Create's per-level registry includes the whole carriage wherever the ray crosses it.
        for (var reference : ContraptionHandler.loadedContraptions.get(level).values()) {
            if (!(reference.get() instanceof CarriageContraptionEntity car) || !car.isAlive()
                    || !E235Layout.isCar(car.getContraption())) continue;
            var area = car.getBoundingBox();
            var prior = moving ? car.getPrevAnchorVec().subtract(car.getAnchorVec()) : Vec3.ZERO;
            if (!swept.intersects(area.expandTowards(prior))) continue;
            var start = car.toLocalVector(from,1);
            var end = car.toLocalVector(to,1);
            nearest = traceCar(car,start,end,nearest);
            if (moving && (prior.lengthSqr() > 1e-8 || car.getYRot() != car.yRotO || car.getXRot() != car.xRotO)) {
                // Trace in the carriage frame from its preceding pose. Otherwise a thin wall can pass
                // the projectile entirely between its two world-space samples.
                nearest = traceCar(car,car.toLocalVector(from,0,true),end,nearest);
            }
        }
        return nearest;
    }

    private static Hit traceCar(CarriageContraptionEntity car,Vec3 start,Vec3 end,Hit nearest) {
        var delta = end.subtract(start);
        if (delta.lengthSqr() < 1e-8) return nearest;
        var body = car.getContraption();
        var ray = new AABB(start,end).inflate(.001);
        var bounds = body.bounds.inflate(.01);
        if (!ray.intersects(bounds)) return nearest;
        var cells = ray.intersect(bounds);
        double best = nearest == null ? Double.POSITIVE_INFINITY : nearest.travel();
        for (BlockPos at : BlockPos.betweenClosed(BlockPos.containing(cells.minX,cells.minY,cells.minZ),
                BlockPos.containing(cells.maxX,cells.maxY,cells.maxZ))) {
            var surface = body.getBlocks().get(at);
            if (surface == null || !(surface.state().getBlock() instanceof E235CellBlock
                    || surface.state().getBlock() instanceof E235ControlsBlock) || body.isHiddenInPortal(at)) continue;
            var hit = surface.state().getCollisionShape(body.getContraptionWorld(),at).clip(start,end,at);
            if (hit == null) continue;
            double travel = hit.getLocation().subtract(start).dot(delta)/delta.lengthSqr();
            if (travel >= best) continue;
            best = travel;
            nearest = new Hit(car.toGlobalVector(hit.getLocation(),1),
                car.applyRotation(Vec3.atLowerCornerOf(hit.getDirection().getNormal()),1),travel);
        }
        return nearest;
    }
}
