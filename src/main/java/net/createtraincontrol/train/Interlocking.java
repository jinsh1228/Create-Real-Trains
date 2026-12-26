package net.createtraincontrol.train;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import java.util.*;
import net.createtraincontrol.registry.CTTrains;

/**
 * CRT fixed blocks. Each connected piece of rail between controllers is one exclusive resource.
 * A turnout locks its entire throat. Flat crossings also lock across disconnected track graphs.
 * Only the layout is cached long-term. Wheel positions rebuild occupancy after a load or a reversal.
 * Calls may originate on Create Threaded Trains workers, so checking and claiming must be atomic.
 */
public final class Interlocking {
    private static final Map<TrackGraph, Layout> layouts = new IdentityHashMap<>();
    private static final Map<UUID, Set<Section>> crossings = new HashMap<>();
    private static final Map<UUID, Set<UUID>> onCrossing = new HashMap<>();
    private static long lastScan = Long.MIN_VALUE;
    private static final int LEASE = 12;

    private record Slice(double start, double end, Section section) {}
    private record Walk(TrackEdge edge, double start) {}

    private static final class Section {
        final Set<UUID> junctions = new HashSet<>();
        final Set<RoutePoint> exits = new HashSet<>();
        final Set<UUID> occupied = new HashSet<>();
        UUID owner;
        RoutePoint entrance;
        long expires;
        int indication;
        boolean invalid;

        void reserve(RoutePoint point, UUID train) {
            if (point != entrance || !train.equals(owner) || !reserved()) indication = 2;
            entrance = point;
            owner = train;
            expires = TrainTraction.currentTick() + LEASE;
        }

        boolean reserved() {
            return owner != null && expires >= TrainTraction.currentTick() && !entrance.held()
                && Create.RAILWAYS.trains.containsKey(owner);
        }

        boolean conflicts(UUID train) {
            return invalid || !occupied.isEmpty() && (occupied.size() != 1 || !occupied.contains(train))
                || reserved() && !owner.equals(train);
        }

        boolean open(UUID train) {
            if (conflicts(train)) return false;
            for (var id : junctions) {
                var fouling = onCrossing.get(id);
                if (fouling != null && (fouling.size() > 1 || !fouling.contains(train))) return false;
                for (var section : crossings.get(id))
                    if (section != this && section.conflicts(train)) return false;
            }
            return true;
        }
    }

    private static final class Layout {
        final Map<RoutePoint, Section> entrances = new IdentityHashMap<>();
        final Map<TrackEdge, List<Slice>> rails = new IdentityHashMap<>();
        final Set<Section> sections = new HashSet<>();
        final int checksum, count;
        final boolean registered;

        Layout(TrackGraph graph) {
            registered = Create.RAILWAYS.trackNetworks.get(graph.id) == graph;
            checksum = graph.getChecksum();
            var points = graph.getPoints(CTTrains.ROUTE);
            count = points.size();
            for (var point : points) {
                if (entrances.containsKey(point)) continue;
                var section = new Section();
                sections.add(section);
                entrances.put(point, section);
                var from = graph.locateNode(point.edgeLocation.getFirst());
                var to = graph.locateNode(point.edgeLocation.getSecond());
                TrackEdge start = from == null || to == null ? null : graph.getConnectionsFrom(from).get(to);
                if (start == null || !start.getEdgeData().getPoints().contains(point)) {
                    section.invalid = true;
                    continue;
                }
                fill(graph, section, start, point);
            }
        }

        private void fill(TrackGraph graph, Section section, TrackEdge start, RoutePoint origin) {
            // Both orientations are indexed; two (or more) signals can split a single long Create edge.
            var visited = new HashSet<TrackNode>();
            var queue = new ArrayDeque<Walk>();
            queue.add(new Walk(start, origin.getLocationOn(start)));
            while (!queue.isEmpty()) {
                var step = queue.removeFirst();
                var edge = step.edge;
                double end = edge.getLength();
                RoutePoint boundary = null;
                for (var object : edge.getEdgeData().getPoints()) {
                    if (!(object instanceof RoutePoint marker)) continue;
                    double at = marker.getLocationOn(edge);
                    if (at > step.start + 1e-6 && at <= end) {
                        end = at;
                        boundary = marker;
                    }
                }
                var reverse = graph.getConnectionsFrom(edge.node2).get(edge.node1);
                if (reverse == null) {
                    section.invalid = true;
                    continue;
                }
                index(edge, step.start, end, section);
                index(reverse, edge.getLength() - end, edge.getLength() - step.start, section);
                if (boundary != null) {
                    if (boundary.isPrimary(edge.node2)) section.exits.add(boundary);
                    else entrances.put(boundary, section);
                    continue;
                }
                if (!visited.add(edge.node2)) continue;
                // Include all legs at the throat, even the ones one cannot turn onto from this leg.
                for (var next : graph.getConnectionsFrom(edge.node2).values()) {
                    if (next != reverse && (!visited.contains(next.node2) || next.getEdgeData().hasPoints()))
                        queue.add(new Walk(next, -1e-5));
                }
            }
        }

        private void index(TrackEdge edge, double from, double to, Section section) {
            rails.computeIfAbsent(edge, ignored -> new ArrayList<>()).add(new Slice(from, to, section));
            for (var crossing : edge.getEdgeData().getIntersections()) {
                if (crossing.location >= from && crossing.location <= to && section.junctions.add(crossing.id))
                    crossings.computeIfAbsent(crossing.id, ignored -> new HashSet<>()).add(section);
            }
        }

        void detach() {
            for (var section : sections) for (UUID id : section.junctions) {
                var others = crossings.get(id);
                others.remove(section);
                if (others.isEmpty()) crossings.remove(id);
            }
        }

        private static void touch(Layout layout, UUID train, TrackEdge edge, double low, double high) {
            // The intersecting line may have no controller of its own. Account for a vehicle
            // already across the diamond (including a short overhang beyond the wheelset).
            if (edge.getEdgeData().hasIntersections()) {
                for (var crossing : edge.getEdgeData().getIntersections())
                    if (crossings.containsKey(crossing.id) && high + 3 >= crossing.location && low - 3 <= crossing.location)
                        onCrossing.computeIfAbsent(crossing.id, ignored -> new HashSet<>()).add(train);
            }
            if (layout == null) return;
            var spans = layout.rails.get(edge);
            if (spans == null) return;
            for (var span : spans) {
                if (high > span.start + 1e-7 && low < span.end - 1e-7)
                    span.section.occupied.add(train);
            }
        }

        static void observe(Layout layout, Train train) {
            // Create 6.0.10's backwards iterator visits the rear bogey twice on two-bogey cars.
            // Walk actual axles in consist order, independent of the current driving direction.
            TravellingPoint previous = null;
            for (var car : train.carriages) {
                var front = car.leadingBogey();
                span(layout, train, previous, front.leading());
                span(layout, train, front.leading(), front.trailing());
                previous = front.trailing();
                if (car.isOnTwoBogeys()) {
                    var rear = car.trailingBogey();
                    span(layout, train, previous, rear.leading());
                    span(layout, train, rear.leading(), rear.trailing());
                    previous = rear.trailing();
                }
            }
        }

        private static void span(Layout layout, Train train, TravellingPoint front, TravellingPoint rear) {
            if (rear.edge == null) return;
            if (front == null || front.edge == null) {
                touch(layout, train.id, rear.edge, rear.position, rear.position);
                return;
            }
            if (front.edge == rear.edge) {
                touch(layout, train.id, rear.edge, Math.min(front.position, rear.position), Math.max(front.position, rear.position));
                return;
            }
            touch(layout, train.id, rear.edge, rear.position, rear.edge.getLength());
            touch(layout, train.id, front.edge, 0, front.position);
            if (rear.node2 == front.node1) return;

            // A short block or diamond can fit entirely between two axles. Follow the actual
            // next bogey across those edges, with a bound for detached or malformed consists.
            var cursor = new TravellingPoint(rear.node1, rear.node2, rear.edge, rear.position, rear.upsideDown);
            var selector = cursor.follow(front);
            for (int i = 0; i < 128; i++) {
                var before = cursor.edge;
                cursor.travel(train.graph, Math.max(0, before.getLength() - cursor.position) + 1e-5, selector);
                if (cursor.edge == null || cursor.edge == before || cursor.edge == front.edge) return;
                touch(layout, train.id, cursor.edge, 0, cursor.edge.getLength());
                if (cursor.node2 == front.node1) return;
            }
        }
    }

    /** Discard topology on rail edits. The following scan rebuilds occupancy before admitting a train. */
    public static synchronized void invalidate(TrackGraph graph) {
        var old = layouts.remove(graph);
        if (old != null) {
            old.detach();
            lastScan = Long.MIN_VALUE;
        }
    }

    static synchronized void clear() {
        layouts.clear();
        crossings.clear();
        onCrossing.clear();
        lastScan = Long.MIN_VALUE;
    }

    private static Layout index(TrackGraph graph) {
        var existing = layouts.get(graph);
        if (existing != null && (graph.getChecksum() != existing.checksum
                || graph.getPoints(CTTrains.ROUTE).size() != existing.count)) {
            invalidate(graph);
            existing = null;
        }
        if (existing == null) {
            existing = new Layout(graph);
            layouts.put(graph, existing);
            lastScan = Long.MIN_VALUE;
        }
        return existing;
    }

    private static Layout sample(TrackGraph graph) {
        var layout = index(graph);
        long tick = TrainTraction.currentTick();
        if (tick != lastScan) {
            layouts.entrySet().removeIf(entry -> {
                var network = entry.getKey();
                if (network == graph || !entry.getValue().registered || Create.RAILWAYS.trackNetworks.get(network.id) == network)
                    return false;
                entry.getValue().detach();
                return true;
            });
            if (!crossings.isEmpty()) {
                for (var other : Create.RAILWAYS.trackNetworks.values())
                    if (!other.getPoints(CTTrains.ROUTE).isEmpty()) index(other);
            }
            for (var network : layouts.values())
                for (var section : network.sections) section.occupied.clear();
            onCrossing.clear();
            for (var train : Create.RAILWAYS.trains.values()) {
                var current = layouts.get(train.graph);
                if (current != null || !crossings.isEmpty() && train.graph != null) Layout.observe(current, train);
            }
            for (var network : layouts.values()) for (var section : network.sections) {
                if (section.owner != null && (section.occupied.contains(section.owner) || !section.reserved())) {
                    section.owner = null;
                    section.entrance = null;
                }
            }
            lastScan = tick;
        }
        return layout;
    }

    /** The first switch selected by the train drives a three-choice indicator under its signal. */
    static synchronized void indicate(Train train, RoutePoint gate, TrackEdge incoming, TrackEdge outgoing, boolean forward) {
        var section = sample(train.graph).entrances.get(gate);
        if (section == null || section.entrance != gate || !train.id.equals(section.owner)) return;
        var direction = incoming.getDirectionAt(forward ? 1 : 0).scale(forward ? 1 : -1);
        // Endpoints give a turnout's lateral displacement even on a curve tangent to the straight.
        var delta = outgoing.getPosition(train.graph, forward ? 1 : 0)
            .subtract(outgoing.getPosition(train.graph, forward ? 0 : 1));
        double side = direction.cross(delta).y;
        section.indication = side > .15 ? 1 : side < -.15 ? 3 : 2;
    }

    public static synchronized int indication(TrackGraph graph, RoutePoint gate) {
        var section = sample(graph).entrances.get(gate);
        return section != null && section.entrance == gate && section.reserved() ? section.indication : 0;
    }

    /** Signal aspects are a read-only view. A reserved entrance stays clear only for its own approach. */
    public static synchronized int aspect(TrackGraph graph, RoutePoint gate) {
        if (gate.held()) return 0;
        var layout = sample(graph);
        var section = layout.entrances.get(gate);
        if (section == null || !section.occupied.isEmpty()) return 0;
        var expected = section.entrance == gate && section.reserved() ? section.owner : null;
        if (!section.open(expected)) return 0;
        return advance(layout, section, expected, 3);
    }

    private static int advance(Layout layout, Section section, UUID expected, int depth) {
        int signal = 15;
        for (var exit : section.exits) {
            var next = layout.entrances.get(exit);
            if (exit.held() || next == null || !next.open(expected)) return 2;
            if (depth > 1) {
                int following = advance(layout, next, expected, depth - 1);
                signal = Math.min(signal, following == 2 ? 6 : following == 6 ? 9 : 15);
            }
        }
        return signal;
    }

    /** A preview never locks a route. A real approach renews its short lease until the wheels take over. */
    public static synchronized boolean admit(Train train, RoutePoint gate, boolean claim) {
        if (train.graph == null || gate.held()) return false;
        var section = sample(train.graph).entrances.get(gate);
        if (section == null || !section.open(train.id)) return false;
        if (claim) section.reserve(gate, train.id);
        return true;
    }

    private Interlocking() {}
}
