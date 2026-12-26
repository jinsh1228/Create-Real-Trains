package net.createtraincontrol.timetable;

import com.simibubi.create.content.trains.graph.DiscoveredPath;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.simibubi.create.content.trains.schedule.destination.ScheduleInstruction;
import net.createmod.catnip.data.Pair;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

final class ResetTimingsInstruction extends ScheduleInstruction {
    static final ResourceLocation ID = CreateTrainControl.location("reset_timings");

    @Override public ResourceLocation getId() { return ID; }
    @Override public boolean supportsConditions() { return false; }

    @Override public DiscoveredPath start(ScheduleRuntime runtime, Level level) {
        Timetable.resetDelay(runtime.train.id);
        runtime.state = ScheduleRuntime.State.PRE_TRANSIT;
        runtime.currentEntry++;
        return null;
    }

    @Override public Pair<ItemStack, Component> getSummary() {
        return Pair.of(new ItemStack(Items.CLOCK), Component.translatable("create_real_trains.schedule.instruction.reset_timings"));
    }
}
