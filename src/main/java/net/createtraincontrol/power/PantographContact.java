package net.createtraincontrol.power;

import net.minecraft.world.phys.Vec3;

/** Intersection of a lower contact wire with the raised collector strip, in world space. */
public final class PantographContact {
    public static final double MIN_HEIGHT = .40, MAX_HEIGHT = 64, REACH = .84;
    private static final double EPS = 1e-6;

    private PantographContact() {}

    /** Up and forward are the unit vectors of the mounted block. A sideways, parallel wire
     * cannot be swept by the strip. The first admissible hit from the base wins. */
    public static Vec3 hit(Vec3 base, Vec3 up, Vec3 forward, Vec3 from, Vec3 to) {
        Vec3 span = to.subtract(from);
        double run = span.dot(forward);
        if (Math.abs(run) < EPS) return null;
        double t = base.subtract(from).dot(forward) / run;
        if (t < -EPS || t > 1 + EPS) return null;
        Vec3 point = from.add(span.scale(Math.clamp(t, 0, 1)));
        Vec3 delta = point.subtract(base);
        double height = delta.dot(up);
        if (height < MIN_HEIGHT - EPS || height > MAX_HEIGHT + EPS
                || Math.abs(delta.dot(forward.cross(up))) > REACH + EPS) return null;
        return point;
    }
}
