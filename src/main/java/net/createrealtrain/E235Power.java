package net.createrealtrain;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import net.createtraincontrol.power.RailPower;
import net.createtraincontrol.train.TrainElectric;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/** Per-car pantographs follow the bogeys even when car numbers change after coupling. */
public final class E235Power {
    // Saved formations predating the native overhead line default to the normal raised state.
    private static final String ISOLATED = "CRTPantographDown";

    private E235Power() { }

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
        var bogey = car.leadingBogey();
        if (bogey == null || bogey.bogeyData == null) {
            return false;
        }
        int e5 = Shinkansen.number(car);
        if (e5 != 0) {
            // A failed J set cannot bridge two live sections while being towed.
            if (index >= E5Coupling.J_UNIT && E5Coupling.jRescue(train)) return false;
            return Shinkansen.collector(e5);
        }
        int number = Seibu2071.number(car);
        return hasCollector(bogey.bogeyData.getBoolean("E235MotorCoach"), number)
            && (number!=0 || carriesPS33(train.carriages.size(),train.carriages.size()-index));
    }

    /** Indices are in Create carriage order. The physical car numbers count back from the other end. */
    public static boolean raised(Train train, int index) {
        if (index < 0 || index >= train.carriages.size() || !installed(train, index)) {
            return false;
        }
        var tag = train.carriages.get(index).leadingBogey().bogeyData;
        if (E5.is(train) && !tag.contains(ISOLATED)) {
            return defaultCollector(train, index);
        }
        return !tag.getBoolean(ISOLATED);
    }

    public static boolean energized(Train train) {
        return !train.derailed && TrainElectric.live(train, RailPower.voltage(train));
    }

    private static final String E5_BACKWARDS = "CRTE5LastBackwards";

    // One direction per train, one automatic collector per set. The last motion survives stops and reloads.
    static void rememberTravel(Train train, double speed) {
        if (!E5.is(train) || train.derailed || Math.abs(speed) < 1e-5) return;
        var head = train.carriages.getFirst().leadingBogey().bogeyData;
        boolean reverse = speed < 0;
        if (head.getBoolean(E5_BACKWARDS) != reverse) {
            head.putBoolean(E5_BACKWARDS, reverse);
            Create.RAILWAYS.markTracksDirty();
        }
    }

    private static boolean defaultCollector(Train train, int index) {
        int unitStart = index / E5Coupling.UNIT * E5Coupling.UNIT;
        // An explicit setting on a short set also applies when the second collector is added.
        int other = unitStart + (index - unitStart == 2 ? 6 : 2);
        if (other < train.carriages.size()
                && train.carriages.get(other).leadingBogey().bogeyData.contains(ISOLATED)) return false;
        boolean reverse = train.carriages.getFirst().leadingBogey().bogeyData.getBoolean(E5_BACKWARDS);
        return index - unitStart == (!reverse && train.carriages.size() - unitStart >= 7 ? 6 : 2);
    }

    private static boolean canSwitch(Train train, Player player) {
        return !train.derailed && !CabProtection.sending(train) && Math.abs(train.speed) <= .001
            && !player.isSpectator() && (player.isCreative() || player.hasPermissions(2) || player.getUUID().equals(train.owner));
    }

    private static boolean allLowered(Train train) {
        for (int i = 0; i < train.carriages.size(); i++) if (raised(train,i)) return false;
        return true;
    }

    static boolean setCar(Train train, Player player, int number, boolean up) {
        int index = Shinkansen.is(train) ? number - 1 : train.carriages.size() - number;
        if (!canSwitch(train, player) || index < 0 || index >= train.carriages.size() || !installed(train, index)) {
            return false;
        }
        if (E5.is(train)) {
            // Persist explicit commands even when the requested shoe was already selected automatically.
            if (up && allLowered(train)) net.createrealtrain.audio.e5.E5RestoreSignal.armStartup(train);
            int unitStart = index / E5Coupling.UNIT * E5Coupling.UNIT;
            int other = unitStart + (index - unitStart == 2 ? 6 : 2);
            int selected = up ? index : raised(train, other) ? other : -1;
            int end = Math.min(unitStart + E5Coupling.UNIT, train.carriages.size());
            for (int i = unitStart; i < end; i++) {
                if (installed(train, i)) train.carriages.get(i).leadingBogey().bogeyData.putBoolean(ISOLATED, i != selected);
            }
            Create.RAILWAYS.markTracksDirty();
            return true;
        }
        if (N700S.is(train) && up && allLowered(train))
            net.createrealtrain.audio.e5.E5RestoreSignal.armStartup(train);
        if (set(train, index, up, true)) {
            Create.RAILWAYS.markTracksDirty();
        }
        return true;
    }

    private static boolean set(Train train, int index, boolean up, boolean sound) {
        if (!installed(train, index) || raised(train, index) == up) {
            return false;
        }
        var member = train.carriages.get(index);
        var data = member.leadingBogey().bogeyData;
        if (E5.is(train)) {
            data.putBoolean(ISOLATED, !up);
        } else if (up) {
            data.remove(ISOLATED);
        } else {
            data.putBoolean(ISOLATED, true);
        }
        if (sound && E235Formation.isE235(train)) {
            var effect = E235Sounds.clip(up ? "pantograph_up" : "pantograph_down");
            member.forEachPresentEntity(car -> {
                var body = car.getContraption();
                if (body != null) {
                    var at = car.toGlobalVector(E235Layout.point(body, 0, 6.67, CatenaryContact.HEAD), 1);
                    car.level().playSound(null, at.x, at.y, at.z, effect, SoundSource.NEUTRAL, .34f, 1);
                }
            });
        }
        return true;
    }

    static void lowerAll(Train train) {
        boolean changed = false;
        for (int i = 0; i < train.carriages.size(); i++) {
            changed |= set(train, i, false, false);
        }
        if (changed) {
            Create.RAILWAYS.markTracksDirty();
        }
    }

    static void toggle(Train train, Player player) {
        if (!canSwitch(train, player)) {
            return;
        }
        boolean raise = allLowered(train);
        boolean changed = false;
        for (int i = 0; i < train.carriages.size(); i++) {
            if (!E5.is(train)) {
                changed |= set(train, i, raise, true);
            } else if (installed(train, i)) {
                // Raising at the desk restores automatic selection on both units.
                var data = train.carriages.get(i).leadingBogey().bogeyData;
                if (raise) data.remove(ISOLATED);
                else data.putBoolean(ISOLATED, true);
                changed = true;
            }
        }
        if (changed) {
            if (raise && Shinkansen.is(train)) net.createrealtrain.audio.e5.E5RestoreSignal.armStartup(train);
            Create.RAILWAYS.markTracksDirty();
        }
        String key = !changed ? "collector_missing" : raise ? "collector_up" : "collector_down";
        player.displayClientMessage(Component.translatable("message.create_real_trains." + key), true);
    }

    /** The server samples the same contact used for traction, including a de-energized wire. */
    public static float collectorHeight(CarriageContraptionEntity car) {
        var member = car.getCarriage();
        var body = car.getContraption();
        if (member == null || member.train == null || body == null
                || !raised(member.train, member.train.carriages.indexOf(member))) {
            return CatenaryContact.DOWN;
        }
        double wire = RailPower.height(car);
        boolean ps33 = Seibu2071.number(member) == 0;
        if (!Double.isFinite(wire) || wire <= 0) {
            return ps33 ? CatenaryContact.FREE : 8.9f;
        }
        double height = (wire - E235Layout.RAIL_HEAD) / E235Layout.heightScale(body);
        return (float) Math.max(CatenaryContact.DOWN, ps33 ? height : Math.min(height, 9.15));
    }
}
