package net.createrealtrain;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import java.util.Map;
import java.util.WeakHashMap;
import net.createtraincontrol.train.TrainAssembly;
import net.createtraincontrol.train.TrainAssemblyData;
import net.createtraincontrol.train.TrainPerformance;
import net.createtraincontrol.train.TrainTraction;
import net.createtraincontrol.train.TrainMascon;
import net.minecraft.server.level.ServerLevel;

/** CFS owns the traction circuit, motor sound and driving physics for this prefab. */
public final class E235Drive {
    private static final double START_ACCELERATION = 3.0 / 3.6 / 400; // blocks per tick squared
    private record CabProfile(TrainAssembly service, TrainAssembly manual, boolean rapid) {}
    private static final Map<Train,CabProfile> CABS = new WeakHashMap<>();

    private E235Drive() {}

    public static TrainAssembly rated(TrainAssembly stock, double watts, int kmh) {
        return rated(stock,watts,kmh,START_ACCELERATION);
    }

    static TrainAssembly highSpeedTrial(TrainAssembly stock) {
        return rated(stock,stock.ratedElectric(),160,TrainPerformance.MAX_ACCELERATION / 400);
    }

    /** Select a reversible CTCS curve without changing the saved assembly or the timetable. */
    public static void selectCabProfile(Train train, TrainTraction.State state) {
        if (!E235Formation.isStock(train) || Seibu2071.is(train)) return;
        var cab = CABS.get(train);
        boolean rapid=E235Variant.rapid(train);
        if (!rapid && TrainMascon.session(train) == null) {
            if (cab != null) {
                if (state.assembly == cab.manual()) state.assembly = cab.service();
                CABS.remove(train);
            }
            return;
        }
        if (state.assembly == null || !state.assembly.valid() || state.assembly.ratedElectric() <= 0) return;
        if (cab == null || cab.rapid()!=rapid || (state.assembly != cab.manual() && state.assembly != cab.service())) {
            var service=cab!=null && state.assembly==cab.manual() ? cab.service() : state.assembly;
            var selected=rapid ? rated(service,service.ratedElectric(),120,1.85/3.6/400) : highSpeedTrial(service);
            cab = new CabProfile(service,selected,rapid);
            CABS.put(train,cab);
        }
        state.assembly = cab.manual();
    }

    public static TrainAssembly rated(TrainAssembly stock, double watts, int kmh, double accelerationLimit) {
        var curve = TrainPerformance.assemble(stock.performance().kilograms(),watts);
        double ceiling = Math.min(kmh / 72d,curve.nominalSpeed());
        var tag = curve.save();
        int[] speeds = tag.getIntArray("SpeedTable");
        int[] acceleration = tag.getIntArray("AccelerationTable");
        int steps = TrainPerformance.STEPS;
        for (int p = 0; p <= steps; p++) {
            speeds[p] = Float.floatToIntBits((float)Math.min(ceiling,Float.intBitsToFloat(speeds[p])));
            double fraction = (double)p / steps;
            for (int s = 0; s <= steps; s++) {
                double value = curve.accelerationAt(watts * fraction * fraction,ceiling * s / steps);
                acceleration[p * (steps + 1) + s] = Float.floatToIntBits((float)Math.min(accelerationLimit,value));
            }
        }
        tag.putIntArray("SpeedTable",speeds);
        tag.putIntArray("AccelerationTable",acceleration);
        double seconds = 0, step = .95 * ceiling / 256;
        for (int i = 0; i < 256; i++)
            seconds += step / (20 * Math.min(accelerationLimit,curve.accelerationAt(watts,(i + .5) * step)));
        tag.putDouble("SecondsTo95",seconds);
        return new TrainAssembly(stock.cars(),TrainPerformance.load(tag),watts,stock.efficiency(),stock.valid(),stock.massSource());
    }

    public static void install(ServerLevel level, Train train, TrainAssembly assembly) {
        var data = TrainAssemblyData.get(level);
        data.trains().put(train.id,assembly);
        data.setDirty();
        TrainTraction.invalidate(train);
        TrainTraction.update(level,train);
        Create.RAILWAYS.markTracksDirty();
    }
}
