package net.createtraincontrol.timetable;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.condition.ScheduleWaitCondition;
import com.simibubi.create.content.trains.schedule.destination.ScheduleInstruction;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LegacyTimetableGameTests {
    private static final String OLD = "createrailwaysnavigator:";

    private static ListTag list(Tag... tags) {
        var values = new ListTag();
        for (var tag : tags) values.add(tag);
        return values;
    }

    private static CompoundTag named(String name) {
        var value = new CompoundTag();
        value.putString("Name", name);
        return value;
    }

    private static CompoundTag keyed(UUID id, CompoundTag value) {
        var entries = new CompoundTag();
        entries.put(id.toString(), value);
        return entries;
    }

    private static CompoundTag old(String id, CompoundTag data) {
        var value = new CompoundTag();
        value.putString("Id", OLD + id);
        value.put("Data", data);
        return value;
    }

    @GameTest(template = "test_empty")
    public static void readPassengerDirectoryWithoutMutatingIt(GameTestHelper h) {
        var source = new CompoundTag();
        var station = UUID.randomUUID();
        var line = UUID.randomUUID();
        var category = UUID.randomUUID();
        var alias = new CompoundTag();
        alias.put("TagName", named("星見台"));
        var east = named("星見台 東");
        east.putString("Platform", "1");
        var west = named("星見台 西");
        west.putString("Platform", "2");
        alias.put("StationData", list(east, west));
        source.putInt("Version", 2);
        source.put("StationTags", keyed(station, alias));
        var route = named("山手快速線");
        route.putUUID("Id", line);
        route.putInt("Color", 0xff70c328);
        source.put("TrainLines", keyed(line, route));
        source.put("TrainCategories", keyed(category, named("快速")));
        source.put("StationBlacklist", list(StringTag.valueOf("車庫")));
        source.put("TrainBlacklist", list(StringTag.valueOf("試運転")));
        var before = source.copy();
        var data = LegacyTimetable.read(source);
        h.assertTrue(source.equals(before), "The old settings are read-only");
        h.assertTrue(data.lines().equals(List.of(new Timetable.Line(line, "山手快速線", 0xff70c328, List.of()))),
            "Preserve the line ID and full ARGB value");
        h.assertTrue(data.categories().getFirst().id().equals(category), "Preserve the category ID");
        h.assertTrue(data.tags().equals(List.of(new Timetable.Tag(station, "星見台", Map.of("星見台 東", "1", "星見台 西", "2"), false))),
            "Retain each platform under its public alias");
        h.assertTrue(data.hiddenStations().equals(List.of("車庫")) && data.hiddenTrains().equals(List.of("試運転")),
            "Hidden trains and stations must stay hidden");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void legacyAliasAndNamedGroupMatchOldTravelSections(GameTestHelper h) {
        var wrapper = new CompoundTag();
        var source = new CompoundTag();
        wrapper.put("data", source);
        var alias = new CompoundTag();
        alias.put("AliasName", named("中央"));
        alias.put("Stations", list(StringTag.valueOf("中央1"), StringTag.valueOf("中央2")));
        source.put("RegisteredAliasData", list(alias));
        source.put("RegisteredTrainGroups", list(named("普通")));
        var data = LegacyTimetable.read(wrapper);
        var section = new TravelSectionInstruction();
        section.getData().putString("TrainGroup", "普通");
        var id = UUID.nameUUIDFromBytes("普通".getBytes(StandardCharsets.UTF_8));
        h.assertTrue(id.equals(section.category()) && id.equals(data.categories().getFirst().id()), "Legacy name reference");
        h.assertTrue(data.tags().getFirst().platforms().equals(Map.of("中央1", "", "中央2", "")), "Old station list");
        h.assertTrue(data.tags().equals(LegacyTimetable.read(wrapper).tags()), "Repeated import must not duplicate aliases");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void oldScheduleRoundTripsThroughCreateWithoutForeignRegistration(GameTestHelper h) {
        var registries = h.getLevel().registryAccess();
        var line = UUID.randomUUID();
        var category = UUID.randomUUID();
        var data = new CompoundTag();
        data.putUUID("TrainLine", line);
        data.putUUID("TrainCategory", category);
        data.putBoolean("Usable", false);
        data.putBoolean("IncludePreviousStation", true);
        var original = old("travel_section", data);
        var rawSection = new CompoundTag();
        rawSection.put("Instruction", original);
        var options = new CompoundTag();
        options.put("Filters", list(StringTag.valueOf("駅 1"), StringTag.valueOf("駅 2")));
        options.putBoolean("WaitInstead", true);
        var stop = new CompoundTag();
        stop.put("Instruction", old("prioritized_destination_instruction", options));
        var dynamic = new CompoundTag();
        dynamic.putInt("Value", 20);
        dynamic.putInt("TimeUnit", 1);
        dynamic.putInt("Min", 5);
        var gap = new CompoundTag();
        gap.putInt("Ticks", 163);
        gap.putByte("TrainFilter", (byte) 1);
        stop.put("Conditions", list(list(old("dynamic_delay", dynamic), old("train_separation", gap))));
        var reset = new CompoundTag();
        reset.put("Instruction", old("reset_timings", new CompoundTag()));
        var source = new CompoundTag();
        source.putBoolean("Cyclic", true);
        source.put("Entries", list(rawSection, stop, reset));
        var before = source.copy();
        var schedule = Schedule.fromTag(registries, source);
        h.assertTrue(before.equals(source), "Create must not rewrite an input schedule in place");
        h.assertTrue(schedule.cyclic && schedule.entries.size() == 3, "Keep the complete cyclic schedule");
        var section = (TravelSectionInstruction) schedule.entries.getFirst().instruction;
        h.assertTrue(line.equals(section.line()) && category.equals(section.category())
            && !section.usable() && section.includePreviousStation(), "Line, service, boundary and passenger flags");
        var entry = schedule.entries.get(1);
        var preferred = (PrioritizedDestinationInstruction) entry.instruction;
        h.assertTrue(preferred.getFilters().equals(List.of("駅 1", "駅 2")) && preferred.getData().getBoolean("WaitInstead"),
            "Priority order and wait policy");
        var dwell = (DynamicDelayCondition) entry.conditions.getFirst().getFirst();
        h.assertTrue(dwell.required(-60) == 460 && dwell.required(250) == 150 && dwell.required(360) == 100,
            "Extend an early stop and never go below the minimum for a late train");
        var separation = (TrainSeparationCondition) entry.conditions.getFirst().getLast();
        var lead = new TrainSeparationCondition.Departure(100, "駅 2", UUID.randomUUID(), "A", line, null);
        var follow = new TrainSeparationCondition.Departure(262, "駅 1", UUID.randomUUID(), "B", line, null);
        var other = new TrainSeparationCondition.Departure(262, "駅 1", follow.id(), "B", UUID.randomUUID(), null);
        var due = new TrainSeparationCondition.Departure(263, "駅 1", follow.id(), "B", line, null);
        h.assertTrue(separation.waiting(follow, preferred.getFilters(), List.of(lead))
            && !separation.waiting(other, preferred.getFilters(), List.of(lead))
            && !separation.waiting(due, preferred.getFilters(), List.of(lead)), "Line filter and exact departure interval");
        h.assertTrue(schedule.entries.getLast().instruction instanceof ResetTimingsInstruction, "Reset step must not become travel");
        var saved = schedule.write(registries);
        h.assertFalse(saved.toString().contains(OLD), "Resave under this mod's own IDs");
        var copy = Schedule.fromTag(registries, saved);
        h.assertTrue(copy.entries.get(1).conditions.getFirst().size() == 2 && copy.write(registries).equals(saved), "Stable resave");
        h.assertTrue(Schedule.INSTRUCTION_TYPES.stream().noneMatch(p -> p.getFirst().toString().startsWith(OLD))
            && Schedule.CONDITION_TYPES.stream().noneMatch(p -> p.getFirst().toString().startsWith(OLD)), "No foreign registrations");
        h.succeed();
    }
}
