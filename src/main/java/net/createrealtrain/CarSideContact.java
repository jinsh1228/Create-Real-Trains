package net.createrealtrain;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Signed contact side for an outside body. The centre must remain outside the cabin. */
final class CarSideContact {
    private CarSideContact() {}

    static int side(E235Clearance.Frame car,AABB box) {
        var local=box.getCenter().subtract(car.center());
        double x=local.dot(car.right()), y=local.dot(car.up()), z=local.dot(car.forward());
        double width=car.horizontal();
        if (Math.abs(z)-extent(box,car.forward())>17.16*width || Math.abs(x)<2.53*width
                || Math.abs(x)-extent(box,car.right())>2.60*width+.0001) return 0;
        double height=extent(box,car.up());
        if (y+height<=1.58*car.vertical() || y-height>=5.82*car.vertical()) return 0;
        return x>0 ? 1 : -1;
    }

    // The wall, a closed passenger door, and an open doorway have different profiles.
    // Look at the actual occupied cells only after the cheap outer shell check.
    static boolean touches(CarriageContraptionEntity car,E235Clearance.Frame frame,AABB body) {
        var c=car.getContraption();
        if (c==null) return false;
        var p=car.toLocalVector(body.getCenter(),1);
        var center=E235Layout.center(c);
        var box=new AABB(p,p).inflate(extent(body,frame.right())+.0001,extent(body,frame.up()),extent(body,frame.forward()));
        var shell=new AABB(center,center).inflate(2.61*frame.horizontal(),0,17.16*frame.horizontal())
            .move(0,1.58*frame.vertical(),0).expandTowards(0,4.24*frame.vertical(),0);
        if (!box.intersects(shell)) return false;
        var area=box.intersect(shell);
        for (var cell:BlockPos.betweenClosed(BlockPos.containing(area.minX,area.minY,area.minZ),
                BlockPos.containing(area.maxX,area.maxY,area.maxZ))) {
            var info=c.getBlocks().get(cell);
            if (info==null) continue;
            var shape=info.state().getCollisionShape(c.getContraptionWorld(),cell);
            for (var part:shape.toAabbs()) if (part.move(cell).intersects(area)) return true;
        }
        return false;
    }

    private static double extent(AABB box,Vec3 axis) {
        return .5*(Math.abs(axis.x)*box.getXsize()+Math.abs(axis.y)*box.getYsize()+Math.abs(axis.z)*box.getZsize());
    }
}
