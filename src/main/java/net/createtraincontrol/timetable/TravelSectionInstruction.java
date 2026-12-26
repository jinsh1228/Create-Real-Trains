package net.createtraincontrol.timetable;

import java.util.List;
import java.util.UUID;

import com.simibubi.create.content.trains.graph.DiscoveredPath;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.simibubi.create.content.trains.schedule.destination.ScheduleInstruction;
import com.simibubi.create.foundation.gui.ModularGuiLineBuilder;
import net.createmod.catnip.data.Pair;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** A change of passenger service on the same physical train. Blank values clear the previous section. */
public final class TravelSectionInstruction extends ScheduleInstruction {
    public static final ResourceLocation ID = CreateTrainControl.location("travel_section");
    public static final String NBT_TRAIN_LINE = "TrainLine";
    public static final String NBT_TRAIN_CATEGORY = "TrainCategory";
    public static final String NBT_USABLE = "Usable";
    public static final String NBT_INCLUDE_PREVIOUS_STATION = "IncludePreviousStation";
    private static final String KEY = "create_real_trains.schedule.instruction.travel_section";

    public UUID line() {
        if (data.contains("LineName")) {
            String name = data.getString("LineName").strip();
            if (name.isEmpty()) return null;
            for (var line : Timetable.lines()) if (line.name().equals(name)) return line.id();
            return LegacyTimetable.reference(name);
        }
        return reference(NBT_TRAIN_LINE);
    }

    public UUID category() {
        if (data.contains("CategoryName")) {
            String name = data.getString("CategoryName").strip();
            if (name.isEmpty()) return null;
            for (var category : Timetable.categories()) if (category.name().equals(name)) return category.id();
            return LegacyTimetable.reference(name);
        }
        return reference(data.contains(NBT_TRAIN_CATEGORY) ? NBT_TRAIN_CATEGORY : "TrainGroup");
    }

    private UUID reference(String field) {
        return data.hasUUID(field) ? data.getUUID(field) : LegacyTimetable.reference(data.getString(field));
    }

    public boolean usable() { return !data.contains(NBT_USABLE) || data.getBoolean(NBT_USABLE); }
    public boolean includePreviousStation() { return data.getBoolean(NBT_INCLUDE_PREVIOUS_STATION); }

    @Override public ResourceLocation getId() { return ID; }
    @Override public boolean supportsConditions() { return false; }

    @Override public DiscoveredPath start(ScheduleRuntime runtime, Level level) {
        runtime.state = ScheduleRuntime.State.PRE_TRANSIT;
        runtime.currentEntry++;
        return null;
    }

    @Override public Pair<ItemStack, Component> getSummary() {
        String label = (data.getString("LineName") + " " + data.getString("CategoryName")).strip();
        return Pair.of(new ItemStack(Items.NAME_TAG), label.isEmpty() ? Component.translatable(KEY) : Component.literal(label));
    }

    @Override public void initConfigurationWidgets(ModularGuiLineBuilder builder) {
        builder.addTextInput(0, 59, (box, hint) -> {
            box.setMaxLength(96);
            hint.withTooltip(List.of(Component.translatable(KEY + ".line")));
        }, "LineName");
        builder.addTextInput(62, 59, (box, hint) -> {
            box.setMaxLength(96);
            hint.withTooltip(List.of(Component.translatable(KEY + ".category")));
        }, "CategoryName");
    }
}
