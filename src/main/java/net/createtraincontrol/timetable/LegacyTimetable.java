package net.createtraincontrol.timetable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.trains.schedule.Schedule;
import net.createmod.catnip.data.Pair;
import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.registry.LegacyIds;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/** Read-only bridge used once by a new CRT timetable. No old mod classes or registration under foreign IDs. */
public final class LegacyTimetable {
    private static final String SOURCE = "createrailwaysnavigator";
    public static final net.minecraft.resources.ResourceLocation HANDSET =
        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(SOURCE, "navigator");
    private static final String SETTINGS = SOURCE + "_global_settings";

    private LegacyTimetable() { }

    public static void register() {
        Schedule.INSTRUCTION_TYPES.add(Pair.of(TravelSectionInstruction.ID, TravelSectionInstruction::new));
        Schedule.INSTRUCTION_TYPES.add(Pair.of(PrioritizedDestinationInstruction.ID, PrioritizedDestinationInstruction::new));
        Schedule.INSTRUCTION_TYPES.add(Pair.of(ResetTimingsInstruction.ID, ResetTimingsInstruction::new));
        Schedule.CONDITION_TYPES.add(Pair.of(DynamicDelayCondition.ID, DynamicDelayCondition::new));
        Schedule.CONDITION_TYPES.add(Pair.of(TrainSeparationCondition.ID, TrainSeparationCondition::new));
    }

    /** Before Create's unknown-instruction fallback. Leave IDs claimed by an installed provider alone. */
    public static CompoundTag remap(CompoundTag original, boolean condition) {
        var id = ResourceLocation.tryParse(original.getString("Id"));
        if (id == null) return original;
        var target = LegacyIds.current(id);
        if (SOURCE.equals(id.getNamespace())) {
            boolean known = switch (id.getPath()) {
                case "travel_section", "prioritized_destination_instruction", "reset_timings" -> !condition;
                case "dynamic_delay", "train_separation" -> condition;
                default -> false;
            };
            if (!known || (condition ? Schedule.CONDITION_TYPES.stream().anyMatch(t -> t.getFirst().equals(id))
                    : Schedule.INSTRUCTION_TYPES.stream().anyMatch(t -> t.getFirst().equals(id)))) return original;
            target = CreateTrainControl.location(id.getPath());
        }
        if (id.equals(target)) return original;
        var mapped = original.copy();
        mapped.putString("Id", target.toString());
        return mapped;
    }

    public static void importInto(MinecraftServer server) {
        var dir = server.getWorldPath(LevelResource.ROOT).resolve("data");
        var path = dir.resolve(SETTINGS + ".nbt");
        if (!Files.isRegularFile(path)) path = dir.resolve(SETTINGS + ".dat");
        if (!Files.isRegularFile(path)) return;
        Snapshot snapshot;
        try {
            snapshot = read(NbtIo.readCompressed(path, NbtAccounter.create(16L << 20)));
        } catch (IOException | RuntimeException ex) {
            LogUtils.getLogger().warn("Cannot import {}. The old file has not been changed.", path, ex);
            return;
        }
        snapshot.tags.stream().filter(v -> Timetable.tag(v.id()).isEmpty()).forEach(Timetable::putTag);
        snapshot.lines.stream().filter(v -> Timetable.line(v.id()).isEmpty()).forEach(Timetable::putLine);
        snapshot.categories.stream().filter(v -> Timetable.category(v.id()).isEmpty()).forEach(Timetable::putCategory);
        snapshot.hiddenStations.forEach(Timetable::hideStation);
        snapshot.hiddenTrains.forEach(Timetable::hideTrain);
        LogUtils.getLogger().info("Imported {} station groups, {} lines and {} service categories from {}",
            snapshot.tags.size(), snapshot.lines.size(), snapshot.categories.size(), path.getFileName());
    }

    record Snapshot(List<Timetable.Tag> tags, List<Timetable.Line> lines, List<Timetable.Category> categories,
                    List<String> hiddenStations, List<String> hiddenTrains) { }

    static Snapshot read(CompoundTag source) {
        var data = source.contains("data", Tag.TAG_COMPOUND) ? source.getCompound("data") : source;
        if (data.getInt("Version") > 2) throw new IllegalArgumentException("Unrecognised timetable version");
        var tags = new ArrayList<Timetable.Tag>();
        var lines = new ArrayList<Timetable.Line>();
        var categories = new ArrayList<Timetable.Category>();
        entries(data, data.contains("StationTags") ? "StationTags" : "RegisteredAliasData", (key, value) -> {
            String field = value.contains("TagName") ? "TagName" : "AliasName";
            String name = value.contains(field, Tag.TAG_STRING) ? value.getString(field) : value.getCompound(field).getString("Name");
            if (name.isBlank()) return;
            Map<String, String> platforms = new LinkedHashMap<>();
            for (String station : strings(value, "Stations")) platforms.put(station, "");
            for (var entry : value.getList("StationData", Tag.TAG_COMPOUND)) {
                var info = (CompoundTag) entry;
                String station = info.getString("Name");
                if (!station.isBlank()) platforms.put(station, info.getString("Platform"));
            }
            tags.add(new Timetable.Tag(id(value, key, name), name, platforms, false));
        });
        entries(data, "TrainLines", (key, value) -> {
            String name = value.getString("Name");
            // The link from a service to a line lives in its travel_section instruction, not the line record.
            if (!name.isBlank()) lines.add(new Timetable.Line(id(value, key, name), name, value.getInt("Color"), List.of()));
        });
        String groups = data.contains("TrainCategories") ? "TrainCategories"
            : data.contains("TrainGroups") ? "TrainGroups" : "RegisteredTrainGroups";
        entries(data, groups, (key, value) -> {
            String name = value.getString("Name");
            if (!name.isBlank()) categories.add(new Timetable.Category(id(value, key, name), name, value.getInt("Color")));
        });
        return new Snapshot(tags, lines, categories, strings(data, "StationBlacklist"), strings(data, "TrainBlacklist"));
    }

    private static void entries(CompoundTag data, String key, BiConsumer<String, CompoundTag> accept) {
        var values = data.getCompound(key);
        for (String id : values.getAllKeys()) accept.accept(id, values.getCompound(id));
        for (Tag value : data.getList(key, Tag.TAG_COMPOUND)) accept.accept("", (CompoundTag) value);
    }

    private static List<String> strings(CompoundTag data, String key) {
        return data.getList(key, Tag.TAG_STRING).stream().map(Tag::getAsString).filter(s -> !s.isBlank()).toList();
    }

    private static UUID id(CompoundTag value, String key, String name) {
        if (value.hasUUID("Id")) return value.getUUID("Id");
        return reference(key.isBlank() ? name : key);
    }

    static UUID reference(String name) {
        if (name.isBlank()) return null;
        try {
            return UUID.fromString(name);
        } catch (IllegalArgumentException ignored) {
            // Version 1 schedules used names. The global table used the same UTF-8 name UUIDs.
            return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
        }
    }
}
