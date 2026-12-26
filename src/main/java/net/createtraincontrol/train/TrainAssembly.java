package net.createtraincontrol.train;

import net.createrealtrain.N700S;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.createtraincontrol.power.RailBlocks;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.DimensionPalette;
import net.createtraincontrol.block.UnderfloorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/** Immutable assembly measurements, including the power tables used during driving. */
public record TrainAssembly(List<Car> cars, TrainPerformance performance, double ratedElectric, double efficiency, boolean valid, String massSource) {
    /** {@code releaseSound} is the brake release sound its compressors choose, empty without a compressor. */
    public record Car(double kilograms, int diesels, int ownDiesels, int motors, int gto, int igbt, int sic, int ats, int compressors, int resistors, String soundProfile,
        String releaseSound) {
        public Car(double kilograms, int diesels, int ownDiesels, int motors, int gto, int igbt, int sic, int ats, int compressors, int resistors, String soundProfile) {
            this(kilograms, diesels, ownDiesels, motors, gto, igbt, sic, ats, compressors, resistors, soundProfile,
                compressors > 0 ? net.createtraincontrol.train.sound.BrakeReleaseSounds.E235 : "");
        }

        public Car(double kilograms, int diesels, int ownDiesels, int motors, int gto, int igbt, int sic, int ats, int compressors, String soundProfile) {
            this(kilograms, diesels, ownDiesels, motors, gto, igbt, sic, ats, compressors, 0, soundProfile);
        }

        public Car(double kilograms, int diesels, int ownDiesels, int motors, int gto, int igbt, int sic, int ats, String soundProfile) {
            this(kilograms, diesels, ownDiesels, motors, gto, igbt, sic, ats, 0, soundProfile);
        }

        public Car(double kilograms, int diesels, int ownDiesels, int motors, int gto, int igbt, int sic) {
            this(kilograms, diesels, ownDiesels, motors, gto, igbt, sic, 0, net.createtraincontrol.train.sound.VvvfVariants.defaultFor(gto, igbt, sic));
        }

        public Car(double kilograms, int diesels, int ownDiesels, int motors, int gto, int igbt) {
            this(kilograms, diesels, ownDiesels, motors, gto, igbt, 0);
        }

        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putDouble("Mass", kilograms);
            tag.putString("SoundProfile", soundProfile);
            tag.putString("ReleaseSound", releaseSound);
            tag.putIntArray("Equipment", new int[] {diesels, ownDiesels, motors, gto, igbt, sic, ats, compressors, resistors});
            return tag;
        }

        static Car load(CompoundTag tag) {
            int[] counts = tag.getIntArray("Equipment");
            double mass = tag.getDouble("Mass");
            if (counts.length < 5 || counts.length > 9 || !Double.isFinite(mass) || mass < 0) {
                throw new IllegalArgumentException("Invalid assembled carriage measurement");
            }
            for (int count : counts) {
                if (count < 0 || count > 65_536) {
                    throw new IllegalArgumentException("Invalid assembled equipment count");
                }
            }
            // Tables saved before SiC drives or ATS units existed are shorter.
            int sic = counts.length > 5 ? counts[5] : 0;
            String fallback = net.createtraincontrol.train.sound.VvvfVariants.defaultFor(counts[3], counts[4], sic);
            String profile = net.createtraincontrol.train.sound.VvvfVariants.canonical(tag.getString("SoundProfile"));
            if (!net.createtraincontrol.train.sound.VvvfVariants.ALL.contains(profile)
                || !net.createtraincontrol.train.sound.VvvfVariants.generation(profile).equals(fallback)) {
                profile = fallback;
            }
            int compressors = counts.length > 7 ? counts[7] : 0;
            String release = compressors > 0 ? net.createtraincontrol.train.sound.BrakeReleaseSounds.normalize(tag.getString("ReleaseSound")) : "";
            return new Car(mass, counts[0], counts[1], counts[2], counts[3], counts[4], sic, counts.length > 6 ? counts[6] : 0,
                compressors, counts.length > 8 ? counts[8] : 0, profile, release);
        }
    }

    public static TrainAssembly capture(ServerLevel level, Train train) {
        var cars = new ArrayList<Car>();
        boolean valid = true;
        for (Carriage carriage : train.carriages) {
            try {
                var body = body(level, carriage);
                var measured = measure(level, body.blocks());
                TrainElectric.capture(carriage, body.blocks(), body.assembly());
                cars.add(measured);
            } catch (RuntimeException | LinkageError failure) {
                org.slf4j.LoggerFactory.getLogger(TrainAssembly.class).warn("Cannot measure train {} at assembly; traction remains disabled until reassembly", train.id, failure);
                cars.add(new Car(0, 0, 0, 0, 0, 0));
                valid = false;
            }
        }
        TrainElectric.get(train).scan(train);
        int diesel = 0, motor = 0, gto = 0, igbt = 0, sic = 0, resistors = 0;
        double mass = 0;
        for (var car : cars) {
            diesel += car.diesels();
            motor += car.motors();
            gto += car.gto();
            igbt += car.igbt();
            sic += car.sic();
            resistors += car.resistors();
            mass += car.kilograms();
        }
        int controllers = gto + igbt + sic + resistors;
        double capacity = gto * UnderfloorKind.GTO.watts + igbt * UnderfloorKind.IGBT.watts + sic * UnderfloorKind.SIC.watts
            + resistors * UnderfloorKind.RESISTOR.watts;
        double input = gto * UnderfloorKind.GTO.watts / UnderfloorKind.GTO.efficiency
            + igbt * UnderfloorKind.IGBT.watts / UnderfloorKind.IGBT.efficiency + sic * UnderfloorKind.SIC.watts / UnderfloorKind.SIC.efficiency
            + resistors * UnderfloorKind.RESISTOR.watts / UnderfloorKind.RESISTOR.efficiency;
        double electric = controllers == 0 ? motor * 200_000d : Math.min(motor * 500_000d, capacity);
        double efficiency = controllers == 0 ? .8 : capacity / input;
        TrainAssembly assembly = new TrainAssembly(List.copyOf(cars), TrainPerformance.assemble(mass, valid ? diesel * UnderfloorKind.DIESEL.watts + electric : 0),
            valid ? electric : 0, efficiency, valid, TrainMass.source());
        if (net.createrealtrain.E235Formation.isStock(train) && assembly.valid() && assembly.ratedElectric() > 0) {
            if (N700S.is(train)) {
                // A rescue train tows the full mass, with only the first unit supplying traction.
                boolean rescue = net.createrealtrain.E5Coupling.jRescue(train);
                int motors = rescue ? cars.stream().limit(net.createrealtrain.E5Coupling.J_UNIT).mapToInt(Car::motors).sum() : motor;
                double watts = (double) motors * N700S.MOTOR_WATTS;
                int limit = rescue ? net.createrealtrain.E5Coupling.J_RESCUE_KMH : N700S.limit(train);
                var table = TrainPerformance.assemble(mass, watts, cars.size(), limit, N700S.START * 400);
                return new TrainAssembly(assembly.cars(), table, watts, efficiency, true, "N700S");
            }
            if (net.createrealtrain.E5.is(train)) {
                double watts = (double) motor * net.createrealtrain.E5.MOTOR_WATTS;
                return new TrainAssembly(assembly.cars(), TrainPerformance.assemble(mass, watts, cars.size()),
                    watts, efficiency, true, "E5");
            }
            if (net.createrealtrain.Seibu2071.is(train)) {
                double watts = assembly.cars().stream().filter(car -> car.motors() > 0).count() * net.createrealtrain.Seibu2071.WATTS_PER_CAR;
                return net.createrealtrain.E235Drive.rated(assembly, watts, net.createrealtrain.Seibu2071.MAX_SPEED, net.createrealtrain.Seibu2071.ACCELERATION);
            }
            return net.createrealtrain.E235Drive.rated(assembly, assembly.ratedElectric(), 160);
        }
        return assembly;
    }

    private static Car measure(ServerLevel level, Map<BlockPos, StructureBlockInfo> blocks) {
        if (blocks.size() > 65_536) {
            throw new IllegalArgumentException("Train assembly exceeds the 65536-block measurement limit");
        }
        double mass = 0;
        String soundProfile = "";
        String releaseSound = "";
        int diesel = 0, own = 0, motor = 0, gto = 0, igbt = 0, sic = 0, ats = 0, compressors = 0, resistors = 0;
        var view = new TrainMass.View(level, blocks);
        record Key(net.minecraft.world.level.block.state.BlockState state, CompoundTag data) { }
        var measured = new HashMap<Key, Double>();
        for (var info : blocks.values()) {
            // No-data block states are especially common in carriage walls and floors.
            var key = new Key(info.state(), info.nbt());
            mass += measured.computeIfAbsent(key, k -> TrainMass.block(view, info));
            var state = info.state();
            if (state.getBlock() instanceof UnderfloorBlock block) {
                String selected = net.createtraincontrol.train.sound.VvvfVariants.normalize(block.kind,
                    info.nbt() == null ? "" : info.nbt().getString("SoundProfile"));
                if (block.kind == UnderfloorKind.COMPRESSOR) {
                    // Compressors that disagree: the first id in order, so the choice does not depend on block order.
                    releaseSound = releaseSound.isEmpty() || selected.compareTo(releaseSound) < 0 ? selected : releaseSound;
                } else {
                    soundProfile = net.createtraincontrol.train.sound.VvvfVariants.choose(soundProfile, selected);
                }
                switch (block.kind) {
                    case DIESEL -> {
                        diesel++;
                        own++;
                    }
                    case GTO -> gto++;
                    case IGBT -> igbt++;
                    case SIC -> sic++;
                    case MOTOR -> motor++;
                    case ATS -> ats++;
                    case COMPRESSOR -> compressors++;
                    case RESISTOR -> resistors++;
                    default -> { }
                }
            } else if (state.is(RailBlocks.MOTOR.get())) {
                motor++;
            } else if (BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals("createdieselgenerators:diesel_engine")) {
                diesel++;
            }
        }
        Car measuredCar = new Car(mass, diesel, own, motor, gto, igbt, sic, ats, compressors, resistors, soundProfile, releaseSound);
        var marker = net.createrealtrain.E235Layout.findBody(blocks);
        if (marker == null) {
            return measuredCar;
        }
        if (net.createrealtrain.E235Layout.isTrailer(marker.nbt())) {
            return new Car(28_000, 0, 0, 0, 0, 0, 0, 0, 0, 0, "", "");
        }
        boolean isMotor = marker.nbt() != null && marker.nbt().getBoolean("MotorCoach");
        int j = N700S.number(marker.nbt());
        if (j != 0) {
            // H-set gross figure used for J13. Axle loading, compressor allocation estimated.
            return new Car(isMotor ? 44_000 : 42_000, 0, 0, isMotor ? 4 : 0, 0, 0, isMotor ? 2 : 0,
                isMotor ? 0 : 1, j == 2 || j == 6 || j == 11 || j == 15 ? 1 : 0, 0, isMotor ? "sic" : "", "");
        }
        int e5 = net.createrealtrain.E5.number(marker.nbt());
        if (e5 != 0) {
            // 453.5 tonnes for the ten-car set. Distribution between cars is estimated.
            return new Car(isMotor ? 46_000 : 42_750, 0, 0, isMotor ? 4 : 0, 0, isMotor ? 2 : 0,
                0, isMotor ? 0 : 1, e5 == 2 || e5 == 5 || e5 == 8 ? 1 : 0, 0, isMotor ? "igbt" : "", "");
        }
        if (net.createrealtrain.Seibu2071.number(marker.nbt()) != 0) {
            return new Car(isMotor ? 40_000 : 29_000, 0, 0, isMotor ? 4 : 0, 0, 0, 0, isMotor ? 0 : 1, 0, 0, "", "");
        }
        return new Car(measuredCar.kilograms(), measuredCar.diesels(), measuredCar.ownDiesels(),
            isMotor ? Math.max(1, measuredCar.motors()) : measuredCar.motors(),
            measuredCar.gto(), measuredCar.igbt(), isMotor ? 1 : 0, isMotor ? 0 : 1,
            measuredCar.compressors(), measuredCar.resistors(),
            isMotor ? "mitsubishi_sic" : measuredCar.soundProfile(), measuredCar.releaseSound());
    }

    /** Share of the rated electric output behind inverters; resistance controllers cannot regenerate. */
    public double regenShare() {
        double inverters = 0, resistors = 0;
        for (var car : cars) {
            inverters += car.gto() * UnderfloorKind.GTO.watts + car.igbt() * UnderfloorKind.IGBT.watts + car.sic() * UnderfloorKind.SIC.watts;
            resistors += car.resistors() * UnderfloorKind.RESISTOR.watts;
        }
        return inverters + resistors == 0 ? 1 : inverters / (inverters + resistors);
    }

    record Body(Map<BlockPos, StructureBlockInfo> blocks, Direction assembly) {}

    static Body body(ServerLevel level, Carriage carriage) {
        for (var dimension : carriage.getPresentDimensions()) {
            var dce = carriage.getDimensionalIfPresent(dimension);
            var entity = dce == null ? null : dce.entity.get();
            if (entity != null && entity.getContraption() != null) {
                return new Body(entity.getContraption().getBlocks(), entity.getInitialOrientation().getCounterClockWise());
            }
        }
        // Existing unloaded trains migrate once, using their saved structure without loading chunks.
        var saved = carriage.write(new DimensionPalette(), level.registryAccess()).getCompound("Entity").getCompound("Contraption");
        var data = saved.getCompound("Blocks");
        var palette = data.getList("Palette", Tag.TAG_COMPOUND);
        var entries = data.getList("BlockList", Tag.TAG_COMPOUND);
        if (palette.size() > 65_536 || entries.size() > 65_536) {
            throw new IllegalArgumentException("Saved train exceeds the measurement limit");
        }
        var states = new ArrayList<net.minecraft.world.level.block.state.BlockState>();
        for (int i = 0; i < palette.size(); i++) {
            states.add(NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), palette.getCompound(i)));
        }
        var blocks = new HashMap<BlockPos, StructureBlockInfo>();
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.getCompound(i);
            int index = entry.getInt("State");
            if (index < 0 || index >= states.size()) {
                throw new IllegalArgumentException("Invalid saved train palette index");
            }
            var pos = BlockPos.of(entry.getLong("Pos"));
            blocks.put(pos, new StructureBlockInfo(pos, states.get(index), entry.contains("Data") ? entry.getCompound("Data") : null));
        }
        Direction direction = Direction.byName(saved.getString("AssemblyDirection").toLowerCase(java.util.Locale.ROOT));
        return new Body(blocks, direction == null || !direction.getAxis().isHorizontal() ? Direction.NORTH : direction);
    }

    /** The release sound of the leading car that has a compressor; the E235's for a train without one. */
    public String releaseSound() {
        return cars.stream().map(Car::releaseSound).filter(id -> !id.isEmpty()).findFirst()
            .orElse(net.createtraincontrol.train.sound.BrakeReleaseSounds.E235);
    }

    public String soundProfile() {
        String selected = "";
        for (var car : cars) {
            selected = net.createtraincontrol.train.sound.VvvfVariants.choose(selected, car.soundProfile());
        }
        if (selected.isEmpty() && cars.stream().anyMatch(car -> car.resistors() > 0)
            && cars.stream().noneMatch(car -> car.gto() + car.igbt() + car.sic() > 0)) {
            return net.createtraincontrol.train.sound.VvvfVariants.RESISTANCE;
        }
        return selected;
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        var entries = new ListTag();
        cars.forEach(car -> entries.add(car.save()));
        tag.put("Cars", entries);
        tag.put("Performance", performance.save());
        tag.putDouble("Electric", ratedElectric);
        tag.putDouble("Efficiency", efficiency);
        tag.putBoolean("Valid", valid);
        tag.putString("MassSource", massSource);
        return tag;
    }

    public static TrainAssembly load(CompoundTag tag) {
        double watts = tag.getDouble("Electric"), efficiency = tag.getDouble("Efficiency");
        if (!Double.isFinite(watts) || watts < 0 || !Double.isFinite(efficiency) || efficiency <= 0 || efficiency > 1) {
            throw new IllegalArgumentException("Invalid saved train rating");
        }
        var cars = new ArrayList<Car>();
        var entries = tag.getList("Cars", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            cars.add(Car.load(entries.getCompound(i)));
        }
        return new TrainAssembly(List.copyOf(cars), TrainPerformance.load(tag.getCompound("Performance")), watts, efficiency,
            tag.getBoolean("Valid"), tag.getString("MassSource"));
    }
}
