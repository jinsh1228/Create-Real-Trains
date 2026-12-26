package net.createrealtrain;

import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.Train;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** E5 cars are built from the Tokyo end. The GranClass cab alone faces the opposite way. */
public final class E5 {
    static final String CAR = "CRTE5Car";
    public static final int BOGEY_SPACING = 22;
    public static final int PITCH = 32;
    public static final int MAX_KMH = 320;
    public static final double START = 1.7 / 3.6 / 400;
    public static final int MOTOR_WATTS = 300_000;
    static final BlockPos ORIGIN = new BlockPos(0, -1, BOGEY_SPACING / 2);
    private static final double[][] DOORS = {
        // The original E523 gangway-end pair keeps IDs 0 and 4 in existing worlds.
        {}, {17.2,.62}, {-19.45,19.45}, {-18.9,14.4}, {-19.45,19.45}, {-15.8,13.75},
        {-19.45,19.45}, {-18.9,14.4}, {-19.45,19.45}, {16.3}, {.50}
    };

    private E5() {}

    public static int number(CompoundTag tag) {
        int number = tag == null ? 0 : tag.getInt(CAR);
        return number >= 1 && number <= 10 ? number : 0;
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

    /** Create keeps the bogey anchors updated even while the car's entity is outside ticking chunks. */
    public static Vec3 stripFromBogeys(Carriage car) {
        if (!Shinkansen.collector(Shinkansen.number(car)) || car.presentInMultipleDimensions() || car.trailingBogey() == null) return null;
        Vec3 a = car.leadingBogey().getAnchorPosition(), b = car.trailingBogey().getAnchorPosition();
        if (a == null || b == null || a.distanceToSqr(b) < 1e-6) return null;
        // Match toGlobalVector's half-block pivot and pitch, even on a gradient. On level track
        // the sampling height simplifies to 7/8 of a block below the bogey anchor.
        Vec3 axis = b.subtract(a).normalize();
        if (axis.horizontalDistanceSqr() < 1e-8) return null;
        Vec3 up = new Vec3(0, 1, 0).subtract(axis.scale(axis.y)).normalize();
        double railHead = E235Layout.RAIL_HEAD;
        return a.add(axis.scale(ORIGIN.getZ() + CatenaryContact.HEAD * E235Layout.COMPACT_SCALE))
            .add(up.scale(ORIGIN.getY() + railHead - .5)).add(0, .5 + .125 - railHead, 0);
    }

    public static boolean collector(int n) { return n == 3 || n == 7; }
    public static boolean motor(int n) { return n >= 2 && n <= 9; }
    public static double doorHalf(int n) { return n == 5 || n == 9 ? .95 : n == 10 ? .66 : .76; }
    public static int doorPairs(int n) { return n == 0 ? 4 : DOORS[n].length; }
    static double[] doors(int n) { return DOORS[n].clone(); }

    public static int mask(int n) {
        int side = (1 << doorPairs(n)) - 1;
        return side | (side << 4);
    }

    static Item item(int n) {
        return switch (n) {
            case 1 -> E235Stock.E5_CAB.get();
            case 2,3,4,5,6,7,8 -> E235Stock.E5_MOTOR.get();
            case 9 -> E235Stock.E5_GREEN.get();
            case 10 -> E235Stock.E5_GRAN.get();
            default -> throw new IllegalArgumentException("Invalid E5 car " + n);
        };
    }

    static boolean accepts(int n, ItemStack stack) {
        return n >= 1 && n <= 10 && stack.is(item(n));
    }

    static boolean stock(ItemStack stack) {
        return stack.getItem() instanceof E235CarItem car && car.e5;
    }
}
