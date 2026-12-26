package net.createtraincontrol.timetable;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.condition.ScheduledDelay;
import com.simibubi.create.foundation.gui.ModularGuiLineBuilder;
import net.createmod.catnip.data.Pair;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** Wait until both the scheduled time and the minimum boarding time have elapsed. */
final class DynamicDelayCondition extends ScheduledDelay {
    static final ResourceLocation ID = CreateTrainControl.location("dynamic_delay");
    private static final String KEY = "create_real_trains.schedule.condition.dynamic_delay";

    DynamicDelayCondition() { data.putInt("Min", 5); }

    @Override public ResourceLocation getId() { return ID; }
    @Override public Pair<ItemStack, Component> getSummary() {
        return Pair.of(new ItemStack(Items.CLOCK), Component.translatable(KEY + ".summary", formatTime(true)));
    }

    @Override public void initConfigurationWidgets(ModularGuiLineBuilder builder) {
        builder.addScrollInput(0, 30, (input, label) -> input.titled(Component.translatable(KEY)).withRange(0, 121), "Value");
        builder.addScrollInput(33, 30, (input, label) -> input.titled(Component.translatable(KEY + ".min")).withRange(0, 121), "Min");
        builder.addSelectionScrollInput(66, 55, (input, label) -> input.forOptions(TimeUnit.translatedOptions())
            .titled(Component.translatable("create.generic.timeUnit")), "TimeUnit");
    }

    long required(long delay) {
        return Math.max((long) Math.max(0, data.getInt("Min")) * getUnit().ticksPer, totalWaitTicks() - delay);
    }

    @Override public boolean tickCompletion(Level level, Train train, CompoundTag context) {
        int elapsed = context.getInt("Time");
        if (!context.contains("CRTWait")) {
            // Freeze the arrival deviation. Counting time spent on the platform as new delay would shorten it twice.
            var schedule = Timetable.scheduled(train.id, train.runtime.currentEntry).filter(Timetable.Times::isKnown);
            long wait = schedule.isPresent() ? required(Timetable.delay(train.id)) : totalWaitTicks();
            context.putLong("CRTWait", wait);
            context.putLong("CRTDeparture", schedule.map(Timetable.Times::departure).orElse(-1L));
        }
        long target = Math.max(context.getLong("CRTWait"), elapsed + context.getLong("CRTDeparture") - level.getGameTime());
        if (elapsed >= target) return true;
        context.putInt("Time", elapsed + 1);
        context.putLong("TotalTicks", target);
        requestDisplayIfNecessary(context, elapsed);
        return false;
    }

    @Override public MutableComponent getWaitingStatus(Level level, Train train, CompoundTag context) {
        return Component.translatable(KEY + ".remaining", Math.max(0, context.getLong("TotalTicks") - context.getInt("Time")));
    }
}
