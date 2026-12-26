package net.createtraincontrol.mixin;

import com.simibubi.create.content.trains.schedule.destination.ScheduleInstruction;
import net.createtraincontrol.timetable.LegacyTimetable;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Remap old instruction IDs before Create would turn them into empty "travel to" steps. */
@Mixin(value = ScheduleInstruction.class, remap = false)
public class LegacyScheduleInstructionMixin {
    @ModifyVariable(method = "fromTag", at = @At("HEAD"), argsOnly = true)
    private static CompoundTag createtraincontrol$legacyId(CompoundTag tag) {
        return LegacyTimetable.remap(tag, false);
    }
}
