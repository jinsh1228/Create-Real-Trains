package net.createrealtrain;

import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.Train;
import java.util.List;
import net.minecraft.nbt.CompoundTag;

/** New 2000 series 2071F in its 2024 Kiyose anniversary configuration, in Hanno-to-Ikebukuro order. */
public final class Seibu2071 {
    static final String CAR_NUMBER = "SeibuCar";
    public static final List<Integer> NUMBERS = List.of(2071, 2171, 2172, 2271, 2272, 2371, 2372, 2072);
    static final double[] CAB_DOORS = {-12.65, -4.19, 4.31, 12.78};
    static final double[] MOTOR_DOORS = {-12.45, -4.15, 4.15, 12.45};
    public static final double DOOR_HALF = 1.103;
    public static final double CREW_Z = -15.53;
    public static final double PARTITION_Z = -14.11;
    public static final double PARTITION_HINGE = .82;
    public static final double FRONT_HINGE = -.62;
    public static final double FRONT_Z = -17.22;
    public static final int FRONT_DOOR = 12;
    public static final int MAX_SPEED = 105;
    public static final double ACCELERATION = 2.6 / 3.6 / 400;
    public static final int WATTS_PER_CAR = 4 * 130_000;

    public static int number(CompoundTag data) {
        if (data == null) return 0;
        int number = data.getInt(CAR_NUMBER);
        return NUMBERS.contains(number) ? number : 0;
    }

    public static int number(Contraption car) {
        var body = E235Layout.bodyInfo(car);
        return body == null ? 0 : number(body.nbt());
    }

    static int number(Carriage carriage) { return number(carriage.leadingBogey().bogeyData); }

    public static boolean is(Train train) {
        return !train.carriages.isEmpty() && number(train.carriages.getFirst()) != 0;
    }

    public static boolean hasPantograph(int number) {
        return number == 2171 || number == 2271 || number == 2371;
    }

    public static boolean isMotor(int number) { return number > 2072; }

    private Seibu2071() {}
}
