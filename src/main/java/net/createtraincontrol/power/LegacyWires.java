package net.createtraincontrol.power;

import com.simibubi.create.Create;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Intersect explicit, reciprocal contact spans with straight Create edges, without opening chunks. */
final class LegacyWires {
    private record Link(BlockPos a, BlockPos b) {}
    private record Row(boolean alongX, int fixed) {}
    private record Track(Row row, int distance, int y) {}
    private final Set<Link> spans = new LinkedHashSet<>();
    private final Map<Row, NavigableSet<Integer>> wanted = new HashMap<>();
    private final Set<Track> rails = new HashSet<>();
    private final Set<Track> protectedStops = new HashSet<>();
    final List<String> warnings = new ArrayList<>();
    int skipped, converted;

    private void skip(BlockPos a, BlockPos b, String reason) {
        skipped++;
        if (warnings.size() < 6) warnings.add(reason + " [" + a.toShortString() + " -> " + b.toShortString() + "]");
    }

    static BlockPos position(CompoundTag tag, String key) {
        int[] xyz = tag.getIntArray(key);
        if (xyz.length != 3 || xyz[1] < -2032 || xyz[1] >= 2032
                || Math.abs((long) xyz[0]) >= 30_000_000 || Math.abs((long) xyz[2]) >= 30_000_000) return null;
        return new BlockPos(xyz[0], xyz[1], xyz[2]);
    }

    LegacyWires(CompoundTag data) {
        Set<Link> directed = new LinkedHashSet<>();
        for (Tag raw : data.getList("Catenary", Tag.TAG_COMPOUND)) {
            var record = (CompoundTag) raw;
            var a = position(record, "From");
            for (Tag child : record.getList("Connections", Tag.TAG_COMPOUND)) {
                var b = position((CompoundTag) child, "Pos");
                if (a != null && b != null) directed.add(new Link(a, b));
                else skipped++;
            }
        }
        int budget = 250_000;
        for (var link : directed) {
            var a = link.a;
            var b = link.b;
            if (!directed.contains(new Link(b, a)) || a.equals(b)) {
                skip(a, b, "missing reverse connection");
                continue;
            }
            if (a.compareTo(b) > 0) continue;
            boolean x = a.getX() != b.getX();
            if (a.getY() != b.getY() || x && a.getZ() != b.getZ() || a.distManhattan(b) > 128) {
                skip(a, b, "unsupported geometry");
                continue;
            }
            budget -= a.distManhattan(b) + 1;
            if (budget < 0) throw new IllegalArgumentException("legacy wire sample limit");
            spans.add(link);
            var requested = wanted.computeIfAbsent(new Row(x, x ? a.getZ() : a.getX()), key -> new TreeSet<>());
            for (int n = x ? a.getX() : a.getZ(); n <= (x ? b.getX() : b.getZ()); n++) requested.add(n);
        }
    }

    void resolve(ServerLevel level) {
        if (wanted.isEmpty()) return;
        for (var graph : Create.RAILWAYS.trackNetworks.values()) {
            for (var location : graph.getNodes()) {
                if (!level.dimension().equals(location.getDimension())) continue;
                var node = graph.locateNode(location);
                if (node == null) continue;
                for (var edge : graph.getConnectionsFrom(node).values()) {
                    if (edge.isInterDimensional() || edge.isTurn()) continue;
                    var a = edge.getPosition(graph, 0);
                    var b = edge.getPosition(graph, 1);
                    // Visit just the positive copy of each bidirectional Create edge.
                    if (a.x > b.x || a.z > b.z) continue;
                    edge(a, b, edge.getEdgeData().getPoints().stream().mapToDouble(p -> p.getLocationOn(edge)).toArray());
                }
            }
        }
    }

    void edge(Vec3 a, Vec3 b, double... stops) {
        boolean x = a.x != b.x;
        if (a.y != b.y || (x == (a.z != b.z))) return;
        double fixed = x ? a.z : a.x;
        if (fixed != Math.floor(fixed) + .5) return;
        var row = new Row(x, (int) Math.floor(fixed));
        var requested = wanted.get(row);
        if (requested == null) return;
        int y = (int) Math.floor(a.y);
        double from = x ? a.x : a.z;
        double to = x ? b.x : b.z;
        if (to < from) return;
        // Half-block column centres, never the neighbouring cell at an edge end.
        for (int n : requested.subSet((int) Math.ceil(from - .5), true, (int) Math.floor(to - .5), true)) {
            rails.add(new Track(row, n, y));
            if (rails.size() > 500_000) throw new IllegalArgumentException("legacy rail sample limit");
        }
        for (double d : stops) {
            int centre = (int) Math.floor(from + d);
            for (int n = centre - 12; n <= centre + 12; n++) protectedStops.add(new Track(row, n, y));
        }
    }

    Map<BlockPos,BlockPos> install(LineGrid grid) {
        Map<BlockPos,BlockPos> taps = new HashMap<>();
        for (var span : spans) {
            var a = span.a;
            var b = span.b;
            boolean x = a.getX() != b.getX();
            var row = new Row(x, x ? a.getZ() : a.getX());
            int from = x ? a.getX() : a.getZ();
            int to = x ? b.getX() : b.getZ();
            int height = 0;
            // In a vertically stacked right-of-way there must be exactly one matching line.
            for (int h = 3; h <= 16; h++) {
                boolean complete = true;
                for (int n = from; n <= to; n++) {
                    if (!rails.contains(new Track(row, n, a.getY() - h))) {
                        complete = false;
                        break;
                    }
                }
                if (complete) {
                    if (height != 0) {
                        height = 0;
                        break;
                    }
                    height = h;
                }
            }
            if (height == 0) {
                skip(a, b, "missing or ambiguous Create rail");
                continue;
            }
            int y = a.getY() - height;
            LineGrid.Contact previous = null;
            for (int n = from; n <= to; n++) {
                BlockPos rail = x ? new BlockPos(n, y, a.getZ()) : new BlockPos(a.getX(), y, n);
                boolean support = n == from || n == to;
                var node = grid.put(rail, Vec3.atBottomCenterOf(rail).add(0, .125, 0), height,
                    protectedStops.contains(new Track(row, n, y)), support);
                grid.join(previous, node);
                if (support) taps.put(rail.above(height), rail);
                previous = node;
            }
            converted++;
        }
        return taps;
    }
}
