package net.createtraincontrol.power;

import java.util.*;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackGraphHelper;
import com.simibubi.create.content.trains.track.ITrackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Resolve Create edges only when wire is laid. Saved contacts remain usable in unloaded chunks. */
public final class TrackWiring {
    private static final int MAX_LENGTH = 512;
    private static final int HEIGHT = 6;
    private static final int CLEARANCE = 12;
    private static final Map<ServerLevel, Deque<Placement>> PENDING = new WeakHashMap<>();

    private TrackWiring() { }

    private record Placement(BlockPos from, BlockPos to, UUID owner, long due, int retry, int spacing) { }
    private record Endpoint(TrackGraph graph, TrackEdge edge, double distance) { }
    private record Span(TrackEdge edge, double from, double to) { }
    private record Step(TrackEdge edge, double from, double cost, Step previous) { }
    private record Sample(Vec3 point, double distance) { }

    static void placed(ServerLevel level, BlockPos from, BlockPos to, Player player, int spacing) {
        if (!RailBlocks.AUTO.get()) {
            return;
        }
        // The track propagator does not publish the final graph during the placement event.
        var queue = PENDING.computeIfAbsent(level, l -> new ArrayDeque<>());
        queue.addLast(new Placement(from.immutable(), to.immutable(),
            player == null ? null : player.getUUID(), level.getGameTime() + 3, 0, spacing));
    }

    static void tick(ServerLevel level) {
        var queue = PENDING.get(level);
        if (queue == null) {
            return;
        }
        if (!RailBlocks.AUTO.get()) {
            PENDING.remove(level);
            return;
        }
        long now = level.getGameTime();
        for (int i = 0; i < 16 && !queue.isEmpty() && queue.getFirst().due <= now; i++) {
            Placement p = queue.removeFirst();
            var player = p.owner == null ? null : level.getPlayerByUUID(p.owner);
            if (p.owner != null && player == null) {
                continue;
            }
            if (connect(level, p.from, p.to, player, p.spacing) == 0) {
                if (p.retry < 5) {
                    queue.addLast(new Placement(p.from, p.to, p.owner, now + 3, p.retry + 1, p.spacing));
                } else if (player != null) {
                    player.displayClientMessage(Component.translatable("power.create_real_trains.missing"), true);
                }
            }
        }
        if (queue.isEmpty()) {
            PENDING.remove(level);
        }
    }

    public static boolean hasMast(ServerLevel level, BlockPos pos) {
        var contact = RailPower.grid(level).wires.get(pos);
        return contact != null && contact.support;
    }

    public static boolean repair(ServerLevel level, BlockPos pos) {
        var grid = RailPower.grid(level);
        var contact = grid.wires.get(pos);
        if (contact == null || !contact.broken && contact.tripped <= level.getGameTime()) {
            return false;
        }
        grid.put(pos, contact.point, contact.height, contact.clear, contact.support);
        return true;
    }

    public static boolean remove(ServerLevel level, BlockPos pos) {
        var grid = RailPower.grid(level);
        if (!grid.wires.containsKey(pos)) {
            return false;
        }
        grid.cut(pos);
        return true;
    }

    public static int connect(ServerLevel level, BlockPos from, BlockPos to, Player player) {
        return connect(level, from, to, player, RailBlocks.SPACING.get());
    }

    public static int connect(ServerLevel level, BlockPos from, BlockPos to, Player player, int spacing) {
        return edit(level, from, to, player, false, false, Math.clamp(spacing, CatenarySettings.MIN, CatenarySettings.MAX));
    }

    public static int connectShinkansen(ServerLevel level, BlockPos from, BlockPos to, Player player, int spacing) {
        return edit(level, from, to, player, false, true, Math.clamp(spacing, CatenarySettings.MIN, CatenarySettings.MAX));
    }

    public static int disconnect(ServerLevel level, BlockPos from, BlockPos to, Player player) {
        return edit(level, from, to, player, true, false, RailBlocks.SPACING.get());
    }

    private static int edit(ServerLevel level, BlockPos from, BlockPos to, Player player, boolean removing, boolean shinkansen, int spacing) {
        if (from.distSqr(to) > MAX_LENGTH * MAX_LENGTH || !allowed(level, from, player) || !allowed(level, to, player)
            || !(level.getBlockState(from).getBlock() instanceof ITrackBlock track)
            || !(level.getBlockState(to).getBlock() instanceof ITrackBlock)) {
            return 0;
        }
        if (from.equals(to)) {
            if (removing) {
                return remove(level, from) ? 1 : 0;
            }
            single(level, from, track, spacing, shinkansen);
            return 1;
        }
        var starts = endpoints(level, from);
        var ends = endpoints(level, to);
        List<Span> shortest = List.of();
        TrackGraph graph = null;
        double length = Double.POSITIVE_INFINITY;
        for (var start : starts) {
            for (var end : ends) {
                if (start.graph != end.graph) {
                    continue;
                }
                var path = route(start, end);
                if (!path.isEmpty()) {
                    double distance = path.stream().mapToDouble(s -> s.to - s.from).sum();
                    if (distance < length) {
                        graph = start.graph;
                        shortest = path;
                        length = distance;
                    }
                }
            }
        }
        if (graph == null || !(length > 0) || length > MAX_LENGTH) {
            return 0;
        }

        // Prefer the sample nearest each block centre. A curve can cross empty cells between anchor rails.
        Map<BlockPos, Sample> samples = new LinkedHashMap<>();
        NavigableSet<Double> protectedStops = new TreeSet<>();
        double offset = 0;
        for (var span : shortest) {
            var edge = span.edge;
            for (var point : edge.getEdgeData().getPoints()) {
                protectedStops.add(offset + point.getLocationOn(edge) - span.from);
            }
            double segment = span.to - span.from;
            int steps = Math.max(1, (int) Math.ceil(segment * 3));
            for (int i = 0; i <= steps; i++) {
                double d = segment * i / steps;
                Vec3 v = edge.getPosition(graph, (span.from + d) / edge.getLength());
                BlockPos pos = BlockPos.containing(v.add(0, 1e-5, 0));
                Sample old = samples.get(pos);
                Vec3 center = Vec3.atBottomCenterOf(pos);
                if (old == null || center.distanceToSqr(v) < center.distanceToSqr(old.point)) {
                    samples.put(pos, new Sample(v, offset + d));
                }
            }
            offset += segment;
        }
        if (samples.size() < 2 || !samples.containsKey(from) || !samples.containsKey(to)
                || samples.keySet().stream().anyMatch(p -> !allowed(level, p, player))) {
            return 0;
        }
        if (removing) {
            int removed = 0;
            for (var pos : samples.keySet()) {
                if (remove(level, pos)) {
                    removed++;
                }
            }
            return removed;
        }
        var grid = RailPower.grid(level);
        LineGrid.Contact previous = null;
        double nextSupport = 0;
        for (var entry : samples.entrySet()) {
            var sample = entry.getValue();
            // Each sample may fall on either side of the exact mast station. A third-block
            // sampling step must not push a pole one block forward or accumulate drift.
            boolean support = sample.distance + 1d/6 + 1e-5 >= nextSupport || entry.getKey().equals(to);
            if (support) nextSupport += spacing;
            var nearest = protectedStops.ceiling(sample.distance - CLEARANCE);
            boolean clear = nearest != null && nearest <= sample.distance + CLEARANCE;
            var contact = grid.lay(entry.getKey(), sample.point.add(0, .125, 0), HEIGHT, clear, support, shinkansen);
            grid.join(previous, contact);
            previous = contact;
        }
        return samples.size();
    }

    private static boolean allowed(ServerLevel level, BlockPos pos, Player player) {
        return level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos)
            && (player == null || player.mayBuild() && level.mayInteract(player, pos));
    }

    /** Isolated block placements may have no graph yet. Join only matching rail axes. */
    private static void single(ServerLevel level, BlockPos pos, ITrackBlock track, int spacing, boolean shinkansen) {
        var state = level.getBlockState(pos);
        var grid = RailPower.grid(level);
        double y = track.getElevationAtCenter(level, pos, state);
        var point = Vec3.atBottomCenterOf(pos).add(0, y + .125, 0);
        var contact = grid.lay(pos, point, HEIGHT, false, false, shinkansen);
        for (Vec3 axis : track.getTrackAxes(level, pos, state)) {
            int coordinate = Math.abs(axis.x) >= Math.abs(axis.z) ? pos.getX() : pos.getZ();
            contact.support |= Math.floorMod(coordinate, spacing) == 0;
            for (int sign : new int[] {-1, 1}) {
                var other = pos.offset((int) Math.round(axis.x * sign), (int) Math.round(axis.y * sign),
                    (int) Math.round(axis.z * sign));
                if (!grid.wires.containsKey(other) || !level.hasChunkAt(other)) {
                    continue;
                }
                var adjacent = level.getBlockState(other);
                if (adjacent.getBlock() instanceof ITrackBlock there && there.getTrackAxes(level, other, adjacent)
                    .stream().anyMatch(a -> Math.abs(a.normalize().dot(axis.normalize())) > .999)) {
                    grid.join(contact, grid.wires.get(other));
                }
            }
        }
        if (contact.links.isEmpty()) {
            contact.support = true;
        }
    }

    private static List<Endpoint> endpoints(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        var block = (ITrackBlock) state.getBlock();
        List<Endpoint> result = new ArrayList<>();
        for (var axis : block.getTrackAxes(level, pos, state)) {
            for (var direction : Direction.AxisDirection.values()) {
                var loc = TrackGraphHelper.getGraphLocationAt(level, pos, direction, axis);
                if (loc == null || loc.graph == null || loc.edge == null) {
                    continue;
                }
                var first = loc.graph.locateNode(loc.edge.getFirst());
                var last = loc.graph.locateNode(loc.edge.getSecond());
                if (first == null || last == null) {
                    continue;
                }
                var edge = loc.graph.getConnectionsFrom(first).get(last);
                if (edge != null && !edge.isInterDimensional() && edge.getLength() > 0) {
                    result.add(new Endpoint(loc.graph, edge, Math.clamp(loc.position, 0, edge.getLength())));
                    break;
                }
            }
        }
        return result;
    }

    /** A bounded shortest path on directed track edges, including partial first and last edges. */
    private static List<Span> route(Endpoint start, Endpoint end) {
        var graph = start.graph;
        var reverse = graph.getConnectionsFrom(start.edge.node2).get(start.edge.node1);
        var opposite = graph.getConnectionsFrom(end.edge.node2).get(end.edge.node1);
        var pending = new PriorityQueue<>(Comparator.comparingDouble(Step::cost));
        var seen = new HashSet<TrackEdge>();
        pending.add(new Step(start.edge, start.distance, 0, null));
        if (reverse != null) {
            pending.add(new Step(reverse, reverse.getLength() - start.distance, 0, null));
        }
        while (!pending.isEmpty() && seen.size() < 8192) {
            Step step = pending.remove();
            var edge = step.edge;
            if (!seen.add(edge)) {
                continue;
            }
            double arrival = edge == end.edge ? end.distance : edge == opposite ? edge.getLength() - end.distance : -1;
            if (arrival >= step.from && step.cost + arrival - step.from <= MAX_LENGTH) {
                var path = new ArrayList<Span>();
                path.add(new Span(edge, step.from, arrival));
                for (Step prior = step.previous; prior != null; prior = prior.previous) {
                    path.add(new Span(prior.edge, prior.from, prior.edge.getLength()));
                }
                return path.reversed();
            }
            double cost = step.cost + edge.getLength() - step.from;
            if (cost > MAX_LENGTH) {
                continue;
            }
            for (var next : graph.getConnectionsFrom(edge.node2).values()) {
                if (!seen.contains(next) && !next.isInterDimensional() && next.getLength() > 0
                    && next.node2 != edge.node1 && edge.canTravelTo(next)) {
                    pending.add(new Step(next, 0, cost, step));
                }
            }
        }
        return List.of();
    }
}
