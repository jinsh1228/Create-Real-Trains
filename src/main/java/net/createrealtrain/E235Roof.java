package net.createrealtrain;

import com.simibubi.create.content.contraptions.ContraptionHandler;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The roof is part of a moving entity, so it casts a rain shadow without changing terrain heightmaps. */
public final class E235Roof {
    static final double[] WIDTHS = {0, .88, 1.69, 2.14, 2.40, 2.55, 2.607};
    static final double[] HEIGHTS = {6.42, 6.408, 6.37, 6.30, 6.19, 6.045, 5.90};
    static final double END = 17.24;
    private static final Roof EMPTY = new Roof(List.of());

    /** Display-only offsets are supplied by the client. Gameplay always uses the physical train. */
    public record Offset(Vec3 shift, float yaw) {
        public static final Offset NONE = new Offset(Vec3.ZERO, 0);
    }

    @FunctionalInterface
    public interface Display {
        /** Null while Create is still synchronizing a carriage that the renderer skips. */
        Offset e5(CarriageContraptionEntity car, float tick);
    }

    public static Roof near(Level level, Vec3 centre, double radius, float partialTick) {
        return near(level,centre,radius,partialTick,null);
    }

    public static Roof near(Level level, Vec3 centre, double radius, float partialTick, Display display) {
        // Include a neighbouring car's end even if its pivot is outside the weather columns.
        // The E5 renderer can additionally compensate up to one second of network skew.
        double reach = radius * Math.sqrt(3) + 36;
        double visibleReach = reach + (display == null ? 0 : E5.MAX_KMH / 3.6);
        Builder builder = null;
        for (var reference : ContraptionHandler.loadedContraptions.get(level).values()) {
            if (!(reference.get() instanceof CarriageContraptionEntity car) || !car.isAlive()) continue;
            double range = car.position().distanceToSqr(centre);
            if (range > visibleReach * visibleReach) continue;
            var body = car.getContraption();
            if (!E235Layout.isCar(body)) continue;
            int e5 = Shinkansen.number(body);
            if (e5 == 0 && range > reach * reach) continue;
            var frame = frame(car,partialTick,e5,display);
            if (frame == null || !frame.near(centre,radius,e5 != 0)) continue;
            if (builder == null) builder = new Builder(centre,radius + 1);
            if (Seibu2071.number(body) != 0) {
                builder.strip(frame,-2.50,6.12,2.50,6.12,-END,END);
                continue;
            }
            if (e5 == 0) builder.commuter(frame);
            else builder.shinkansen(frame,!Shinkansen.motor(e5),Shinkansen.n700(e5));
            bridge(car,partialTick,e5,display,frame,builder);
        }
        return builder == null ? EMPTY : builder.build();
    }

    private static Frame frame(CarriageContraptionEntity car, float tick, int e5, Display display) {
        var delta = e5 == 0 || display == null ? Offset.NONE : display.e5(car,tick);
        if (delta == null) return null;
        var body = car.getContraption();
        var centre = car.toGlobalVector(E235Layout.center(body),tick)
            .add(car.getPosition(tick).subtract(car.position())).add(delta.shift);
        double scale = E235Layout.horizontalScale(body);
        double c = Math.cos(delta.yaw) * scale, s = Math.sin(delta.yaw) * scale;
        return new Frame(centre,car.applyRotation(new Vec3(c,0,-s),tick),
            car.applyRotation(new Vec3(0,E235Layout.heightScale(body),0),tick),
            car.applyRotation(new Vec3(s,0,c),tick));
    }

    private static void bridge(CarriageContraptionEntity car,float tick,int e5,Display display,
                               Frame frame,Builder builder) {
        var carriage = car.getCarriage();
        if (carriage == null || carriage.train == null) return;
        var consist = carriage.train.carriages;
        int next = consist.indexOf(carriage)+1;
        if (next <= 0 || next >= consist.size()) return;
        var mate = consist.get(next).anyAvailableEntity();
        if (mate == null || !mate.isAlive() || mate.level() != car.level()
                || !E235Layout.isCar(mate.getContraption())) return;
        int otherE5 = Shinkansen.number(mate.getContraption());
        int end = E235Layout.isReversed(car.getContraption()) ? -1 : 1;
        int otherEnd = E235Layout.isReversed(mate.getContraption()) ? 1 : -1;
        if (end < 0 && !E235Layout.isCoach(car.getContraption())
                || otherEnd < 0 && !E235Layout.isCoach(mate.getContraption())) return;
        var other = frame(mate,tick,otherE5,display);
        if (other != null) builder.bridge(frame,end,e5 != 0,other,otherEnd,otherE5 != 0);
    }

    // Transform the three local axes once per car, not once per panel vertex.
    record Frame(Vec3 centre, Vec3 across, Vec3 up, Vec3 along) {
        Vec3 point(double x,double y,double z) {
            return centre.add(x*across.x+y*up.x+z*along.x,
                x*across.y+y*up.y+z*along.y,x*across.z+y*up.z+z*along.z);
        }

        boolean near(Vec3 observer, double radius, boolean e5) {
            double half = e5 ? 25.95 : END;
            var roof = point(0,5,0);
            // Allow for the full width, tapered nose and a short gap to the next carriage.
            return Math.abs(roof.x - observer.x) <= radius + 7 + half*Math.abs(along.x)
                && Math.abs(roof.z - observer.z) <= radius + 7 + half*Math.abs(along.z)
                && Math.abs(roof.y - observer.y) <= radius + 7 + half*Math.abs(along.y);
        }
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

    static final class Builder {
        // GangwayRenderer.OUTLINE, simplified to the exposed shoulders and crown.
        private static final double[] E5_WIDTHS = {0, 2, 2.55, 2.90, 3};
        private static final double[] E5_HEIGHTS = {6.48, 6.31, 6.05, 5.55, 5.38};
        // E523/E514 (z, half width, crown). In e5_stock.section() the shoulder stays put,
        // but the crown sweeps forward by up to 4.50. Sample both at the same *final* z.
        // Round up the interpolated envelope before converting to world-space block heights.
        private static final double[] J_HEIGHTS = {6.15, 6.05, 5.91, 5.69, 5.33};
        private static final double[][] J_NOSE = {
            {-25.94,.01,1.55}, {-25.85,.638,2.13}, {-25.56,1.435,2.57}, {-25.32,1.737,2.72},
            {-24.96,1.996,2.87}, {-24.44,2.205,3.01}, {-23.78,2.384,3.17}, {-22.94,2.524,3.35},
            {-21.69,2.681,3.56}, {-20.28,2.805,3.82}, {-19.25,2.861,4.23}, {-18.42,2.898,4.56},
            {-17.16,2.942,5.05}, {-16.55,2.962,5.29}, {-15.68,2.984,5.58}, {-14.69,2.996,5.70},
            {-13.41,3,5.79}, {-12.18,3,5.87}, {-10.6,3,6.15}
        };
        private static final double[][] NOSE = {
            {-24.60,.03,1.94}, {-24.35,1.31,2.74}, {-23.43,2.06,3.21}, {-22,2.17,3.52},
            {-20,2.24,3.73}, {-18,2.41,3.90}, {-16,2.76,3.99}, {-14.77,2.88,4.08},
            {-13.20,2.94,4.73}, {-11.90,2.97,5.25}, {-11.20,2.98,5.56}, {-10.80,2.99,5.66},
            {-10.40,2.99,5.71}, {-8.22,3,5.70}, {-6.69,3,5.85}, {-4.72,3,6.20}, {-2.10,3,6.50}
        };
        private final Vec3 centre;
        private final double radius;
        private final List<Panel> panels = new ArrayList<>();

        Builder() { this(Vec3.ZERO,Double.POSITIVE_INFINITY); }

        Builder(Vec3 centre,double radius) {
            this.centre = centre;
            this.radius = radius;
        }

        Roof build() { return panels.isEmpty() ? EMPTY : new Roof(panels); }

        private void add(Panel panel) {
            if (panel.minX <= centre.x+radius && panel.maxX >= centre.x-radius
                    && panel.minZ <= centre.z+radius && panel.maxZ >= centre.z-radius) panels.add(panel);
        }

        void commuter(Frame frame) {
            profile(frame,WIDTHS,HEIGHTS,-END,END);
        }

        void shinkansen(Frame frame, boolean cab) { shinkansen(frame,cab,false); }

        void shinkansen(Frame frame, boolean cab, boolean j) {
            // Overlap the top of the tapered cab slightly so that on a slope its projection
            // meets the curved shoulder even where the local heights differ.
            profile(frame,E5_WIDTHS,j ? J_HEIGHTS : E5_HEIGHTS,cab ? (j ? -11.7 : -2.60) : -21.8,21.8);
            if (!cab) return;
            // Use the top envelope at each station. With one billboard spanning a metre the
            // conservative edge also protects the windscreen when the car is on a gradient.
            Vec3 left = null, right = null;
            for (var row : j ? J_NOSE : NOSE) {
                var a = frame.point(-row[1],row[2],row[0]);
                var b = frame.point(row[1],row[2],row[0]);
                if (left != null) join(left,right,a,b);
                left = a;
                right = b;
            }
            // The headlamp housing above the glass projects beyond the swept shell.
            // Its central ridge rises from 5.628 at z=-11.437 to 5.728 at z=-9.78.
            if (!j) strip(frame,-1.09,5.75,1.09,5.75,-11.95,-9.76);
        }

        private void profile(Frame frame,double[] widths,double[] heights,double from,double to) {
            for (int i=1;i<widths.length;i++) {
                strip(frame,widths[i-1],heights[i-1],widths[i],heights[i],from,to);
                strip(frame,-widths[i],heights[i],-widths[i-1],heights[i-1],from,to);
            }
        }

        private void strip(Frame frame,double x1,double y1,double x2,double y2,double from,double to) {
            add(new Panel(frame.point(x1,y1,from),frame.point(x2,y2,from),frame.point(x1,y1,to),false));
        }

        void bridge(Frame frame,int end,boolean e5,Frame mate,int mateEnd,boolean otherE5) {
            // Match the sill separation check in GangwayRenderer. Never span a detached car.
            if (frame.point(0,2,end*(e5 ? 22 : 17.5))
                .distanceToSqr(mate.point(0,2,mateEnd*(otherE5 ? 22 : 17.5))) > 25) return;
            double z = end*(e5 ? 21.77 : 17.22), otherZ = mateEnd*(otherE5 ? 21.77 : 17.22);
            double flip = frame.across.dot(mate.across) < 0 ? -1 : 1;
            if (e5 && otherE5) {
                // The E5 has a full-width aerodynamic fairing around the narrow passage.
                for (int side=-1;side<=1;side+=2) {
                    Vec3 a = frame.point(0,E5_HEIGHTS[0],z), b = mate.point(0,E5_HEIGHTS[0],otherZ);
                    for (int i=1;i<E5_WIDTHS.length;i++) {
                        double x = side*E5_WIDTHS[i], y = E5_HEIGHTS[i];
                        var c = frame.point(x,y,z);
                        var d = mate.point(flip*x,y,otherZ);
                        join(a,c,b,d);
                        a = c;
                        b = d;
                    }
                }
            } else {
                join(frame.point(-.89,5.395,z),frame.point(.89,5.395,z),
                     mate.point(-.89*flip,5.395,otherZ),mate.point(.89*flip,5.395,otherZ));
            }
        }

        private void join(Vec3 a,Vec3 b,Vec3 c,Vec3 d) {
            add(new Panel(a,b,c,true));
            add(new Panel(d,c,b,true));
        }
    }

    private record Panel(Vec3 origin,Vec3 across,Vec3 length,double inverse,boolean triangle,
                         double minX,double maxX,double minZ,double maxZ) {
        Panel(Vec3 a,Vec3 b,Vec3 c,boolean triangle) {
            this(a,b.subtract(a),c.subtract(a),1/((b.x-a.x)*(c.z-a.z)-(c.x-a.x)*(b.z-a.z)),triangle,
                min(a.x,b.x,c.x,triangle),-min(-a.x,-b.x,-c.x,triangle),
                min(a.z,b.z,c.z,triangle),-min(-a.z,-b.z,-c.z,triangle));
        }

        private static double min(double a,double b,double c,boolean triangle) {
            return Math.min(Math.min(a,triangle ? a : b+c-a),Math.min(b,c))-1e-6;
        }

        double heightAt(double x,double z) {
            if (x < minX || x > maxX || z < minZ || z > maxZ) return Double.NEGATIVE_INFINITY;
            double dx = x-origin.x, dz = z-origin.z;
            double u = acrossAt(dx,dz), v = lengthAt(dx,dz);
            if (!Double.isFinite(u+v) || u < -1e-6 || u > 1.000001 || v < -1e-6 || v > 1.000001
                    || triangle && u+v > 1.000001) return Double.NEGATIVE_INFINITY;
            return origin.y+u*across.y+v*length.y;
        }

        double heightAlong(double x,double z,double dx,double dz) {
            // Reject most of the 21x21 vanilla weather columns before doing any clipping.
            if (x+Math.abs(dx) < minX || x-Math.abs(dx) > maxX || z+Math.abs(dz) < minZ
                    || z-Math.abs(dz) > maxZ) return Double.NEGATIVE_INFINITY;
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
