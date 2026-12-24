package net.createrealtrain;

import com.simibubi.create.content.trains.entity.Carriage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Dispatch a map-builder car through the same rail, clearance and graph validations as a car item. */
public final class YamanoteTrainQa {
    private YamanoteTrainQa() {}

    public static void announce(com.simibubi.create.content.trains.entity.Train train) {
        E235Emergency.announce(train);
    }

    public static void toggleCollector(com.simibubi.create.content.trains.entity.Train train, ServerPlayer owner) {
        E235Power.toggle(train,owner);
    }

    public static void place(ServerLevel level, ServerPlayer owner, BlockPos midpoint, boolean motor, Carriage previous) {
        var item = new ItemStack(motor ? E235Stock.MOTOR.get() : E235Stock.CAR.get());
        if (!E235CarItem.place(level,midpoint,Direction.SOUTH,owner,item,previous,0).consumesAction())
            throw new IllegalStateException("E235 dispatch failed at " + midpoint + " previous=" + previous);
    }
}
