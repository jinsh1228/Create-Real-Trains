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
