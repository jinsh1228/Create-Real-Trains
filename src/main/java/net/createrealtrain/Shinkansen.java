package net.createrealtrain;

import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.Train;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Lookup keys for the shared compact carriage geometry. Keys never go on disk or
 * into the passenger displays. Each family stores its own one-based car number.
 */
public final class Shinkansen {
    static final int J = 100;
    /** Forward reach of the outer skin, in mesh units. Rows are the lowest height of the body in the way,
     * columns its distance from the centre line, both in steps of .5. Measured from the cab meshes. */
    private static final double[][] E5_NOSE = {
        {24.60, 24.56, 24.45, 24.22, 23.68, 17.45, 10.67},
        {24.60, 24.56, 24.45, 24.22, 23.68, 17.45, 10.67},
        {24.60, 24.56, 24.45, 24.22, 23.68, 17.45, 10.67},
        {24.60, 24.56, 24.45, 24.22, 23.68, 17.45, 10.67},
        {24.60, 24.56, 24.45, 24.22, 23.68, 17.45, 10.67},
        {24.46, 24.42, 24.29, 24.02, 22.58, 17.45, 10.67},
        {24.01, 23.94, 23.59, 22.61, 19.35, 17.44, 10.67},
        {21.68, 21.21, 20.22, 19.09, 18.18, 16.47, 7.25},
        {15.18, 15.04, 14.78, 14.47, 13.63, 12.50, 5.05},
        {13.61, 13.61, 13.61, 11.45, 11.45, 10.58, 4.38},
        {12.19, 12.19, 12.19, 11.10, 10.48, 7.25, 4.07}
    };
    private static final double[][] J_NOSE = {
        {25.94, 25.84, 25.65, 25.42, 24.94, 23.05, 16.36},
        {25.94, 25.84, 25.65, 25.42, 24.94, 23.05, 16.36},
        {25.94, 25.84, 25.65, 25.42, 24.94, 23.05, 16.36},
        {25.94, 25.84, 25.65, 25.42, 24.94, 23.05, 16.36},
        {25.88, 25.76, 25.61, 25.37, 24.90, 23.05, 16.36},
        {25.58, 25.20, 24.90, 24.86, 24.38, 23.05, 16.36},
        {24.36, 23.36, 22.72, 22.72, 22.62, 22.05, 16.36},
        {21.82, 20.96, 20.53, 20.22, 19.61, 19.24, 16.36},
        {19.69, 19.63, 19.39, 18.56, 17.15, 16.05, 15.08},
        {18.33, 18.33, 16.26, 15.81, 15.46, 14.71, 14.12},
        {17.06, 17.06, 16.26, 15.53, 14.75, 13.86, 13.20}
    };
    private Shinkansen() {}

    public static boolean n700(int key) { return key > J && key <= J + 16; }
    public static int car(int key) { return n700(key) ? key - J : key; }
    public static boolean last(int key) { return key == 10 || key == J + 16; }
    public static boolean cab(int key) { return key == 1 || key == J + 1 || last(key); }
    public static boolean hasRack(int key) { return n700(key) ? N700S.rack(car(key)) : key >= 1 && key <= 9; }
    static void write(CompoundTag tag, int key) {
        tag.putInt(n700(key) ? N700S.CAR : E5.CAR, car(key));
    }

    public static int number(CompoundTag tag) {
        int n = N700S.number(tag);
        return n > 0 ? J + n : E5.number(tag);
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


    public static double crew(int key) { return n700(key) ? N700S.CREW : -1.55; }
    public static double partition(int key) { return n700(key) ? N700SInteriorLayout.CAB_WALL : -.4; }
    public static double tip(int key) { return n700(key) ? 25.94 : 24.6; }

    /** Distance from the car centre to the skin that first meets a body at this height and offset. */
    public static double reach(int key, boolean cabLeads, double side, double low) {
        if (!cabLeads) return 21.8;
        var nose = n700(key) ? J_NOSE : E5_NOSE;
        double row = Math.clamp(low*2,0,nose.length-1), column = Math.clamp(side*2,0,nose[0].length-1);
        int i = Math.min((int)row,nose.length-2), j = Math.min((int)column,nose[0].length-2);
        row -= i;
        column -= j;
        return (1-row)*((1-column)*nose[i][j]+column*nose[i][j+1])
            + row*((1-column)*nose[i+1][j]+column*nose[i+1][j+1]);
    }

    public static String mesh(int key) { return (n700(key) ? "n700s_" : "e5_") + car(key); }
    public static boolean motor(int key) { return n700(key) ? N700S.motor(car(key)) : E5.motor(key); }
    public static boolean collector(int key) { return n700(key) ? N700S.collector(car(key)) : E5.collector(key); }
    public static double doorHalf(int key) { return n700(key) ? N700S.doorHalf(car(key)) : E5.doorHalf(key); }
    public static int doorPairs(int key) { return n700(key) ? N700S.doorPairs(car(key)) : E5.doorPairs(key); }
    static double[] doors(int key) { return n700(key) ? N700S.doors(car(key)) : E5.doors(key); }
    static Item item(int key) { return n700(key) ? N700S.item(car(key)) : E5.item(key); }

    public static int mask(int key) {
        int side = (1 << doorPairs(key)) - 1;
        return side | (side << 4);
    }

    static boolean stock(ItemStack stack) { return E5.stock(stack) || N700S.stock(stack); }
    public static double aisle(int key) { return n700(key) ? N700SInteriorLayout.aisle(car(key)) : E5InteriorLayout.aisle(key); }
    public static int baggageSide(int key) { return n700(key) ? N700SInteriorLayout.baggageSide(car(key)) : E5InteriorLayout.baggageSide(key); }
    public static double baggageZ(int key) { return n700(key) ? N700SInteriorLayout.baggageZ(car(key)) : E5InteriorLayout.baggageZ(key); }
    public static double divider(int key, int id) {
        return n700(key) ? N700SInteriorLayout.divider(car(key),id) : E5InteriorLayout.divider(key,id);
    }
}
