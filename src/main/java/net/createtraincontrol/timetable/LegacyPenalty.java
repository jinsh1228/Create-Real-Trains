package net.createtraincontrol.timetable;

import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.DimensionPalette;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.observer.TrackObserver;
import com.simibubi.create.content.trains.signal.SignalPropagator;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** Optional cost for using a particular track. No authority over the route's permissibility. */
public final class LegacyPenalty extends TrackObserver {
    private static final ResourceLocation OLD = LegacyTimetable.HANDSET.withPath("penalty_anchor");
    public static final EdgePointType<LegacyPenalty> TYPE = EdgePointType.register(
        CreateTrainControl.location("legacy_penalty_anchor"), LegacyPenalty::new);
    private record Match(int version, boolean applies) {}
    private final Map<Train, Match> matches = new WeakHashMap<>();
    private int penalty = 50;
    private int activeTicks;

    /** Create looks up occupied observers by its own type. Check migrated observers during the train snapshot. */
    static void observe(Train train) {
        if (train.graph == null || train.occupiedObservers.isEmpty()) return;
        for (var id : train.occupiedObservers) {
            var marker = train.graph.getPoint(TYPE, id);
            if (marker != null && marker.applies(train)) marker.keepAlive(train);
        }
    }

    @Override
    public void keepAlive(Train train) {
        super.keepAlive(train);
        activeTicks = 20;
    }

    @Override
    public void tick(TrackGraph graph, boolean preTrains) {
        super.tick(graph, preTrains);
        if (preTrains && activeTicks > 0) activeTicks--;
    }

    boolean passing() { return activeTicks > 0; }


    /** Create indexes each point list by its type ID. Keep native records when both copies exist. */
    public static CompoundTag remap(CompoundTag source) {
        if (!source.contains(OLD.toString(), Tag.TAG_LIST) || ModList.get().isLoaded(OLD.getNamespace())
                || EdgePointType.TYPES.containsKey(OLD)) {
            return source;
        }
        var copy = source.copy();
        var points = copy.getList(TYPE.getId().toString(), Tag.TAG_COMPOUND);
        var ids = new HashSet<UUID>();
        for (Tag tag : points) {
            if (tag instanceof CompoundTag p && p.hasUUID("Id")) ids.add(p.getUUID("Id"));
        }
        for (Tag tag : copy.getList(OLD.toString(), Tag.TAG_COMPOUND)) {
            if (tag instanceof CompoundTag p && p.hasUUID("Id") && ids.add(p.getUUID("Id"))) points.add(p);
        }
        copy.put(TYPE.getId().toString(), points);
        return copy;
    }

    /** Edge data can still name the old point type on the first load. Attach both directions once. */
    public static void attachAll(TrackGraph graph) {
        for (var marker : graph.getPoints(TYPE)) {
            var nodes = marker.edgeLocation.map(graph::locateNode);
            if (nodes.getFirst() == null || nodes.getSecond() == null) continue;
            for (int i = 0; i < 2; i++) {
                var edge = graph.getConnectionsFrom(nodes.get(i == 0)).get(nodes.get(i != 0));
                if (edge != null && !edge.getEdgeData().getPoints().contains(marker)) {
                    edge.getEdgeData().addPoint(graph, marker);
                }
            }
        }
    }

    @Override
    public void read(CompoundTag tag, HolderLookup.Provider lookup, boolean migrating, DimensionPalette dimensions) {
        super.read(tag, lookup, migrating, dimensions);
        penalty = tag.contains("Penalty", Tag.TAG_INT) ? Math.clamp(tag.getInt("Penalty"), 0, 1000) : 50;
        activeTicks = Math.clamp(tag.getInt("ActiveTicks"), 0, 20);
        matches.clear();
    }

    @Override
    public void write(CompoundTag tag, HolderLookup.Provider lookup, DimensionPalette dimensions) {
        super.write(tag, lookup, dimensions);
        tag.putInt("Penalty", penalty);
        tag.putInt("ActiveTicks", activeTicks);
    }

    @Override
    public void setFilterAndNotify(Level level, ItemStack filter) {
        matches.clear();
        super.setFilterAndNotify(level, filter);
    }

    void update(Level level, int cost) {
        if (penalty == cost) return;
        penalty = cost;
        Create.RAILWAYS.markTracksDirty();
        var graph = Create.RAILWAYS.getGraph(level, edgeLocation.getFirst());
        if (graph == null) return;
        var nodes = edgeLocation.map(graph::locateNode);
        if (nodes.getFirst() == null || nodes.getSecond() == null) return;
        var edge = graph.getConnection(nodes);
        if (edge != null) SignalPropagator.notifyTrains(graph, edge);
    }

    public int cost(Train train) {
        return penalty > 0 && applies(train) ? penalty : 0;
    }

    private boolean applies(Train train) {
        if (getFilter().isEmpty()) return true;
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || getBlockEntityDimension() == null) return false;
        var level = server.getLevel(getBlockEntityDimension());
        if (level == null) return false;
        int version = 1;
        for (var carriage : train.carriages) {
            version = 31 * version + System.identityHashCode(carriage.storage);
            version = 31 * version + (carriage.storage == null ? 0 : carriage.storage.getVersion());
        }
        var known = matches.get(train);
        if (known == null || known.version() != version) {
            Boolean applies = hasCargo(level, train);
            if (applies == null) return false;
            known = new Match(version, applies);
            matches.put(train, known);
        }
        return known.applies();
    }

    /** Create can expose a carriage before its storage handlers are initialised. Retry on the next search. */
    private Boolean hasCargo(Level level, Train train) {
        boolean loading = false;
        for (var carriage : train.carriages) {
            if (carriage.storage == null) continue;
            net.neoforged.neoforge.items.IItemHandler items;
            net.neoforged.neoforge.fluids.capability.IFluidHandler fluids;
            try {
                items = carriage.storage.getAllItems();
                fluids = carriage.storage.getFluids();
            } catch (IllegalStateException loadingStorage) {
                loading = true;
                continue;
            }
            if (items != null) {
                for (int slot = 0; slot < items.getSlots(); slot++) {
                    var stack = items.extractItem(slot, 1, true);
                    if (!stack.isEmpty() && getFilter().test(level, stack)) return true;
                }
            }
            if (fluids != null) {
                for (int tank = 0; tank < fluids.getTanks(); tank++) {
                    var stack = fluids.getFluidInTank(tank);
                    if (!stack.isEmpty() && getFilter().test(level, stack)) return true;
                }
            }
        }
        return loading ? null : Boolean.FALSE;
    }
}
