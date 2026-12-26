package net.createtraincontrol.power;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A pending replacement of a *recorded* creative supply, never a virtual power injection. */
record LegacySource(BlockPos root, boolean station, List<BlockPos> terminals) {
    private static final String CEE = "electroenergetics:";
    private static final String BATTERY = CEE + "creative_battery";
    private static final String CONNECTOR = CEE + "connector";
    private static final String GROUND = CEE + "ground";
    private static final String LOAD = "create_frontier_science:resistive_load";
    private record Pin(BlockPos pos, int id) {
        static Pin read(CompoundTag tag) {
            BlockPos pos = LegacyWires.position(tag, "Pos");
            return pos != null && tag.contains("ID", Tag.TAG_INT) && !tag.getBoolean("DynamicPos")
                ? new Pin(pos, tag.getInt("ID")) : null;
        }
    }

    private record Link(Pin pin, String wire) {}

    static int plan(CompoundTag network, CompoundTag devices, Map<BlockPos,BlockPos> taps,
                    Collection<LegacySource> queue, List<String> warnings) {
        Map<BlockPos,String> ids = new HashMap<>();
        Map<BlockPos,Double> sources = new LinkedHashMap<>();
        int unsupported = 0;
        for (Tag entry : devices.getList("Devices", Tag.TAG_COMPOUND)) {
            var record = (CompoundTag) entry;
            var pos = LegacyWires.position(record, "Pos");
            if (pos == null) continue;
            var id = record.getString("ID");
            if (ids.putIfAbsent(pos, id) != null) {
                ids.put(pos, "ambiguous");
                sources.remove(pos);
                unsupported++;
            } else if (BATTERY.equals(id)) {
                sources.put(pos, record.getCompound("Data").getDouble("Voltage"));
            } else if (!CONNECTOR.equals(id) && !GROUND.equals(id) && !LOAD.equals(id)) {
                unsupported++;
                if (warnings.size() < 12) warnings.add("unknown device " + id + " at " + pos.toShortString());
            }
        }
        Map<Pin,Set<Link>> edges = new HashMap<>();
        for (Tag entry : network.getList("Nodes", Tag.TAG_COMPOUND)) {
            var node = (CompoundTag) entry;
            var from = Pin.read(node);
            if (from == null) continue;
            var connections = edges.computeIfAbsent(from, key -> new LinkedHashSet<>());
            for (Tag raw : node.getList("ConnectedNodes", Tag.TAG_COMPOUND)) {
                var connection = (CompoundTag) raw;
                var to = Pin.read(connection);
                String type = connection.getString("WireType");
                if (to != null && !type.isBlank() && to.pos.distSqr(from.pos) <= 48 * 48)
                    connections.add(new Link(to, type));
            }
        }
        // Discard half-deleted wires. Both ends have to refer to the same port and cable type.
        edges.forEach((from, links) -> links.removeIf(link ->
            !edges.getOrDefault(link.pin, Set.of()).contains(new Link(from, link.wire))));
        for (var source : sources.entrySet()) {
            var root = source.getKey();
            var negative = edges.getOrDefault(new Pin(root, 0), Set.of());
            var positive = edges.getOrDefault(new Pin(root, 1), Set.of());
            Set<BlockPos> destinations = new LinkedHashSet<>();
            boolean station = source.getValue() == 120;
            if (station) {
                for (Link link : positive) {
                    var to = link.pin.pos;
                    if (link.pin.id == 1 && LOAD.equals(ids.get(to))
                            && negative.contains(new Link(new Pin(to, 0), link.wire))) destinations.add(to);
                }
            } else if (source.getValue() == 1500 && negative.stream().anyMatch(link ->
                    link.pin.id == 0 && GROUND.equals(ids.get(link.pin.pos)))) {
                // A lateral distribution bus can tap several parallel tracks. Never walk the
                // longitudinal contact spans here, or cross through another source or a load.
                Set<Pin> seen = new HashSet<>();
                var todo = new ArrayDeque<>(positive);
                while (!todo.isEmpty() && seen.size() < 256) {
                    Pin pin = todo.removeFirst().pin;
                    if (pin.id != 0 || !CONNECTOR.equals(ids.get(pin.pos)) || !seen.add(pin)
                            || root.distSqr(pin.pos) > 48 * 48) continue;
                    var rail = taps.get(pin.pos);
                    if (rail != null && root.distSqr(rail) <= 48 * 48) destinations.add(rail);
                    todo.addAll(edges.getOrDefault(pin, Set.of()));
                }
            }
            if (destinations.isEmpty() || destinations.size() > 33 || queue.size() >= 4096) {
                unsupported++;
                if (warnings.size() < 12) warnings.add("unresolved supply " + source.getValue() + " V at " + root.toShortString());
                continue;
            }
            queue.add(new LegacySource(root, station, destinations.stream()
                .sorted(Comparator.comparingDouble(root::distSqr)).toList()));
        }
        return unsupported;
    }

    CompoundTag write() {
        var tag = new CompoundTag();
        tag.putLong("Source", root.asLong());
        tag.putBoolean("Station", station);
        tag.putLongArray("Targets", terminals.stream().mapToLong(BlockPos::asLong).toArray());
        return tag;
    }

    static LegacySource read(CompoundTag tag) {
        if (!tag.contains("Source", Tag.TAG_LONG)) return null;
        BlockPos root = BlockPos.of(tag.getLong("Source"));
        var terminals = Arrays.stream(tag.getLongArray("Targets")).mapToObj(BlockPos::of)
            .filter(p -> !p.equals(root) && root.distSqr(p) <= 48 * 48).distinct().limit(33).toList();
        return terminals.isEmpty() ? null : new LegacySource(root, tag.getBoolean("Station"), terminals);
    }

    enum Result { WAIT, OCCUPIED, DISCONNECTED, FAILED, INSTALLED }

    /** One feeder structure and a high bus with drops, not one transformer per track. */
    static void appendBus(List<WireView.Span> spans, int limit, Vec3 terminal, LineGrid.Feed feed, LineGrid grid) {
        var connected = new ArrayList<Vec3>();
        var taps = new ArrayList<>(feed.bus);
        if (feed.tap != null) taps.addFirst(feed.tap.pos);
        for (var pos : taps) {
            var tap = grid.wires.get(pos);
            if (tap == null || tap.broken || tap.shinkansen || tap.wire == null) continue;
            if (spans.size() + 2 > limit) break;
            var overhead = tap.wire.add(0, 1.9, 0);
            if (connected.isEmpty()) {
                spans.add(new WireView.Span(terminal, tap.wire, 64, 0, feed.on() ? 1 : 0));
            } else {
                var closest = connected.stream().min(Comparator.comparingDouble(overhead::distanceToSqr)).orElseThrow();
                spans.add(new WireView.Span(closest, overhead, 128, 0, 0));
            }
            spans.add(new WireView.Span(overhead, tap.wire, 128, 0, 0));
            connected.add(overhead);
        }
    }

    Result install(ServerLevel level, LineGrid grid) {
        Result result = installAt(level, grid);
        // Station rooms can have a glass balustrade at battery height. Only move a
        // replacement one block up, never replace a new block at the original source.
        if (!station || result != Result.OCCUPIED || !level.hasChunkAt(root)
                || !level.isEmptyBlock(root) || grid.feeds.containsKey(root)
                || terminals.stream().anyMatch(p -> p.distSqr(root.above()) > 48 * 48)) return result;
        return new LegacySource(root.above(), true, terminals).installAt(level, grid);
    }

    private Result installAt(ServerLevel level, LineGrid grid) {
        BlockPos lo = root.offset(-1, 0, -1);
        BlockPos hi = root.offset(1, 3, 1);
        if (!level.getWorldBorder().isWithinBounds(lo) || !level.getWorldBorder().isWithinBounds(hi)
                || level.isOutsideBuildHeight(lo) || level.isOutsideBuildHeight(hi)) return Result.OCCUPIED;
        // Include one neighbour ring to keep neighbour updates inside already loaded chunks.
        if (!level.hasChunksAt(lo.offset(-1, 0, -1), hi.offset(1, 0, 1))) return Result.WAIT;
        if (station && terminals.stream().anyMatch(p -> !level.hasChunkAt(p))) return Result.WAIT;
        var available = terminals.stream().filter(p -> {
            if (station) return StationCableItem.isTerminal(level, p) && !grid.cables.containsKey(p);
            var node = grid.wires.get(p);
            return node != null && !node.broken && !node.shinkansen;
        }).toList();
        if (available.isEmpty()) return Result.DISCONNECTED;
        if (grid.feeds.containsKey(root)) return Result.OCCUPIED;
        for (BlockPos cell : BlockPos.betweenClosed(lo, hi)) {
            if (!level.isEmptyBlock(cell) || level.getBlockEntity(cell) != null) return Result.OCCUPIED;
        }
        if (!level.isUnobstructed(null, net.minecraft.world.phys.shapes.Shapes.create(
                new AABB(lo.getX(), lo.getY(), lo.getZ(), hi.getX() + 1, hi.getY() + 1, hi.getZ() + 1))))
            return Result.WAIT;
        if (!level.setBlock(root, RailBlocks.SUBSTATION.get().defaultBlockState(), Block.UPDATE_ALL))
            return Result.FAILED;
        var motor = root.west();
        boolean installed = false;
        boolean placedMotor = false;
        try {
            if (!(level.getBlockEntity(root) instanceof RailBlocks.PlantEntity plant)) return Result.FAILED;
            var part = RailBlocks.SUBSTATION_PART.get().defaultBlockState();
            for (int i = 0; i < SubstationPart.COUNT; i++) {
                if (!SubstationPart.occupied(i)) continue;
                var cell = SubstationPart.cell(root, i);
                if (!level.isEmptyBlock(cell) || !level.setBlock(cell, part.setValue(SubstationPart.PART, i),
                        Block.UPDATE_ALL)) return Result.FAILED;
            }
            var state = AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.EAST);
            placedMotor = level.isEmptyBlock(motor) && level.setBlock(motor, state, Block.UPDATE_ALL);
            if (!placedMotor || !(level.getBlockEntity(motor) instanceof CreativeMotorBlockEntity generator))
                return Result.FAILED;
            generator.generatedSpeed.setValue(station ? 16 : 256);
            plant.publish(level);
            var feed = grid.feeds.get(root);
            if (feed == null) return Result.FAILED;
            if (station) {
                // Pin this equipment-only source to its non-track position to disable AUTO pickup.
                feed.manual = root;
                for (var device : available) grid.cables.put(device, root);
            } else {
                feed.manual = available.getFirst();
                feed.bus = List.copyOf(available.subList(1, available.size()));
            }
            grid.invalidate();
            installed = true;
            return Result.INSTALLED;
        } finally {
            if (!installed) {
                if (placedMotor && level.getBlockState(motor).is(AllBlocks.CREATIVE_MOTOR.get()))
                    level.removeBlock(motor, false);
                // Normal root removal tears down just its own part cells.
                if (level.getBlockState(root).is(RailBlocks.SUBSTATION.get())) level.removeBlock(root, false);
            }
        }
    }
}
