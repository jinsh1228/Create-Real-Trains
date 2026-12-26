package net.createtraincontrol.power;

import java.util.*;
import net.createtraincontrol.power.LineGrid.Contact;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Computed only when the grid changes. Each approach follows the actual rail samples.
 * The active wire is the low one. At the middle sample the two runs are level and
 * exchange roles without a diagonal splice between independent electrical circuits. */
final class AirOverlap {
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private AirOverlap() { }

    private record Step(Contact node, double distance, Vec3 direction) { }

    private static List<Step> walk(Map<BlockPos, Contact> wires, Contact centre, BlockPos toward) {
        List<Step> steps = new ArrayList<>();
        Contact previous = centre;
        Contact node = wires.get(toward);
        double distance = 0;
        int reach = centre.shinkansen ? 24 : 12;
        for (int i = 0; i < 64 && node != null && !node.broken && node.shinkansen == centre.shinkansen
                && node.twin == null && !node.boundary && !node.neutral && node.links.size() <= 2; i++) {
            Vec3 incoming = node.point.subtract(previous.point);
            if (incoming.horizontalDistanceSqr() < 1e-6 || incoming.length() > 4) break;
            distance += incoming.length();
            Contact next = null;
            for (BlockPos link : node.links) {
                if (!link.equals(previous.pos)) next = wires.get(link);
            }
            Vec3 direction = (next == null ? incoming : next.point.subtract(previous.point))
                .multiply(1, 0, 1).normalize();
            if (direction.lengthSqr() < .5) break;
            steps.add(new Step(node, distance, direction));
            if (distance >= reach || node.support && distance >= reach * .66) break;
            previous = node;
            node = next;
        }
        return steps;
    }

    static void bake(Map<BlockPos, Contact> wires) {
        var boundaries = new ArrayList<Contact>();
        for (var node : wires.values()) {
            if (node.boundary && !node.neutral && !node.broken && node.links.size() == 2) boundaries.add(node);
        }
        boundaries.sort(Comparator.comparing(n -> n.pos));
        for (var centre : boundaries) {
            var links = new ArrayList<>(centre.links);
            Collections.sort(links);
            var left = walk(wires, centre, links.getFirst());
            var right = walk(wires, centre, links.getLast());
            if (left.isEmpty() || right.isEmpty() || left.getLast().distance < 3 || right.getLast().distance < 3) continue;
            if (left.stream().anyMatch(l -> right.stream().anyMatch(r -> r.node == l.node))) continue;
            var tangent = right.getFirst().node.point.subtract(left.getFirst().node.point);
            if (tangent.horizontalDistanceSqr() < .01) continue;
            double gap = centre.shinkansen ? .50 : .30;
            Vec3 side = tangent.cross(UP).normalize().scale(gap / 2);
            centre.twin = centre.wire.add(side);
            centre.wire = centre.wire.subtract(side);
            centre.swapToward = links.getLast();
            centre.handover = true;
            shape(left, gap);
            shape(right, gap);
        }
    }

    private static void shape(List<Step> steps, double gap) {
        double length = steps.getLast().distance;
        for (Step step : steps) {
            var node = step.node;
            double t = step.distance / length;
            // The out-of-running wire peels away from the shoe and climbs to the clevis.
            double u = Math.max(0, (t - .18) / .82);
            double lift = .66 * u * u;
            Vec3 side = step.direction.cross(UP).normalize();
            double offset = gap * .5 * (1 - t * t * (3 - 2 * t));
            node.wire = node.wire.add(side.scale(offset));
            node.twin = node.wire.subtract(side.scale(gap + .36 * u * u)).add(0, lift, 0);
            node.handover = lift < .015 && !node.keepClear();
        }
        steps.getLast().node.tensionEnd = true;
    }

    static boolean paired(Contact a, Contact b) {
        return a.twin != null && b.twin != null && !(a.tensionEnd && b.tensionEnd);
    }

    static Vec3 point(Contact from, Contact to, boolean high) {
        return high != to.pos.equals(from.swapToward) ? from.twin : from.wire;
    }

    static int lift(Contact from, Vec3 point) {
        // Both messengers follow the same sag, the raised tail leaves less space below it.
        return Math.max(30, from.lift - (int) Math.round((point.y - from.wire.y) * 65));
    }
}
