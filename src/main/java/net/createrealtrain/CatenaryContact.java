package net.createrealtrain;

import net.minecraft.world.phys.Vec3;

/** Lower contact wire against the two carbon strips, all dimensions in unscaled vehicle space. */
public final class CatenaryContact {
    public static final float DOWN = 6.98f;
    // Free raised position in a gap. This is not a limit on wire height.
    public static final float FREE = 9.65f;
    public static final double HEAD = 11.0;
    public static final double STRIP = .127;
    private CatenaryContact() {}

    /** Return the first physical contact when raising, or infinity for an unrelated span. */
    public static double intersect(Vec3 a, Vec3 b) {
        double t = fraction(a,b);
        return Double.isNaN(t) ? Double.POSITIVE_INFINITY : a.y + t*(b.y-a.y);
    }

    static double fraction(Vec3 a, Vec3 b) {
        double dz = b.z-a.z;
        if (Math.abs(dz) < 1e-6) return Double.NaN;
        double hit = Double.NaN;
        // Also sample the centre for a short gap at a support where two spans meet.
        double height = Double.POSITIVE_INFINITY;
        for (int i=-1; i<=1; i++) {
            double t = (HEAD + i*STRIP - a.z)/dz;
            if (t < 0 || t > 1) continue;
            double x = a.x + t*(b.x-a.x);
            double y = a.y + t*(b.y-a.y);
            if (Math.abs(x) <= .84 && y >= DOWN && y < height) {
                height = y;
                hit = t;
            }
        }
        return hit;
    }

    /** Keep the original fixed-length linkage through the ordinary stroke. Above it,
     * extend the shafts vertically while retaining a bent knee and a level head. */
    public static Vec3 elbow(Vec3 base, Vec3 wrist) {
        double dz=wrist.z-base.z, rise=wrist.y-base.y;
        double dy=Math.min(rise,4.5), distance2=dy*dy+dz*dz;
        double lower=2.76, upper=2.14;
        double k=(lower*lower-upper*upper+distance2)/(2*distance2);
        double h=Math.sqrt(Math.max(0,lower*lower/distance2-k*k));
        return base.add(0,k*dy-h*dz+(rise-dy)*k,k*dz+h*dy);
    }
}
