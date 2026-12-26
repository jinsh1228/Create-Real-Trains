package net.createtraincontrol.power;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

/** Persistent contact spans are sampled from Create edges. Only the disposable feeding map depends on topology. */
final class LineGrid extends SavedData {
    static final class Contact {
        final BlockPos pos;
        final Set<BlockPos> links = new HashSet<>();
        Vec3 point, wire;
        int lift;
        boolean dropper;
        int height;
        boolean clear, support, boundary, broken, shinkansen;
        Feed feed;
        double distance;
        long tripped;
        long swept = Long.MIN_VALUE;
        Contact(BlockPos pos, Vec3 point, int height) {
            this.pos = pos.immutable();
            this.point = point;
            this.height = height;
        }
    }

    static final class Feed {
        final BlockPos pos;
        final int nominal;
        final boolean relay;
        double capacity, load, next, local;
        Feed parent;
        BlockPos manual;
        boolean fixture;
        Contact tap;
        Feed(BlockPos pos, int nominal, boolean relay, double capacity) {
            this.pos = pos.immutable();
            this.nominal = nominal;
            this.relay = relay;
            this.capacity = capacity;
        }
        boolean on() {
            return parent != null && parent.capacity > 0;
        }
    }

    final Map<BlockPos,BlockPos> cables = new LinkedHashMap<>();
    final Map<BlockPos, Contact> wires = new HashMap<>();
    final Map<BlockPos, Feed> feeds = new LinkedHashMap<>();
    final Map<Long, List<Contact>> chunks = new HashMap<>();
    final ContactHazard hazard = new ContactHazard();
    private boolean dirty;
    int version;

    boolean dirty() { return dirty; }

    void invalidate() {
        dirty = true;
        version++;
        setDirty();
    }

    Contact put(BlockPos pos, Vec3 point, int height, boolean clear, boolean support) {
        var node = wires.computeIfAbsent(pos.immutable(), p -> new Contact(p, point, height));
        node.height = height;
        node.point = point;
        node.clear |= clear;
        node.support |= support;
        node.broken = false;
        node.tripped = 0;
        invalidate();
        return node;
    }

    Contact lay(BlockPos pos, Vec3 point, int height, boolean clear, boolean support, boolean shinkansen) {
        var node = put(pos, point, height, clear, support);
        // A splice keeps existing masts. Replacing the wire system starts its own spacing.
        if (node.shinkansen != shinkansen) {
            node.support = support;
            node.shinkansen = shinkansen;
        }
        return node;
    }

    void join(Contact a, Contact b) {
        if (a != null && a != b) {
            a.links.add(b.pos);
            b.links.add(a.pos);
        }
    }

    void cut(BlockPos pos) {
        var node = wires.remove(pos);
        if (node != null) {
            for (var adjacent : node.links) {
                var n = wires.get(adjacent);
                if (n != null) {
                    n.links.remove(pos);
                }
            }
            invalidate();
        }
    }

    void publish(BlockPos pos, int nominal, boolean relay, double capacity) {
        var feed = feeds.get(pos);
        if (feed == null || feed.nominal != nominal || feed.relay != relay) {
            var replacement = new Feed(pos, nominal, relay, capacity);
            if (feed != null) replacement.manual = feed.manual;
            feeds.put(pos.immutable(), replacement);
            invalidate();
        } else if (feed.capacity != capacity) {
            if ((feed.capacity > 0) != (capacity > 0)) {
                invalidate();
            }
            feed.capacity = capacity;
            setDirty();
        }
    }

    private record Visit(Contact node, double distance, Feed source) implements Comparable<Visit> {
        public int compareTo(Visit other) {
            int byDistance = Double.compare(distance, other.distance);
            return byDistance == 0 ? source.pos.compareTo(other.source.pos) : byDistance;
        }
    }

    // Weighted flood along actual spans, not straight-line proximity through a crossing.
    private void flood(boolean includeRelays) {
        PriorityQueue<Visit> pending = new PriorityQueue<>();
        for (var node : wires.values()) {
            node.feed = null;
            node.distance = Double.POSITIVE_INFINITY;
        }
        for (var source : feeds.values()) {
            if (!source.on() || source.relay && !includeRelays) {
                continue;
            }
            var start = source.tap;
            if (start != null) {
                pending.add(new Visit(start, 0, source));
            }
        }
        while (!pending.isEmpty()) {
            Visit v = pending.remove();
            Contact node = v.node;
            if (node.broken || node.distance <= v.distance) {
                continue;
            }
            node.feed = v.source;
            node.distance = v.distance;
            for (BlockPos link : node.links) {
                Contact next = wires.get(link);
                if (next != null && next.shinkansen == node.shinkansen && !next.broken && next.distance > v.distance) {
                    pending.add(new Visit(next, v.distance + next.point.distanceTo(node.point), v.source));
                }
            }
        }
    }

    private Contact nearest(BlockPos pos, int radius, boolean shinkansen) {
        double best = radius * radius + .01;
        Contact contact = null;
        for (var node : wires.values()) {
            if (node.shinkansen != shinkansen) {
                continue;
            }
            double distance = pos.distSqr(node.pos);
            if (distance < best || distance == best && contact != null && node.pos.compareTo(contact.pos) < 0) {
                best = distance;
                contact = node;
            }
        }
        return contact;
    }

    void rebuild() {
        if (!dirty) {
            return;
        }
        dirty = false;
        for (var f : feeds.values()) {
            f.parent = f.relay ? null : f;
            boolean highSpeed = f.nominal == RailPower.SHINKANSEN_VOLTS;
            f.tap = f.manual == null ? nearest(f.pos, 32, highSpeed) : wires.get(f.manual);
            if (f.tap != null && f.tap.shinkansen != highSpeed) {
                f.tap = null;
            }
        }
        flood(false);
        boolean hasRelays = false;
        for (var f : feeds.values()) {
            if (f.relay) {
                var node = f.tap;
                if (node != null && node.feed != null && node.feed.nominal == f.nominal) {
                    f.parent = node.feed;
                    hasRelays = true;
                }
            }
        }
        if (hasRelays) {
            flood(true);
        }
        CatenaryShape.bake(wires);
        hazard.rebuild(this);
        chunks.clear();
        for (var n : wires.values()) {
            n.boundary = false;
            chunks.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(n.pos), key -> new ArrayList<>()).add(n);
        }
        for (var n : wires.values()) {
            if (n.feed == null) {
                continue;
            }
            for (var link : n.links) {
                var next = wires.get(link);
                if (next != null && next.shinkansen == n.shinkansen && next.feed != null && n.feed != next.feed && n.pos.compareTo(link) < 0) {
                    // Move the actual supply boundary off a station/signal stopping point.
                    Contact end = n;
                    Feed from = n.feed;
                    List<Contact> shift = new ArrayList<>();
                    while (end.clear && shift.size() < 32 && end.links.size() == 2) {
                        Contact step = null;
                        for (var adjacent : end.links) {
                            var candidate = wires.get(adjacent);
                            if (candidate != null && candidate.feed == from && candidate.distance < end.distance) {
                                step = candidate;
                            }
                        }
                        if (step == null) {
                            break;
                        }
                        shift.add(end);
                        end = step;
                    }
                    if (!end.clear) {
                        Contact previous = next;
                        for (Contact moved : shift) {
                            moved.feed = next.feed;
                            moved.distance = previous.distance + moved.point.distanceTo(previous.point);
                            previous = moved;
                        }
                        end.boundary = true;
                    } else if (!next.clear) {
                        next.boundary = true;
                    }
                }
            }
        }
    }

    double voltage(Contact n, long now) {
        if (n == null || n.broken || n.feed == null || !n.feed.on() || n.tripped > now) {
            return 0;
        }
        Feed f = n.feed;
        // Gameplay distance scale, continuing the existing AC scaling of 3 blocks per volt.
        double range = switch (f.nominal) {
            case 20_000, RailPower.SHINKANSEN_VOLTS -> 3d * f.nominal;
            case 600 -> 1_800;
            default -> 5_000;
        };
        double demand = Math.max(0, f.load);
        double drop = n.distance / range * (.06 + .13 * demand / 3000);
        double parentLoad = Math.max(0, f.parent.load + f.parent.local);
        double ratio = Math.min(1, f.parent.capacity / Math.max(1, parentLoad));
        return f.nominal * Math.max(0, 1 - drop) * ratio;
    }

    void settle() {
        for (Feed feed : feeds.values()) {
            feed.load = feed.next;
            feed.next = 0;
            feed.local = 0;
        }
        for (Feed feed : feeds.values()) {
            if (feed.relay && feed.parent != null) {
                feed.parent.local += feed.load;
            }
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        ListTag spans = new ListTag(), stations = new ListTag();
        for (var n : wires.values()) {
            var v = new CompoundTag();
            v.putLong("P", n.pos.asLong());
            v.putDouble("X", n.point.x);
            v.putDouble("Y", n.point.y);
            v.putDouble("Z", n.point.z);
            v.putInt("H", n.height);
            v.putInt("Flags", (n.clear ? 1 : 0) | (n.support ? 2 : 0) | (n.broken ? 4 : 0) | (n.shinkansen ? 8 : 0));
            v.putLongArray("Edges", n.links.stream().mapToLong(BlockPos::asLong).toArray());
            spans.add(v);
        }
        for (var f : feeds.values()) {
            var v = new CompoundTag();
            v.putLong("P", f.pos.asLong());
            if (f.manual != null) v.putLong("Tap", f.manual.asLong());
            if (f.fixture) v.putBoolean("Fixture", true);
            v.putInt("V", f.nominal);
            v.putBoolean("Relay", f.relay);
            v.putDouble("KW", f.capacity);
            stations.add(v);
        }
        var leads = new ListTag();
        cables.forEach((device, source) -> leads.add(new LongArrayTag(new long[]{ device.asLong(),source.asLong() })));
        tag.put("Cables",leads);
        tag.put("Spans", spans);
        tag.put("Feeds", stations);
        return tag;
    }

    static LineGrid load(CompoundTag tag, HolderLookup.Provider lookup) {
        var grid = new LineGrid();
        for (Tag t : tag.getList("Spans", Tag.TAG_COMPOUND)) {
            CompoundTag v = (CompoundTag) t;
            int flags = v.getInt("Flags");
            var point = new Vec3(v.getDouble("X"), v.getDouble("Y"), v.getDouble("Z"));
            var node = grid.put(BlockPos.of(v.getLong("P")), point, v.getInt("H"), (flags & 1) != 0, (flags & 2) != 0);
            node.broken = (flags & 4) != 0;
            node.shinkansen = (flags & 8) != 0;
            for (long link : v.getLongArray("Edges")) {
                node.links.add(BlockPos.of(link));
            }
        }
        for (Tag t : tag.getList("Feeds", Tag.TAG_COMPOUND)) {
            CompoundTag v = (CompoundTag) t;
            var pos = BlockPos.of(v.getLong("P"));
            grid.publish(pos, v.getInt("V"), v.getBoolean("Relay"), v.getDouble("KW"));
            grid.feeds.get(pos).fixture = v.getBoolean("Fixture");
            if (v.contains("Tap",Tag.TAG_LONG)) grid.feeds.get(pos).manual = BlockPos.of(v.getLong("Tap"));
        }
        for (Tag t : tag.getList("Cables", Tag.TAG_LONG_ARRAY)) {
            long[] ends = ((LongArrayTag)t).getAsLongArray();
            if (ends.length == 2) grid.cables.put(BlockPos.of(ends[0]),BlockPos.of(ends[1]));
        }
        grid.setDirty(false);
        return grid;
    }
}
