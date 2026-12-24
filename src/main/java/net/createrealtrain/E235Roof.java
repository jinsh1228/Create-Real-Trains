package net.createrealtrain;

import com.simibubi.create.content.contraptions.ContraptionHandler;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The roof is part of a moving entity, so it casts a rain shadow without changing terrain heightmaps. */
public final class E235Roof {
    static final double[] WIDTHS = {0, .88, 1.69, 2.14, 2.40, 2.55, 2.607};
    static final double[] HEIGHTS = {6.42, 6.408, 6.37, 6.30, 6.19, 6.045, 5.90};
    static final double END = 17.24;
    private static final Roof EMPTY = new Roof(List.of());

    public static Roof near(Level level, Vec3 centre, double radius, float partialTick) {
        var panels = new ArrayList<Panel>();
        var area = new AABB(centre,centre).inflate(radius + 1);
        for (var reference : ContraptionHandler.loadedContraptions.get(level).values()) {
            if (!(reference.get() instanceof CarriageContraptionEntity car) || !car.isAlive()
                    || !car.getBoundingBox().intersects(area) || !E235Layout.isCar(car.getContraption())) continue;
            var body = car.getContraption();
            if (Seibu2071.number(body) != 0) {
                panel(car,partialTick,panels,-2.50,6.12,2.50,6.12);
                continue;
            }
            for (int i=1;i<WIDTHS.length;i++) {
                panel(car,partialTick,panels,WIDTHS[i-1],HEIGHTS[i-1],WIDTHS[i],HEIGHTS[i]);
                panel(car,partialTick,panels,-WIDTHS[i],HEIGHTS[i],-WIDTHS[i-1],HEIGHTS[i-1]);
            }
            bridge(car,partialTick,panels);
        }
        return panels.isEmpty() ? EMPTY : new Roof(panels);
    }

    public static final class Roof {
        private final List<Panel> panels;

        private Roof(List<Panel> panels) { this.panels = panels; }

        public boolean isEmpty() { return panels.isEmpty(); }

        public double heightAt(double x, double z) {
            double y = Double.NEGATIVE_INFINITY;
            for (var panel : panels) y = Math.max(y,panel.heightAt(x,z));
            return y;
        }

        public double heightAlong(double x,double z,double dx,double dz) {
            double y = Double.NEGATIVE_INFINITY;
            for (var panel : panels) y = Math.max(y,panel.heightAlong(x,z,dx,dz));
            return y;
        }
    }

    private static void panel(CarriageContraptionEntity car,float tick,List<Panel> panels,
            double left,double leftY,double right,double rightY) {
        var a = point(car,tick,left,leftY,-END);
        var b = point(car,tick,right,rightY,-END);
        var c = point(car,tick,left,leftY,END);
        panels.add(new Panel(a,b,c,false));
    }

    private static void bridge(CarriageContraptionEntity car,float tick,List<Panel> panels) {
        var carriage = car.getCarriage();
        if (carriage == null || carriage.train == null) return;
        var consist = carriage.train.carriages;
        int next = consist.indexOf(carriage)+1;
        if (next <= 0 || next >= consist.size()) return;
        var mate = consist.get(next).anyAvailableEntity();
        if (mate == null || mate.level() != car.level() || !E235Layout.isCar(mate.getContraption())) return;
        int end = E235Layout.isReversed(car.getContraption()) ? -1 : 1;
        int otherEnd = E235Layout.isReversed(mate.getContraption()) ? 1 : -1;
        if (end < 0 && !E235Layout.isCoach(car.getContraption())
                || otherEnd < 0 && !E235Layout.isCoach(mate.getContraption())) return;
        var a = point(car,tick,-.89,5.395,end*17.22);
        var b = point(car,tick,.89,5.395,end*17.22);
        var c = point(mate,tick,-.89,5.395,otherEnd*17.22);
        var d = point(mate,tick,.89,5.395,otherEnd*17.22);
        if (a.add(b).scale(.5).distanceToSqr(c.add(d).scale(.5)) > 25) return;
        if (b.subtract(a).dot(d.subtract(c)) < 0) {
            var swap = c;
            c = d;
            d = swap;
        }
        panels.add(new Panel(a,b,c,true));
        panels.add(new Panel(d,c,b,true));
    }

    private static Vec3 point(CarriageContraptionEntity car,float tick,double x,double y,double z) {
        return car.toGlobalVector(E235Layout.point(car.getContraption(),x,y,z),tick)
            .add(car.getPosition(tick).subtract(car.position()));
    }

    private record Panel(Vec3 origin,Vec3 across,Vec3 length,double inverse,boolean triangle) {
        Panel(Vec3 a,Vec3 b,Vec3 c,boolean triangle) {
            this(a,b.subtract(a),c.subtract(a),1/((b.x-a.x)*(c.z-a.z)-(c.x-a.x)*(b.z-a.z)),triangle);
        }

        double heightAt(double x,double z) {
            double dx = x-origin.x, dz = z-origin.z;
            double u = acrossAt(dx,dz), v = lengthAt(dx,dz);
            if (!Double.isFinite(u+v) || u < -1e-6 || u > 1.000001 || v < -1e-6 || v > 1.000001
                    || triangle && u+v > 1.000001) return Double.NEGATIVE_INFINITY;
            return origin.y+u*across.y+v*length.y;
        }

        double heightAlong(double x,double z,double dx,double dz) {
            if (!Double.isFinite(inverse+dx+dz)) return heightAt(x,z);
            double u = acrossAt(x-origin.x,z-origin.z), v = lengthAt(x-origin.x,z-origin.z);
            double du = acrossAt(dx,dz), dv = lengthAt(dx,dz);
            double near = Math.max(-1,Math.max(enter(u,du),enter(v,dv)));
            double far = Math.min(1,Math.min(leave(u,du),leave(v,dv)));
            if (triangle) {
                near = Math.max(near,enter(u+v,du+dv));
                far = Math.min(far,leave(u+v,du+dv));
            }
            if (near > far) return Double.NEGATIVE_INFINITY;
            double rise = du*across.y+dv*length.y;
            return origin.y+u*across.y+v*length.y+Math.max(near*rise,far*rise);
        }

        private double acrossAt(double x,double z) { return (x*length.z-z*length.x)*inverse; }
        private double lengthAt(double x,double z) { return (z*across.x-x*across.z)*inverse; }

        // Clip the billboard to a panel in its coordinates: 0 <= u,v <= 1, and u+v <= 1 for a triangle.
        // The centre of the billboard is t=0 and its ends are at t=-1 and t=1.
        private static double enter(double value,double delta) {
            if (Math.abs(delta)<1e-10) return value>=-1e-6 && value<=1.000001
                ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
            return ((delta>0 ? 0 : 1)-value)/delta;
        }

        private static double leave(double value,double delta) {
            return Math.abs(delta)<1e-10 ? Double.POSITIVE_INFINITY : ((delta>0 ? 1 : 0)-value)/delta;
        }
    }

    private E235Roof() {}
}
