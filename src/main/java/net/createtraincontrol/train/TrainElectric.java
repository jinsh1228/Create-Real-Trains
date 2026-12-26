package net.createtraincontrol.train;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.WeakHashMap;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createtraincontrol.power.PantographBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import net.createrealtrain.E235Variant;
import net.createrealtrain.N700S;
import net.createtraincontrol.power.RailPower;

/** Per-train traction bus. Mounted storage and bogey NBT remain the persistent owners. */
public final class TrainElectric {
    public static final int CHARGE_TICKS = 1200;
    public static final int DISCHARGE_TICKS = 1200;
    public static final int MIN_VOLTAGE = 1900;
    private static final String COLLECTOR = "CRTCollector";
    private static final String MOUNTS = "CRTCollectorMounts";
    public record Collector(BlockPos local, Direction facing, Direction assembly) {}
    private final Map<Integer, List<Collector>> mounts = new HashMap<>();
    private static final WeakHashMap<Train, TrainElectric> BUSES = new WeakHashMap<>();

    public final List<Integer> pantographs = new ArrayList<>();
    public boolean hasCreativeSource;
    public int accumulators;
    public double accumulatorCharge;
    /** Synthetic supply for isolated test rigs that have no physical track. Never serialized. */
    public double voltageOverride = Double.NaN;
    public double nominalOverride = Double.NaN;
    private int reserveUnits;
    private List<TrainBatteryStorage> mounted = List.of();

    private TrainElectric(Train train) {
        scan(train);
    }

    public static synchronized TrainElectric get(Train train) {
        return BUSES.computeIfAbsent(train, TrainElectric::new);
    }

    static synchronized void clear() {
        BUSES.clear();
    }

    /** A switch on a moving train must also change what is used after it leaves entity range. */
    public static void invalidate(CarriageContraptionEntity car) {
        var carriage = car.getCarriage();
        if (car.level().isClientSide() || carriage == null || carriage.train == null || car.getContraption() == null) return;
        capture(carriage, car.getContraption().getBlocks(), car.getInitialOrientation().getCounterClockWise());
        get(carriage.train).scan(carriage.train);
        com.simibubi.create.Create.RAILWAYS.markTracksDirty();
    }

    static void capture(Carriage car, Map<BlockPos, StructureBlockInfo> blocks, Direction assembly) {
        var bogey = car.leadingBogey();
        if (bogey == null || bogey.bogeyData == null) return;
        var list = new ListTag();
        for (var entry : blocks.entrySet()) {
            var state = entry.getValue().state();
            if (!PantographBlock.enabled(state)) continue;
            var mount = new CompoundTag();
            mount.putLong("Pos", entry.getKey().asLong());
            mount.putByte("Facing", (byte) state.getValue(PantographBlock.FACING).get2DDataValue());
            mount.putByte("Assembly", (byte) assembly.get2DDataValue());
            list.add(mount);
        }
        if (list.isEmpty() && !bogey.bogeyData.contains(COLLECTOR) && !bogey.bogeyData.contains(MOUNTS)) return;
        // A fresh bogey can still share the style's default tag with every car.
        var data = bogey.bogeyData.copy();
        if (list.isEmpty()) {
            data.remove(COLLECTOR);
            data.remove(MOUNTS);
        } else {
            data.putBoolean(COLLECTOR, true);
            data.put(MOUNTS, list);
        }
        bogey.bogeyData = data;
    }

    public List<Collector> collectors(int index) {
        return mounts.getOrDefault(index, List.of());
    }

    void scan(Train train) {
        pantographs.clear();
        mounts.clear();
        for (int i = 0; i < train.carriages.size(); ++i) {
            var car = train.carriages.get(i);
            var bogey = car.leadingBogey();
            if (bogey == null || bogey.bogeyData == null || !bogey.bogeyData.getBoolean(COLLECTOR)) continue;
            if (!bogey.bogeyData.contains(MOUNTS)) {
                // Migrate trains saved with just the old per-car flag, without loading their chunks.
                var server = ServerLifecycleHooks.getCurrentServer();
                if (server != null && server.isSameThread()) {
                    try {
                        var body = TrainAssembly.body(server.overworld(), car);
                        if (!body.blocks().isEmpty()) capture(car, body.blocks(), body.assembly());
                    } catch (RuntimeException failure) {
                        org.slf4j.LoggerFactory.getLogger(TrainElectric.class).warn("Cannot read collector mounts of train {}", train.id, failure);
                    }
                }
                if (!bogey.bogeyData.getBoolean(COLLECTOR)) continue;
            }
            pantographs.add(i);
            var data = bogey.bogeyData.getList(MOUNTS, Tag.TAG_COMPOUND);
            var active = new ArrayList<Collector>();
            for (int j = 0; j < data.size(); j++) {
                var tag = data.getCompound(j);
                active.add(new Collector(BlockPos.of(tag.getLong("Pos")), Direction.from2DDataValue(tag.getByte("Facing")),
                    Direction.from2DDataValue(tag.getByte("Assembly"))));
            }
            mounts.put(i, List.copyOf(active));
        }
    }

    void mount(List<TrainBatteryStorage> batteries) {
        if (mounted.equals(batteries)) return;
        double reserve = reserveUnits > 0 && accumulators > 0 ? reserveUnits * Math.clamp(accumulatorCharge / accumulators, 0, 1) : 0;
        mounted = List.copyOf(batteries);
        accumulators = mounted.size() + reserveUnits;
        accumulatorCharge = mounted.stream().mapToDouble(TrainBatteryStorage::charge).sum() + reserve;
    }

    public void updateReserve(Train train) {
        int requested = N700S.batteryRunning(train) ? N700S.BATTERY_UNITS : E235Variant.running(train) ? 1 : 0;
        if (requested == reserveUnits) return;
        if (reserveUnits > 0) {
            double fraction = TrainBatteryStorage.fraction(train);
            accumulators = Math.max(0, accumulators - reserveUnits);
            accumulatorCharge = fraction * accumulators;
        }
        if (requested > 0) {
            accumulators += requested;
            accumulatorCharge += requested * (requested == 1 ? E235Variant.charge(train) : N700S.batteryCharge(train));
        }
        reserveUnits = requested;
    }

    void saveReserve(Train train, double fraction) {
        if (reserveUnits == 1) E235Variant.charge(train, fraction);
        else if (reserveUnits == N700S.BATTERY_UNITS) N700S.saveBattery(train, fraction);
    }

    public static double nominal(Train train) {
        double override = get(train).nominalOverride;
        if (Double.isFinite(override) && override > 0) return override;
        double nominal = RailPower.nominal(train);
        return Double.isFinite(nominal) && nominal > 0 ? nominal : TractionConfig.NOMINAL_VOLTAGE.get();
    }

    static double cutoff(double nominal) {
        return nominal * MIN_VOLTAGE / 3000d;
    }

    public static boolean live(Train train, double voltage) {
        return Double.isFinite(voltage) && voltage > 0 && voltage > cutoff(nominal(train));
    }
}
