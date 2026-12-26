package net.createtraincontrol.mixin;

import com.simibubi.create.content.trains.schedule.condition.ScheduleWaitCondition;
import net.createtraincontrol.timetable.LegacyTimetable;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Preserve the scheduled stop when the original wait-condition provider is no longer present. */
@Mixin(value = ScheduleWaitCondition.class, remap = false)
public class LegacyConditionMixin {
    @ModifyVariable(method = "fromTag", at = @At("HEAD"), argsOnly = true)
    private static CompoundTag createtraincontrol$legacyCondition(CompoundTag tag) {
        return LegacyTimetable.remap(tag, true);
    }
}
