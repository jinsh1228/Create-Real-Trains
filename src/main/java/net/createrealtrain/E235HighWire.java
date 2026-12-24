package net.createrealtrain;

import com.george_vi.electroenergetics.content.railway_electrification.pantograph.TrainPantographEntry;
import com.george_vi.electroenergetics.simulation.infrastructure.ConnectionEntry;
import com.george_vi.electroenergetics.simulation.infrastructure.WireSimulationState;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Follow the narrow path swept by the PS33H strips. Increasing CEE's type.reach alone
 * would also widen its longitudinal tolerance and move its search away from normal wires. */
public final class E235HighWire {
    public record Hit(ConnectionEntry span, Vec3 point) {}
    private static final double SCALE = E235Layout.COMPACT_SCALE;
    private E235HighWire() {}

    public static Hit above(WireSimulationState grid, int ceiling, TrainPantographEntry pan,
                            Vec3 centre, Vec3 direction) {
        Vec3 along = direction.normalize();
        Vec3 side = new Vec3(along.z,0,-along.x).normalize();
        Vec3 up = along.cross(side);
        if (up.y < .5) return null;
        double half = pan.type.reach * .5;
        double railToCentre = pan.rotatedPos.getY() + pan.type.topOffset + half + 1 - E235Layout.RAIL_HEAD;
        Vec3 origin = centre.subtract(up.scale(railToCentre));
        double nearest = Double.POSITIVE_INFINITY;
        Hit hit = null;
        // CEE has a sparse 16-block section index. Read only sections touching the
        // stroke, without loading chunks or iterating through the world's wires.
        double bottom = centre.y-half-1;
        for (int sy=section(bottom); sy*16 < ceiling; sy++) {
            double low = Math.max(bottom,sy*16.);
            if (hit != null && low > hit.point.y+1) break;
            Vec3 a = centre.add(up.scale((low-centre.y)/up.y));
            Vec3 b = centre.add(up.scale(((sy+1)*16.-centre.y)/up.y));
            int x0=section(Math.min(a.x,b.x)-1.5), x1=section(Math.max(a.x,b.x)+1.5);
            int z0=section(Math.min(a.z,b.z)-1.5), z1=section(Math.max(a.z,b.z)+1.5);
            for (int x=x0;x<=x1;x++) for (int z=z0;z<=z1;z++) {
                var wires=grid.getConnectionsInSection(SectionPos.asLong(x,sy,z));
                if (wires.isEmpty()) continue;
                for (ConnectionEntry wire : wires.values()) {
                    if (!wire.isCatenary) continue;
                    Vec3 start=local(wire.pos1.subtract(origin),side,up,along);
                    Vec3 end=local(wire.pos2.subtract(origin),side,up,along);
                    double t=CatenaryContact.fraction(start,end);
                    if (Double.isNaN(t)) continue;
                    double rise=(start.y+t*(end.y-start.y))*SCALE-railToCentre;
                    if (rise < half-1e-5) return null; // leave normal pickup to CEE
                    if (rise < nearest) {
                        nearest=rise;
                        hit=new Hit(wire,wire.pos1.lerp(wire.pos2,t));
                    }
                }
            }
        }
        return hit;
    }

    private static int section(double coord) { return Mth.floor(coord) >> 4; }

    private static Vec3 local(Vec3 v, Vec3 side, Vec3 up, Vec3 along) {
        return new Vec3(v.dot(side)/SCALE,v.dot(up)/SCALE,CatenaryContact.HEAD+v.dot(along)/SCALE);
    }
}
