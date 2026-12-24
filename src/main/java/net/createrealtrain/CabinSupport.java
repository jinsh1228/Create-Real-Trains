package net.createrealtrain;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Moving deck, footboard and seat clicks, in the same local frame as the rolling stock. */
final class CabinSupport {
    private CabinSupport() {}

    static double floor(double x,double z,boolean cab,boolean seibu) {
        if (cab && (seibu ? x>=-2.20 && x<=-.73 && z>=-17.04 && z<=-14.98
                         : x>=-2.39 && x<=.19 && z>=-17.12 && z<=-14.73)) return seibu ? 2.26 : 2.28;
        return 2;
    }

    static Vec3 anchor(E235Layout plan, Vec3 cushion, boolean driver,boolean seibu) {
        double floor=plan.origin.y + (driver ? (seibu ? 2.26 : 2.28) : 2)*plan.scaleY;
        double clearance=floor+Player.DEFAULT_VEHICLE_ATTACHMENT.y-cushion.y;
        return clearance>0 ? cushion.add(0,clearance,0) : cushion;
    }

    static void support(CarriageContraptionEntity car,Player player) {
        var c=car.getContraption();
        if (!E235Layout.isCar(c) || player.getDeltaMovement().y>0) return;
        var point=car.toLocalVector(player.position(),1);
        var delta=point.subtract(E235Layout.center(c));
        double scale=E235Layout.horizontalScale(c), height=E235Layout.heightScale(c);
        double x=delta.x/scale,z=delta.z/scale;
        if (Math.abs(x)>2.38 || Math.abs(z)>17.1 || delta.y<1.48*height) return;
        double lift=floor(x,z,!E235Layout.isCoach(c),Seibu2071.number(c)!=0)*height-delta.y;
        // Only repair a missed contact inside the cabin. Never follow the car up
        // from the track bed, snap a jump down, or apply the horizontal step twice.
        if (lift<=.0001 || lift>.52*height) return;
        var corrected=car.toGlobalVector(point.add(0,lift,0),1);
        if (corrected.y<=player.getY() || corrected.distanceToSqr(player.position())>.30) return;
        player.setPos(corrected);
        player.setDeltaMovement(player.getDeltaMovement().multiply(1,0,1));
        player.setOnGround(true);
        player.fallDistance=0;
        car.registerColliding(player);
    }

    static BlockHitResult seatHit(E235Layout plan,int shift,BlockPos cell,VoxelShape shape,
                                  Vec3 start,Vec3 end,double blocksPerTick) {
        // The interaction packet contains a train-local cell, but the server sees a
        // later car transform. Re-check only the cushion inside the requested cell.
        var origin=start.subtract(plan.origin).add(0,0,-shift);
        if (!Double.isFinite(blocksPerTick) || blocksPerTick<.025 || Math.abs(origin.x)>2.46*plan.scaleXZ
                || origin.y<2*plan.scaleY || origin.y>5.8*plan.scaleY) return null;
        var local=new AABB(cell).move(0,0,-shift);
        double travel=Math.min(2.4,blocksPerTick);
        for (int step=1;step<=4;step++) {
            for (int sign=-1;sign<=1;sign+=2) {
                double dz=sign*step*.5*travel;
                if (Math.abs(origin.z+dz)>17.2*plan.scaleXZ) continue;
                var hit=shape.clip(start.add(0,0,dz),end.add(0,0,dz),cell);
                if (hit==null || hit.getLocation().distanceToSqr(start)>start.distanceToSqr(end)) continue;
                var point=hit.getLocation().add(0,0,-shift);
                for (var seat:plan.seats) {
                    if (seat.click().intersects(local) && seat.click().inflate(.01).contains(point)) return hit;
                }
            }
        }
        return null;
    }
}
