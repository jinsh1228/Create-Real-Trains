package net.createtraincontrol.train;

import com.simibubi.create.content.trains.graph.DimensionPalette;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.signal.SingleBlockEntityEdgePoint;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

/** Directed entrance. A redstone hold survives an unloaded signal box. Reservations do not survive a server restart. */
public final class RoutePoint extends SingleBlockEntityEdgePoint {
    private volatile boolean held = true;
    private TrackGraph network;

    public boolean held() {
        return held;
    }

    public void hold(boolean stop) {
        held = stop;
    }

    @Override
    public void tick(TrackGraph graph, boolean preTrains) {
        network = graph;
    }

    public int indication() {
        return network == null ? 0 : Interlocking.indication(network, this);
    }

    public int lamps() {
        return network == null ? 0 : Interlocking.aspect(network, this);
    }

    @Override
    public void read(CompoundTag tag, HolderLookup.Provider registries, boolean migration, DimensionPalette dimensions) {
        super.read(tag, registries, migration, dimensions);
        held = !tag.getBoolean("RouteEnabled");
    }

    @Override
    public void write(CompoundTag tag, HolderLookup.Provider registries, DimensionPalette dimensions) {
        super.write(tag, registries, dimensions);
        tag.putBoolean("RouteEnabled", !held);
    }
}
