package net.createrealtrain;

import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.Create;
import net.createtraincontrol.train.TrainElectric;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** JR Central J series, ordered Hakata (1) to Tokyo (16). */
public final class N700S {
    static final String CAR = "CRTN700SCar";
    static final String SANYO = "CRTN700SSanyo";
    public static final int TOKAIDO_KMH = 285, SANYO_KMH = 300;
    public static final double START = 2.6 / 3.6 / 400;
    public static final int MOTOR_WATTS = 305_000;
    public static final double CREW = -11.50;
    private static final double[][] DOORS = {
        {}, {-9.67,16.06}, {-19.76,19.76}, {-17.92,16.06}, {-19.76,19.76},
        {-19.76,16.06}, {-19.76,19.76}, {-19.76,10.66}, {19.76}, {15.03},
        {-19.76}, {-16.59,14.08}, {-19.76,19.76}, {-19.76,16.06}, {-19.76,19.76},
        {-17.92,14.26}, {-9.67,19.76}
    };

    private N700S() {}

    // The persistent fraction is held by car 1. Re-arming after a reload requires
    // the owner, so operational state is deliberately not part of the save.
    private static final String RESERVE = "CRTN700SBattery";
    private static final java.util.Set<Train> SELF_TRACTION =
        java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>()));
    public static final int BATTERY_KMH = 30;
    public static final int BATTERY_UNITS = 8;

    private static CompoundTag lead(Train train) {
        return train.carriages.getFirst().leadingBogey().bogeyData;
    }

    static double batteryCharge(CompoundTag tag) {
        if (!tag.contains(RESERVE)) return 1;
        double amount = tag.getDouble(RESERVE);
        return Double.isFinite(amount) ? Math.clamp(amount, 0, 1) : 0;
    }

    public static double batteryCharge(Train train) {
        return is(train) ? batteryCharge(lead(train)) : 0;
    }

    private static void storeCharge(Train train, double value) {
        var tag = lead(train);
        double old = batteryCharge(tag);
        double next = Double.isFinite(value) ? Math.clamp(value, 0, 1) : 0;
        if (old == next) return;
        tag.putDouble(RESERVE, next);
        Create.RAILWAYS.markTracksDirty();
    }

    public static void saveBattery(Train train, double fraction) {
        if (is(train) && SELF_TRACTION.contains(train)) storeCharge(train, fraction <= .001 ? 0 : fraction);
    }

    static void packBattery(Train train, ItemStack item) {
        if (!is(train) || !lead(train).contains(RESERVE)) return;
        CustomData.update(DataComponents.CUSTOM_DATA, item, data -> data.putDouble(RESERVE, batteryCharge(train)));
    }

    // Keep the second cab's line selection, battery and name independent of the towing cab.
    private static final String RESCUE_NAME = "CRTN700SRescueName";

    static void restoreCab(ItemStack item, CompoundTag tag, HolderLookup.Provider lookup, boolean coupled) {
        restoreBattery(item, tag);
        var data = item.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (data.getBoolean(SANYO)) tag.putBoolean(SANYO, true);
        if (coupled && item.has(DataComponents.CUSTOM_NAME))
            tag.putString(RESCUE_NAME, Component.Serializer.toJson(item.getHoverName(), lookup));
    }

    static void packCab(Carriage cab, ItemStack item, HolderLookup.Provider lookup) {
        if (number(cab) != 1) return;
        var tag = cab.leadingBogey().bogeyData;
        if (tag.contains(RESERVE) || tag.getBoolean(SANYO))
            CustomData.update(DataComponents.CUSTOM_DATA, item, data -> {
                if (tag.contains(RESERVE)) data.putDouble(RESERVE, batteryCharge(tag));
                if (tag.getBoolean(SANYO)) data.putBoolean(SANYO, true);
            });
        if (tag.contains(RESCUE_NAME)) {
            var name = Component.Serializer.fromJson(tag.getString(RESCUE_NAME), lookup);
            if (name != null) item.set(DataComponents.CUSTOM_NAME, name);
        }
    }

    static void restoreBattery(ItemStack item, CompoundTag tag) {
        var data = item.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (data.contains(RESERVE)) tag.putDouble(RESERVE, batteryCharge(data));
    }

    public static boolean batteryRunning(Train train) {
        return is(train) && !train.derailed && SELF_TRACTION.contains(train)
            && batteryCharge(train) > .001 && train.carriages.size() >= 2 && motor(number(train.carriages.get(1)));
    }

    static void batterySwitch(Train train, boolean on) {
        if (!is(train)) return;
        if (on) SELF_TRACTION.add(train);
        else SELF_TRACTION.remove(train);
        TrainElectric.get(train).updateReserve(train);
    }

    static void batteryTick(Train train, boolean live) {
        if (!is(train)) return;
        if (SELF_TRACTION.contains(train)) {
            if (live || !batteryRunning(train)) batterySwitch(train, false);
        } else if (live && batteryCharge(train) < 1) {
            storeCharge(train, batteryCharge(train) + 1d / (BATTERY_UNITS * TrainElectric.CHARGE_TICKS));
        }
    }

    public static double batteryCap(double speed) {
        return Math.clamp(speed, -BATTERY_KMH / 72d, BATTERY_KMH / 72d);
    }

    public static int number(CompoundTag tag) {
        int number = tag == null ? 0 : tag.getInt(CAR);
        return number >= 1 && number <= 16 ? number : 0;
    }

    public static int number(Contraption car) {
        var marker = E235Layout.bodyInfo(car);
        return marker == null ? 0 : number(marker.nbt());
    }

    public static int number(Carriage car) {
        return car == null || car.leadingBogey() == null ? 0 : number(car.leadingBogey().bogeyData);
    }

    public static boolean is(Train train) {
        return train != null && !train.carriages.isEmpty() && number(train.carriages.getFirst()) != 0;
    }

    public static int limit(Train train) {
        return is(train) && train.carriages.getFirst().leadingBogey().bogeyData.getBoolean(SANYO)
            ? SANYO_KMH : TOKAIDO_KMH;
    }

    public static boolean collector(int n) { return n == 5 || n == 12; }
    public static boolean motor(int n) { return n >= 2 && n <= 15; }
    public static boolean green(int n) { return n >= 8 && n <= 10; }
    public static boolean rack(int n) { return n == 3 || n == 5 || n == 7 || n == 9 || n == 13 || n == 15; }
    public static double doorHalf(int n) { return n == 11 ? .96 : .72; }
    // On both driving cars the forward passenger leaf must move away from the crew doorway.
    public static boolean negativePocket(int n, int id) {
        return n != 1 && n != 16 && DOORS[n][id & 3] < 0;
    }
    public static double doorTravel(int n, int id, float t) {
        return (negativePocket(n, id) ? -2 : 2) * doorHalf(n) * Math.clamp((t - .06) / .94, 0, 1);
    }
    public static int doorPairs(int n) { return DOORS[n].length; }
    static double[] doors(int n) { return DOORS[n].clone(); }

    static Item item(int n) {
        if (n < 1 || n > 16) throw new IllegalArgumentException("Invalid N700S car " + n);
        return (n == 1 ? E235Stock.N700S_CAB : n == 16 ? E235Stock.N700S_REAR :
            green(n) ? E235Stock.N700S_GREEN : E235Stock.N700S_MOTOR).get();
    }
    static boolean accepts(int n, ItemStack stack) {
        return n >= 1 && n <= 16 && stack.is(item(n));
    }
    static boolean stock(ItemStack stack) {
        return stack.getItem() instanceof E235CarItem car && car.n700s;
    }
}
