package net.createtraincontrol.power;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.signal.TrackEdgePoint;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import net.createtraincontrol.registry.CTTrains;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Recompute the exclusion zones when a station or a signal is added after the wire.
 * Only visit graph markers and the nearby wired track. Never fetch a chunk. */
final class StopZones {
    private static final AtomicLong edits = new AtomicLong();
    private long seen = -1;
    private Set<BlockPos> occupied = Set.of();

    static void edited() {
        edits.incrementAndGet();
    }

    void update(ServerLevel level, LineGrid grid) {
        long revision = edits.get();
        if (!grid.dirty() && seen == revision) return;
        seen = revision;
        if (grid.wires.isEmpty()) {
            occupied = Set.of();
            return;
        }
        var origins = new HashSet<BlockPos>();
        for (var graph : Create.RAILWAYS.trackNetworks.values()) {
            locate(level, graph, CTTrains.ROUTE, origins);
            locate(level, graph, EdgePointType.SIGNAL, origins);
            locate(level, graph, EdgePointType.STATION, origins);
        }
        apply(grid, origins);
    }

    private <T extends TrackEdgePoint> void locate(ServerLevel level, TrackGraph graph, EdgePointType<T> type,
                                                    Set<BlockPos> result) {
        for (var point : graph.getPoints(type)) {
            if (point.edgeLocation == null || !level.dimension().equals(point.edgeLocation.getFirst().getDimension())) continue;
            var pair = point.edgeLocation.map(graph::locateNode);
            if (pair.getFirst() == null || pair.getSecond() == null) continue;
            var edge = graph.getConnection(pair);
            if (edge == null || edge.isInterDimensional() || edge.getLength() <= 0) continue;
            var position = edge.getPosition(graph, point.getLocationOn(edge) / edge.getLength());
            result.add(BlockPos.containing(position.add(0, 1e-5, 0)));
        }
    }

    void apply(LineGrid grid, Set<BlockPos> origins) {
        var zone = new HashSet<BlockPos>();
        var frontier = new ArrayDeque<BlockPos>();
        for (var pos : origins)
            if (grid.wires.containsKey(pos) && zone.add(pos)) frontier.add(pos);
        for (int depth = 0; depth < 12 && !frontier.isEmpty(); depth++) {
            for (int i = frontier.size(); i > 0; i--) {
                var contact = grid.wires.get(frontier.removeFirst());
                if (contact == null) continue;
                for (var next : contact.links) if (zone.add(next)) frontier.add(next);
            }
        }
        if (zone.equals(occupied) && !grid.dirty()) return;
        for (var pos : occupied) {
            var old = grid.wires.get(pos);
            if (old != null) old.protectedStop = false;
        }
        for (var pos : zone) {
            var current = grid.wires.get(pos);
            if (current != null) current.protectedStop = true;
        }
        if (!zone.equals(occupied)) grid.invalidate();
        occupied = zone;
    }
}
