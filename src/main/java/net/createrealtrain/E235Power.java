package net.createrealtrain;

import com.george_vi.electroenergetics.CEERegistries;
import com.george_vi.electroenergetics.CEEElectricTrainSoundTypes;
import com.george_vi.electroenergetics.config.CEEConfigs;
import com.george_vi.electroenergetics.content.railway_electrification.pantograph.PantographType;
import com.george_vi.electroenergetics.content.railway_electrification.pantograph.TrainPantographEntry;
import com.george_vi.electroenergetics.mixin_interfaces.ICEETrainExtension;
import com.george_vi.electroenergetics.mixin_interfaces.IPantographList;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.CarriageContraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import net.createtraincontrol.registry.CTTrains;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;

public final class E235Power {
    private static final DeferredRegister<PantographType> TYPES = DeferredRegister.create(CEERegistries.PANTOGRAPH_TYPE.key(), "create_real_trains");
    // Retain CEE's small contact tolerance. The PS33H probe can move up to a higher contact wire.
    private static final java.util.function.Supplier<PantographType> COLLECTOR = TYPES.register("ps33h", () -> new PantographType(2.15f,.14f,.07f,.60f));
    private static final java.util.function.Supplier<PantographType> PT7116 = TYPES.register("pt7116",
        () -> new PantographType(1.45f,.14f,.07f,.65f));
    private static final BlockPos COLLECTOR_BASE = new BlockPos(0,4,17);
    private static final BlockPos SEIBU_BASE = new BlockPos(0,4,1);

    private E235Power() {}

    static void register(IEventBus bus) { TYPES.register(bus); }

    public static boolean isPS33(PantographType type) { return type == COLLECTOR.get(); }

    static void setup(CarriageContraption car, boolean motor, int number) {
        var electrical = (IPantographList)car;
        electrical.electroEnergetics$setElectricMotor(motor);
        if (hasCollector(motor,number)) electrical.electroEnergetics$setPantographList(new ArrayList<>(List.of(collector(number))));
    }

    private static boolean hasCollector(boolean motor,int number) {
        return motor && (number==0 || Seibu2071.hasPantograph(number));
    }

    public static boolean carriesPS33(int length,int car) {
        return length!=11 || car==3 || car==6 || car==9;
    }

    // Motor coaches paired with PS33H cars in the 11-car set. Short custom formations
    // have no prescribed car numbers, so use the first DT80 and then every third motor.
    public static boolean compressorCar(Train train, int index) {
        var cars = train.carriages;
        if (!E235Formation.isE235Motor(cars.get(index))) return false;
        if (cars.size() == 11) {
            int number = cars.size() - index;
            return number == 2 || number == 5 || number == 8;
        }
        int preceding = 0;
        for (int i = 0; i < index; ++i) if (E235Formation.isE235Motor(cars.get(i))) preceding++;
        return preceding % 3 == 0;
    }

    /** The prefab contains no separate CTCS compressor block. Supply the missing count on
     * newly assembled and previously saved trains, leaving CTCS in charge of pressure and power. */
    public static void bindCompressors(Train train, net.createtraincontrol.train.TrainTraction.State state) {
        if (state.compressors != 0 || !E235Formation.isE235(train)) return;
        for (int i = 0; i < train.carriages.size(); i++) {
            if (compressorCar(train, i)) state.compressors++;
        }
    }

    private static boolean installed(Train train, int index) {
        var car=train.carriages.get(index);
        int number=Seibu2071.number(car);
        return hasCollector(car.leadingBogey().bogeyData.getBoolean("E235MotorCoach"),number)
            && (number!=0 || carriesPS33(train.carriages.size(),train.carriages.size()-index));
    }

    private static TrainPantographEntry collector(int number) {
        var base=number==0 ? COLLECTOR_BASE : SEIBU_BASE;
        return new TrainPantographEntry(base,base.rotate(Rotation.CLOCKWISE_90),number==0 ? COLLECTOR.get() : PT7116.get(),true,true);
    }

    static void refresh(Train train) {
        var extension = (ICEETrainExtension)train;
        var data = extension.getElectricTrainData();
        E235Variant.stop(train);
        data.hasCreativeSource = false;
        data.accumulators = 0;
        data.accumulatorCharge = 0;
        var collectors = new ArrayList<TrainPantographEntry>();
        boolean raised=data.pantographs.isEmpty() || data.pantographs.stream().anyMatch(p -> p.active);
        for (int i=0;i<train.carriages.size();i++) {
            var car=train.carriages.get(i);
            var electrical = (IPantographList)car;
            var motor = car.leadingBogey().bogeyData.getBoolean("E235MotorCoach");
            electrical.electroEnergetics$setElectricMotor(motor);
            int number=Seibu2071.number(car);
            if (installed(train,i)) {
                if (electrical.electroEnergetics$getPantographList().isEmpty()) {
                    var entry=collector(number);
                    entry.active=raised;
                    electrical.electroEnergetics$setPantographList(new ArrayList<>(List.of(entry)));
                }
                collectors.addAll(electrical.electroEnergetics$getPantographList());
            } else if (!electrical.electroEnergetics$getPantographList().isEmpty()) {
                electrical.electroEnergetics$setPantographList(new ArrayList<>());
            }
        }
        data.pantographs = collectors;
        if (!collectors.isEmpty()) extension.setSoundType(Seibu2071.is(train) ? CEEElectricTrainSoundTypes.DC.get() : CTTrains.SIC_SOUND.get());
    }

    public static void prepare(Train train) {
        if (!E235Formation.isStock(train)) return;
        var data = ((ICEETrainExtension)train).getElectricTrainData();
        int count=0;
        for (int i=0;i<train.carriages.size();i++) {
            boolean collector=installed(train,i);
            if (collector) count++;
            var list=((IPantographList)train.carriages.get(i)).electroEnergetics$getPantographList();
            if (list.isEmpty()==collector) {
                refresh(train);
                return;
            }
        }
        if (data.hasCreativeSource || data.accumulators!=(E235Variant.running(train)?1:0) || data.pantographs.size()!=count) refresh(train);
    }

    public static boolean energized(Train train) {
        var data = ((ICEETrainExtension)train).getElectricTrainData();
        return !train.derailed && data.trainNode != null && data.lastVoltage > CEEConfigs.server().voltageValues.trainMinVoltage.get()
            && data.pantographs.stream().anyMatch(p -> p.active && p.pos != null);
    }

    static void toggle(Train train, Player player) {
        if (CabProtection.sending(train)) return;
        if (Math.abs(train.speed) > .001 || !player.isCreative() && !player.getUUID().equals(train.owner)) return;
        var data = ((ICEETrainExtension)train).getElectricTrainData();
        if (data.pantographs.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.create_real_trains.collector_missing"),true);
            return;
        }
        boolean raise = data.pantographs.stream().noneMatch(p -> p.active);
        for (var collector : data.pantographs) collector.active = raise;
        if (E235Formation.isE235(train)) {
            var sound = E235Sounds.clip(raise ? "pantograph_up" : "pantograph_down");
            for (int i = 0; i < train.carriages.size(); i++) {
                if (!installed(train, i)) continue;
                train.carriages.get(i).forEachPresentEntity(car -> {
                    var at = car.toGlobalVector(COLLECTOR_BASE.getCenter(), 1);
                    car.level().playSound(null, at.x, at.y, at.z, sound, net.minecraft.sounds.SoundSource.NEUTRAL, .34f, 1);
                });
            }
        }
        Create.RAILWAYS.markTracksDirty();
        player.displayClientMessage(Component.translatable(raise ? "message.create_real_trains.collector_up" : "message.create_real_trains.collector_down"),true);
    }

    public static float collectorHeight(CarriageContraptionEntity car) {
        var member = car.getCarriage();
        if (member == null) return 6.98f;
        var collectors = ((IPantographList)member).electroEnergetics$getPantographList();
        if (collectors.isEmpty() || !collectors.getFirst().active) return 6.98f;
        var contact = collectors.getFirst().pos;
        boolean ps33 = isPS33(collectors.getFirst().type);
        if (contact == null) return ps33 ? CatenaryContact.FREE : 8.9f;
        var body = car.getContraption();
        double height = (car.toLocalVector(contact,1).y-E235Layout.center(body).y)/E235Layout.heightScale(body);
        return (float)Math.max(CatenaryContact.DOWN,ps33 ? height : Math.min(height,9.15));
    }
}
