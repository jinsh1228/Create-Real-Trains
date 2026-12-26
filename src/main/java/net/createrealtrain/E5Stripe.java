package net.createrealtrain;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Carriage;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** The first E523 in each unit carries its stripe, even when the two sets are coupled. */
public final class E5Stripe {
    public static final int PURPLE = 0x9856B5;
    private static final String KEY = "CRTE5PurpleStripe";

    private E5Stripe() {}

    private static CompoundTag unit(Carriage member) {
        int number = E5.number(member);
        if (number == 0 || member.train == null) return null;
        var cars = member.train.carriages;
        int first = cars.indexOf(member) - number + 1;
        if (first < 0 || E5.number(cars.get(first)) != 1) return null;
        return cars.get(first).leadingBogey().bogeyData;
    }

    public static int finish(Carriage member) {
        var tag = unit(member);
        return tag != null && tag.getBoolean(KEY) ? PURPLE : 0;
    }

    static boolean set(Carriage member, boolean purple) {
        var tag = unit(member);
        if (tag == null || tag.getBoolean(KEY) == purple) return false;
        if (purple) tag.putBoolean(KEY, true);
        else tag.remove(KEY);
        Create.RAILWAYS.markTracksDirty();
        return true;
    }

    static void pack(Carriage member, ItemStack item) {
        if (E5.number(member) == 1 && finish(member) == PURPLE)
            CustomData.update(DataComponents.CUSTOM_DATA, item, tag -> tag.putBoolean(KEY, true));
    }

    static void restore(ItemStack item, CompoundTag cab) {
        if (item.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBoolean(KEY))
            cab.putBoolean(KEY, true);
    }
}
