package net.createtraincontrol.timetable;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import com.simibubi.create.content.trains.track.TrackMaterial;
import net.createmod.catnip.data.Couple;
import com.simibubi.create.content.trains.schedule.condition.ScheduleWaitCondition;
import com.simibubi.create.content.trains.schedule.destination.ScheduleInstruction;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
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
    public static void preserveNativePointAndApplyCostOnBothEdges(GameTestHelper h) {
        var graph = new TrackGraph();
        var level = h.getLevel();
        var origin = Vec3.atCenterOf(h.absolutePos(new BlockPos(2, 31, 2)));
        var points = new java.util.ArrayList<TrackNodeLocation.DiscoveredLocation>();
        for (int i = 0; i < 3; i++) {
            var point = new TrackNodeLocation.DiscoveredLocation(level, origin.add(0, 0, i * 60))
                .withNormal(new Vec3(0, 1, 0)).materialA(TrackMaterial.ANDESITE);
            points.add(point);
            graph.createNodeIfAbsent(point);
            if (i > 0) graph.connectNodes(level, points.get(i - 1), point, null);
        }
        Create.RAILWAYS.putGraphWithDefaultGroup(graph);
        try {
            var first = graph.locateNode(points.get(0));
            var second = graph.locateNode(points.get(1));
            var car = new Carriage(new CarriageBogey(AllBlocks.SMALL_BOGEY.get(), false, new CompoundTag()), null, 0);
            car.presentConductors = Couple.create(true, true);
            car.getDimensional(level.dimension());
            for (var wheel : List.of(car.getLeadingPoint(), car.getTrailingPoint())) {
                wheel.node1 = first;
                wheel.node2 = second;
                wheel.edge = graph.getConnectionsFrom(first).get(second);
            }
            car.getLeadingPoint().position = 12;
            car.getTrailingPoint().position = 10;
            var train = new Train(UUID.randomUUID(), UUID.randomUUID(), graph, List.of(car), List.of(), true, 0);
            var station = EdgePointType.STATION.create();
            station.setId(UUID.randomUUID());
            station.setLocation(Couple.create(points.get(1), points.get(2)), 48);
            station.name = "Marker target";
            graph.addPoint(EdgePointType.STATION, station);
            var plain = train.navigation.findPathTo(station, Double.MAX_VALUE);
            h.assertTrue(plain != null, "A normal forward route must exist");
            for (int i = 0; i < 2; i++) {
                var marker = LegacyPenalty.TYPE.create();
                marker.setId(UUID.randomUUID());
                marker.setLocation(Couple.create(points.get(i), points.get(i + 1)), 30);
                graph.addPoint(LegacyPenalty.TYPE, marker);
                var weighted = train.navigation.findPathTo(station, Double.MAX_VALUE);
                h.assertTrue(weighted != null && weighted.distance == plain.distance
                    && Math.abs(weighted.cost - plain.cost - (i + 1) * 50) < .001,
                    "Add exactly 50 per anchor without changing distance on edge " + i
                        + ", plain=" + plain.cost + ", weighted=" + (weighted == null ? "no route" : weighted.cost));
                train.occupiedObservers.add(marker.getId());
                LegacyPenalty.observe(train);
                h.assertTrue(marker.passing(), "An occupied marker produces a detection pulse");
                train.occupiedObservers.clear();
                if (i == 1) {
                    marker.update(level, LegacyAnchor.effective(5, 15));
                    var reduced = train.navigation.findPathTo(station, Double.MAX_VALUE);
                    h.assertTrue(reduced != null && Math.abs(reduced.cost - plain.cost - 50) < .001,
                        "Full redstone input cancels only this anchor's extra cost");
                }
            }
            h.assertTrue(LegacyAnchor.effective(100, 3) == 800 && LegacyAnchor.effective(5, 0) == 50, "Analog scaling");
        } finally {
            Create.RAILWAYS.removeGraphAndGroup(graph);
        }
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void readLegacyAnchorListWithoutOverwritingCurrentValues(GameTestHelper h) {
        var key = OLD + "penalty_anchor";
        var source = new CompoundTag();
        var marker = new CompoundTag();
        marker.putUUID("Id", UUID.randomUUID());
        marker.putInt("Penalty", 50);
        var changed = marker.copy();
        changed.putInt("Penalty", 400);
        var other = marker.copy();
        other.putUUID("Id", UUID.randomUUID());
        source.put(key, list(marker, other));
        String nativeKey = LegacyPenalty.TYPE.getId().toString();
        source.put(nativeKey, list(changed));
        var before = source.copy();
        var mapped = LegacyPenalty.remap(source);
        boolean oldActive = ModList.get().isLoaded(LegacyTimetable.HANDSET.getNamespace())
            || EdgePointType.TYPES.containsKey(ResourceLocation.parse(key));
        h.assertTrue(source.equals(before) && mapped.get(nativeKey).equals(oldActive ? list(changed) : list(changed, other)),
            "Import missing marker UUIDs only, and leave registered third-party IDs alone");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void oldStationEquipmentPreservesBlockData(GameTestHelper h) {
        if (ModList.get().isLoaded(LegacyTimetable.HANDSET.getNamespace())) {
            h.succeed();
            return;
        }
        var registries = h.getLevel().registryAccess();
        var names = new java.util.ArrayList<>(LegacyFixtures.DISPLAYS);
        names.addAll(List.of("train_station_clock", "navigator_lectern", "penalty_anchor"));
        for (String name : names) {
            var id = ResourceLocation.parse(OLD + name);
            var block = BuiltInRegistries.BLOCK.get(id);
            boolean anchor = name.equals("penalty_anchor");
            h.assertTrue(anchor ? block instanceof LegacyAnchor : block instanceof LegacyFixtures.Fixture, "Read placed " + id);
            var item = block.asItem();
            h.assertTrue(LegacyFixtures.isRecoveryItem(item), "Recoverable " + id);
            if (!name.equals("navigator_lectern")) {
                h.assertTrue(BuiltInRegistries.ITEM.get(id) == item, "Read held " + id);
            }
            String type = name.startsWith("advanced_display") ? "advanced_display" : name;
            var old = anchor ? new LegacyAnchor.Entity(BlockPos.ZERO, block.defaultBlockState()).saveWithFullMetadata(registries)
                : new CompoundTag();
            old.putString("id", OLD + type + "_block_entity");
            if (anchor) old.putInt("ScrollValue", 72);
            else old.putString("Filter", "星見台 1");
            old.put("DisplaySettings", named("Retained"));
            var before = old.copy();
            var state = block.defaultBlockState();
            var be = BlockEntity.loadStatic(BlockPos.ZERO, state, old, registries);
            h.assertTrue((anchor ? be instanceof LegacyAnchor.Entity : be instanceof LegacyFixtures.FixtureData)
                && before.equals(old), "Load " + name + " read-only");
            var saved = be.saveWithFullMetadata(registries);
            h.assertTrue(saved.getCompound("CrtNavigatorData").getCompound("DisplaySettings").equals(old.get("DisplaySettings")),
                "Retain legacy settings");
            var stack = new ItemStack(block);
            be.saveToItem(stack, registries);
            BlockEntity replacement = anchor ? new LegacyAnchor.Entity(BlockPos.ZERO, state) : new LegacyFixtures.FixtureData(BlockPos.ZERO, state);
            replacement.loadWithComponents(stack.get(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA).copyTag(), registries);
            h.assertTrue(replacement.saveWithFullMetadata(registries).getCompound("CrtNavigatorData")
                .equals(saved.getCompound("CrtNavigatorData")), "No loss on re-placement or nested backups");
            h.assertTrue(!be.getUpdateTag(registries).contains("CrtNavigatorData"), "Archived settings stay on the server");
            if (anchor) h.assertTrue(((LegacyAnchor.Entity) replacement).cost() == 720, "Anchor tuning uses steps of ten");
        }
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void oldSearchesArePairsAndOnlyMeasuredMatchingLegsAreReused(GameTestHelper h) {
        var history = new CompoundTag();
        var query = new CompoundTag();
        query.putString("Start", "駒込");
        query.putString("End", "西日暮里");
        query.putLong("creationTime", 25);
        var invalid = query.copy();
        invalid.putString("End", "Invalid\nstation");
        history.put("Queries", list(query, invalid));
        history.put("Pinned", list(query.copy()));
        var owner = new CompoundTag();
        owner.put("RecentSearchQueries", history);
        h.assertTrue(LegacyJourneys.queries(owner).equals(List.of(new LegacyJourneys.Query("駒込", "西日暮里", true, 25))),
            "Show one safe pinned pair, without resolving saved departures");

        var train = new CompoundTag();
        var id = UUID.randomUUID();
        train.putUUID("TrainId", id);
        var stops = new CompoundTag();
        for (int entry : List.of(3, 5)) {
            var stop = new CompoundTag();
            stop.putString("Station", entry == 3 ? "A" : "B");
            stop.putInt("Visits", 3);
            var leg = new CompoundTag();
            leg.putInt("Reference", 1200);
            leg.putBoolean("Seeded", entry == 3);
            stop.put("Leg", leg);
            stops.put(String.valueOf(entry), stop);
        }
        train.put("Stops", stops);
        var data = new CompoundTag();
        data.put("Trains", keyed(id, train));
        var before = data.copy();
        var samples = LegacyJourneys.samples(data).get(id);
        h.assertTrue(before.equals(data) && LegacyJourneys.ticks(samples, 3, 5, "A", "B") == 1200, "Exact observed leg");
        h.assertTrue(LegacyJourneys.ticks(samples, 5, 3, "B", "A") == 0, "Ignore seeded legs");
        h.assertTrue(LegacyJourneys.ticks(samples, 3, 5, "X", "B") == 0, "Ignore changed origin");
        h.assertTrue(LegacyJourneys.ticks(samples, 3, 5, "A", "C") == 0, "Ignore changed destination");
        h.assertTrue(LegacyJourneys.ticks(samples, 4, 5, "A", "B") == 0, "Ignore changed entry");
        h.succeed();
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
