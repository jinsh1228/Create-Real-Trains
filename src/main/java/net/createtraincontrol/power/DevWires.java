package net.createtraincontrol.power;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Native feeds for the opt-in long-distance fixtures. Straight spans may have only their end points. */
public final class DevWires {
    private static final double SPACING = 512;

    private DevWires() { }

    /** Persist the control room's test supply so exported regression worlds also boot without the builder. */
    public static void station(ServerLevel level, BlockPos source) {
        RailPower.publish(level, source, 1500, false, 50);
    }

    public static int electrify(ServerLevel level, List<BlockPos> path, int height, double volts) {
        var rails = new ArrayList<BlockPos>();
        BlockPos previous = null;
        double distance = 0;
        int feeds = 0;
        for (var next : path) {
            if (previous == null) {
                rails.add(next);
            } else if (!previous.equals(next)) {
                int dx = next.getX() - previous.getX();
                int dy = next.getY() - previous.getY();
                int dz = next.getZ() - previous.getZ();
                int steps = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
                for (int step = 1; step <= steps; step++) {
                    double fraction = (double) step / steps;
                    var rail = previous.offset((int) Math.round(dx * fraction), (int) Math.round(dy * fraction),
                        (int) Math.round(dz * fraction));
                    distance += Math.sqrt(rails.getLast().distSqr(rail));
                    rails.add(rail);
                    if (distance >= SPACING) {
                        RailPower.testPath(level, rails, height, volts);
                        feeds++;
                        rails.clear();
                        rails.add(rail);
                        distance = 0;
                    }
                }
            }
            previous = next;
        }
        if (rails.size() > 1) {
            RailPower.testPath(level, rails, height, volts);
            feeds++;
        }
        return feeds;
    }

    /** Assert continuity of a straight, multi-feed QA line without depending on its support spacing. */
    public static void verifyLine(ServerLevel level, BlockPos first, int endZ, java.util.function.IntUnaryOperator height,
                                  int nominal, int expectedFeeds) {
        var grid = RailPower.grid(level);
        grid.rebuild();
        var feeds = new java.util.HashSet<BlockPos>();
        LineGrid.Contact previous = null;
        for (int z = first.getZ(); z <= endZ; z++) {
            var rail = new BlockPos(first.getX(), first.getY(), z);
            var contact = grid.wires.get(rail);
            if (contact == null || contact.broken || contact.height != height.applyAsInt(z)
                    || contact.feed == null || !contact.feed.on() || contact.feed.nominal != nominal
                    || previous != null && !(contact.links.contains(previous.pos) && previous.links.contains(rail))) {
                throw new IllegalStateException("Unpowered or discontinuous test catenary at " + rail);
            }
            feeds.add(contact.feed.pos);
            previous = contact;
        }
        if (feeds.size() != expectedFeeds) {
            throw new IllegalStateException("Expected " + expectedFeeds + " feeding sections, found " + feeds.size());
        }
    }
}
