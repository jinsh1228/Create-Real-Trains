package net.createtraincontrol.power;

import com.simibubi.create.content.trains.entity.*;
import java.util.*;
import java.util.function.IntUnaryOperator;
import net.createrealtrain.E5;
import net.createrealtrain.Shinkansen;
import net.createrealtrain.E235Power;
import net.createtraincontrol.train.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** All power queries are server-side. There are no chunk tickets or block lookups along the route. */
public final class RailPower {
    /** The two 25 kV systems share a voltage rating, with an independent frequency on every feed. */
    public static final int SHINKANSEN_VOLTS = 25_000;
    private static final Map<ServerLevel, LineGrid> GRIDS = new IdentityHashMap<>();
    private static final Set<Train> ACCOUNTED = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final SavedData.Factory<LineGrid> FACTORY = new SavedData.Factory<>(LineGrid::new, LineGrid::load);
    private RailPower() {}

    static LineGrid grid(ServerLevel level) {
        return GRIDS.computeIfAbsent(level, l -> l.getDataStorage().computeIfAbsent(FACTORY, "crt_catenary"));
    }

    public static void trackEdited() {
        StopZones.edited();
    }

    static void tick(ServerTickEvent.Post event) {
        RailBlocks.updateBalance();
        ACCOUNTED.clear();
        for (var level : event.getServer().getAllLevels()) {
            TrackWiring.tick(level);
            LineGrid g = grid(level);
            g.legacy.tick(level, g);
            g.stops.update(level, g);
            g.rebuild();
            g.settle();
            WireView.sync(level, g);
        }
    }

    static void broken(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getState().getBlock()
                instanceof com.simibubi.create.content.trains.track.ITrackBlock) {
            grid(level).cut(event.getPos());
        }
        if (event.getLevel() instanceof ServerLevel level) disconnectCable(level,event.getPos());
    }

    static void clear(ServerStoppedEvent event) {
        GRIDS.clear();
        ACCOUNTED.clear();
        WireView.clear();
        ContactArc.clear();
    }

    static void publish(ServerLevel level, BlockPos pos, int volts, boolean relay, double capacity) {
        grid(level).publish(pos, volts, relay, capacity);
    }

    public static boolean connectFeeder(ServerLevel level, BlockPos source, BlockPos rail) {
        if (source.equals(rail) || source.distSqr(rail) > 48 * 48 || !level.hasChunkAt(source)
                || !level.hasChunkAt(rail) || !(level.getBlockEntity(source) instanceof RailBlocks.PlantEntity plant)) return false;
        var g = grid(level);
        var node = g.wires.get(rail);
        if (node == null || node.broken) return false;
        plant.publish(level);
        g.feeds.get(source).manual = rail.immutable();
        g.feeds.get(source).bus = List.of();
        g.invalidate();
        return true;
    }

    public static boolean disconnectFeeder(ServerLevel level, BlockPos source) {
        if (!level.hasChunkAt(source) || !(level.getBlockEntity(source) instanceof RailBlocks.PlantEntity plant)) return false;
        plant.publish(level);
        var g = grid(level);
        var f = g.feeds.get(source);
        if (f.manual == null) return false;
        f.manual = null;
        f.bus = List.of();
        g.invalidate();
        return true;
    }

    static double load(ServerLevel level, BlockPos pos) {
        var f = grid(level).feeds.get(pos);
        return f == null ? 0 : Math.max(0, f.load + f.local);
    }

    static void remove(ServerLevel level, BlockPos pos) {
        var g = grid(level);
        if (g.feeds.remove(pos) != null) {
            g.cables.values().removeIf(pos::equals);
            g.invalidate();
        }
    }

    static String status(ServerLevel level, BlockPos pos) {
        var g = grid(level);
        g.rebuild();
        var f = g.feeds.get(pos);
        String terminal = f == null || f.tap == null || f.tap.broken ? " ×"
            : (f.manual == null ? "  AUTO " : "  → ") + f.tap.pos.toShortString();
        return Math.round(load(level, pos)) + " / " + (f != null && f.on() ? Math.round(f.parent.capacity) : 0) + " kW" + terminal;
    }

    public static boolean connectCable(ServerLevel level, BlockPos source, BlockPos device) {
        if (source.equals(device) || source.distSqr(device)>48*48 || !level.hasChunkAt(source) || !level.hasChunkAt(device)
                || !(level.getBlockEntity(source) instanceof RailBlocks.PlantEntity plant)
                || !StationCableItem.isTerminal(level, device)) return false;
        plant.publish(level);
        LineGrid g=grid(level);
        g.cables.put(device.immutable(),source.immutable());
        g.invalidate();
        return true;
    }

    public static boolean disconnectCable(ServerLevel level, BlockPos device) {
        var g=grid(level);
        if (g.cables.remove(device)==null) return false;
        g.invalidate();
        return true;
    }

    public static boolean stationSupply(Level level, BlockPos pos, double watts) {
        if (!(level instanceof ServerLevel server)) return false;
        var g = grid(server);
        g.rebuild();
        BlockPos pinned = g.cables.get(pos);
        LineGrid.Feed best = pinned == null ? null : g.feeds.get(pinned);
        if (pinned == null) {
            double closest = 32 * 32 + .01;
            for (var f : g.feeds.values()) {
                double d = pos.distSqr(f.pos);
                if (f.on() && d < closest) {
                    closest = d;
                    best = f;
                }
            }
        }
        if (best == null || !best.on() || best.parent.capacity < best.parent.next + Math.max(0, watts) / 1000) return false;
        best.parent.next += Math.max(0, watts) / 1000;
        return true;
    }

    record Pickup(ServerLevel level, LineGrid grid, LineGrid.Contact node, int car,
                  BlockPos customPos, Vec3 stripPoint, double height, boolean openCircuit) {
        Pickup(ServerLevel level, LineGrid grid, LineGrid.Contact node, int car,
               BlockPos customPos, Vec3 stripPoint, double height) {
            this(level, grid, node, car, customPos, stripPoint, height, false);
        }

        Pickup(ServerLevel level, LineGrid grid, LineGrid.Contact node, int car) {
            this(level, grid, node, car, null, null, node.height);
        }

        double voltage() { return openCircuit ? 0 : grid.voltage(node, level.getGameTime()); }

        // Place a discharge on the contact wire between samples, directly above the shoe.
        Vec3 contactPoint(Train train) {
            if (stripPoint != null) return stripPoint;
            var car = train.carriages.get(this.car).getDimensionalIfPresent(level.dimension());
            var entity = car == null ? null : car.entity.get();
            if (entity == null || entity.getContraption() == null
                    || !net.createrealtrain.E235Layout.isCar(entity.getContraption())) return node.wire;
            Vec3 shoe = entity.toGlobalVector(net.createrealtrain.E235Layout.point(entity.getContraption(),
                0, 0, net.createrealtrain.CatenaryContact.HEAD), 1);
            Vec3 best = node.wire;
            for (BlockPos adjacent : node.links) {
                var next = grid.wires.get(adjacent);
                if (next == null || next.broken) continue;
                int count = AirOverlap.paired(node, next) ? 2 : 1;
                for (int i = 0; i < count; i++) {
                    Vec3 start = AirOverlap.point(node, next, i == 1);
                    Vec3 span = AirOverlap.point(next, node, i == 1).subtract(start);
                    if (span.horizontalDistanceSqr() < 1e-8) continue;
                    Vec3 delta = shoe.subtract(start);
                    double along = (delta.x*span.x + delta.z*span.z) / span.horizontalDistanceSqr();
                    Vec3 onWire = start.add(span.scale(Math.clamp(along, 0, 1)));
                    double low = node.wire.y + (next.wire.y - node.wire.y) * Math.clamp(along, 0, 1);
                    if (onWire.y <= low + .015
                            && onWire.subtract(shoe).horizontalDistanceSqr() < best.subtract(shoe).horizontalDistanceSqr())
                        best = onWire;
                }
            }
            return best;
        }
    }

    private static Pickup sample(Train train, int index) {
        return sample(train, index, null);
    }

    private static Pickup sample(Train train, int index, TrainElectric.Collector mount) {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || train.graph == null || train.derailed || index < 0 || !server.isSameThread()) return null;
        var car = train.carriages.get(index);
        if (car.leadingBogey() == null) return null;
        var point = car.getLeadingPoint();
        if (point == null || point.edge == null || point.edge.isInterDimensional()) return null;
        var dim = point.edge.node1.getLocation().getDimension();
        var level = server.getLevel(dim);
        if (level == null) return null;
        var g = grid(level);
        g.rebuild();
        if (mount != null) return PantographPickup.sample(level, g, car, index, mount);
        Vec3 position = point.edge.getPosition(train.graph, point.position / Math.max(.001,point.edge.getLength())).add(0,.125,0);
        // Sample the moving collector strip in the shared vehicle coordinate system. In unloaded chunks only bogey data is available.
        if (E235Power.raised(train, index)) {
            var dimensional = car.getDimensionalIfPresent(dim);
            var entity = dimensional == null ? null : dimensional.entity.get();
            if (entity != null && !entity.isRemoved() && entity.getContraption()!=null && net.createrealtrain.E235Layout.isCar(entity.getContraption())) {
                var strip = entity.toGlobalVector(net.createrealtrain.E235Layout.point(entity.getContraption(),
                    0, 0, net.createrealtrain.CatenaryContact.HEAD),1);
                position = new Vec3(strip.x,strip.y-net.createrealtrain.E235Layout.RAIL_HEAD+.125,strip.z);
            } else if (Shinkansen.number(car) != 0) {
                position = E5.stripFromBogeys(car);
                if (position == null) return null;
            }
        }
        BlockPos p = BlockPos.containing(position);
        LineGrid.Contact node = g.wires.get(p);
        if (node == null) {
            double best = .64;
            for (var near : BlockPos.betweenClosed(p.offset(-1,-1,-1), p.offset(1,1,1))) {
                var candidate = g.wires.get(near);
                if (candidate == null) continue;
                double d = candidate.point.distanceToSqr(position);
                if (d < best) {
                    best = d;
                    node = candidate;
                }
            }
        }
        return node == null || node.broken ? null : new Pickup(level, g, node, index);
    }

    static boolean acceptsStockFeed(int key, LineGrid.Feed feed) {
        return acceptsStockVoltage(key, feed.nominal) && Shinkansen.n700(key) == feed.sixtyHz;
    }

    static boolean acceptsStockVoltage(int e5Car, int nominal) {
        return nominal == (e5Car > 0 ? SHINKANSEN_VOLTS : 1_500);
    }

    private static Pickup pickup(Train train, boolean starting) {
        if (train.graph == null || train.derailed) return null;
        var electric = TrainElectric.get(train);
        Pickup best = null;
        Pickup isolated = null;
        int liveRating = 0;
        for (int i = 0; i < train.carriages.size(); i++) {
            var car = train.carriages.get(i);
            if (car.leadingBogey() == null) continue;
            boolean beam = car.getLeadingPoint() != null && MonorailPower.isMonorail(car.getLeadingPoint().edge);
            boolean raised = E235Power.raised(train, i);
            if (!raised && !beam && !electric.pantographs.contains(i)) continue;
            int e5Car = Shinkansen.number(car);
            if (e5Car > 0 && !raised) continue;
            var mounts = electric.collectors(i);
            // Stock, monorail and legacy flag-only cars retain their existing sample.
            // All independent strips on a built carriage participate in the common bus.
            int count = beam || mounts.isEmpty() ? 1 : mounts.size();
            for (int shoe = 0; shoe < count; shoe++) {
                var p = sample(train, i, beam || mounts.isEmpty() ? null : mounts.get(shoe));
                if (p == null) continue;
                // A multi-system train can coast through a changeover. Its common bus may
                // not bridge two live nominal voltages with different raised collectors.
                if (p.node.feed != null && p.voltage() > 0) {
                    int rating = p.node.feed.nominal * (p.node.feed.sixtyHz ? -1 : 1);
                    if (liveRating != 0 && liveRating != rating) {
                        return new Pickup(p.level, p.grid, p.node, p.car, p.customPos, p.stripPoint, p.height, true);
                    }
                    liveRating = rating;
                }
                if (raised && p.node.shinkansen != (e5Car > 0)) {
                    continue;
                }
                // Compare the section rating, never its sagged voltage. Custom equipment stays multi-system.
                if (raised && p.node.feed != null && !acceptsStockFeed(e5Car, p.node.feed)) {
                    continue;
                }
                if (starting && (p.node.boundary || p.node.handover) && p.voltage() > 0 && Math.abs(train.speed) < .001
                        && (TrainMascon.session(train) != null || train.runtime == null
                            || train.runtime.getSchedule() == null || train.runtime.paused)) {
                    p.node.tripped = p.level.getGameTime() + 100;
                    if (RailBlocks.DAMAGE.get()) {
                        p.node.broken = true;
                        p.grid.invalidate();
                    }
                    var v = p.node.point;
                    ContactArc.emit(p.level, p.contactPoint(train), Vec3.ZERO, 2, 1);
                    for (var player : p.level.players()) {
                        if (player.position().distanceToSqr(v) < 128 * 128)
                            player.displayClientMessage(Component.translatable("message.create_real_trains.trip", e5Car > 0 ? Shinkansen.car(e5Car) : train.carriages.size() - i), true);
                    }
                }
                if (p.node.tripped > p.level.getGameTime()) isolated = p;
                if (best == null || best.voltage() < p.voltage()) best = p;
            }
        }
        // A still-raised tripped shoe locks out the common bus. Lowering that car releases the others.
        return isolated != null ? isolated : best;
    }

    public record Supply(boolean connected, double volts, double nominal) {}
    private static final Supply OFF = new Supply(false,0,0);

    public static Supply supply(Train train, boolean starting) {
        var p = pickup(train, starting);
        return p == null ? OFF : new Supply(true,p.voltage(),p.node.feed == null ? 0 : p.node.feed.nominal);
    }

    public static boolean wired(Train train) {
        return Double.isFinite(TrainElectric.get(train).voltageOverride) || pickup(train, false) != null;
    }

    public static double voltage(Train train) {
        double override = TrainElectric.get(train).voltageOverride;
        if (Double.isFinite(override)) return override;
        var p = pickup(train, false);
        return p == null ? 0 : p.voltage();
    }

    /** Optional documentation fixture. Exercises the same packet and renderer as a contact loss. */
    public static void photoArc(ServerLevel level) {
        if (System.getProperty("createtraincontrol.docShots") == null) return;
        for (Train train : com.simibubi.create.Create.RAILWAYS.trains.values()) {
            if (train.carriages.size() != 3 || !net.createrealtrain.E235Power.raised(train, 1)) continue;
            var p = sample(train, 1);
            if (p == null || p.level != level || p.voltage() <= 0) continue;
            var position = p.contactPoint(train);
            com.mojang.logging.LogUtils.getLogger().info("DOC SHOTS arc at {}, voltage={} V", position, p.voltage());
            var weather=ContactArc.weather(level,BlockPos.containing(position),false);
            if (weather==ContactArc.Weather.SNOW) ContactArc.collector(train,p,5,1);
            else ContactArc.emit(p.level, position, new Vec3(0, 0, -1.3), 1, 1);
            return;
        }
    }

    public static double nominal(Train train) {
        double override = TrainElectric.get(train).nominalOverride;
        if (Double.isFinite(override)) return override;
        var p = pickup(train, false);
        return p == null || p.node.feed == null ? 0 : p.node.feed.nominal;
    }

    public static double height(CarriageContraptionEntity car) {
        var c = car.getCarriage();
        if (c == null || c.train == null) return 0;
        var p = sample(c.train, c.train.carriages.indexOf(c));
        return p == null ? 0 : p.node.height;
    }

    /** Physical extension from this block's bottom centre. A dead wire can still touch the shoe. */
    public static double height(CarriageContraptionEntity car, BlockPos local) {
        var c = car.getCarriage();
        if (c == null || c.train == null || car.level().isClientSide()) return 0;
        int index = c.train.carriages.indexOf(c);
        for (var mount : TrainElectric.get(c.train).collectors(index)) {
            if (!mount.local().equals(local)) continue;
            var p = sample(c.train, index, mount);
            return p == null ? 0 : p.height;
        }
        return 0;
    }

    public static void demand(Train train, double kw) {
        if (!Double.isFinite(kw) || !ACCOUNTED.add(train)) return;
        var p = pickup(train, false);
        ContactArc.sample(train,p,kw);
        if (p != null && p.voltage() > 0) p.node.feed.next += kw;
    }

    public static BlockPos testLine(ServerLevel level, BlockPos rail, int start, int end, int height, double volts) {
        return testLine(level, rail, start, end, z -> height, volts);
    }

    public static BlockPos testLine(ServerLevel level, BlockPos rail, int start, int end, IntUnaryOperator height, double volts) {
        List<BlockPos> rails = new ArrayList<>();
        for (int z = start; z <= end; z++) rails.add(rail.offset(0, 0, z));
        return fixture(level, rails, height, rail.offset(3,0,0), volts);
    }

    public static BlockPos testPath(ServerLevel level, List<BlockPos> rails, int height, double volts) {
        return fixture(level, rails, z -> height, rails.getFirst().offset(3,0,0), volts);
    }

    private static BlockPos fixture(ServerLevel level, List<BlockPos> rails, IntUnaryOperator height, BlockPos supply, double volts) {
        var g = grid(level);
        LineGrid.Contact last = null;
        int i = 0;
        for (BlockPos rail : rails) {
            var n = g.put(rail, Vec3.atBottomCenterOf(rail).add(0,.125,0), height.applyAsInt(rail.getZ()), false,
                i++ % RailBlocks.SPACING.get() == 0);
            n.shinkansen = volts == SHINKANSEN_VOLTS;
            g.join(last, n);
            last = n;
        }
        g.publish(supply, volts > 0 ? (int)volts : 1500, false, volts > 0 ? 100000 : 0);
        g.feeds.get(supply).fixture = true;
        return supply;
    }

    public static void clearTestPath(ServerLevel level, BlockPos supply, List<BlockPos> rails) {
        remove(level, supply);
        rails.forEach(grid(level)::cut);
    }

    public static boolean setVoltage(ServerLevel level, BlockPos supply, double volts) {
        var g = grid(level);
        var f = g.feeds.get(supply);
        if (f == null || !Double.isFinite(volts) || volts < 0) return false;
        g.publish(supply, volts > 0 ? (int)volts : f.nominal, false, volts > 0 ? 100000 : 0);
        g.feeds.get(supply).fixture = true;
        return true;
    }
}
