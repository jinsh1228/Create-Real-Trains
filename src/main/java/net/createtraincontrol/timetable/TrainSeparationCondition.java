package net.createtraincontrol.timetable;

import java.util.ArrayDeque;
import java.util.List;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.regex.Pattern;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.condition.ScheduledDelay;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.foundation.gui.ModularGuiLineBuilder;
import net.createmod.catnip.data.Glob;
import net.createmod.catnip.data.Pair;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** Minimum headway based on actual departures. Enforced after the dwell, immediately before booking a path. */
public final class TrainSeparationCondition extends ScheduledDelay {
    static final ResourceLocation ID = CreateTrainControl.location("train_separation");
    private static final String KEY = "create_real_trains.schedule.condition.train_separation";
    private static final WeakHashMap<Level, ArrayDeque<Departure>> history = new WeakHashMap<>();
    record Departure(long tick, String station, UUID id, String name, UUID line, UUID category) { }

    TrainSeparationCondition() { data.putInt("Ticks", 100); }

    @Override public ResourceLocation getId() { return ID; }
    @Override public Pair<ItemStack, Component> getSummary() {
        return Pair.of(new ItemStack(Items.REPEATER), Component.translatable(KEY + ".summary", spacing()));
    }

    @Override public void initConfigurationWidgets(ModularGuiLineBuilder builder) {
        builder.addScrollInput(0, 40, (input, label) -> input.titled(Component.translatable(KEY + ".ticks"))
            .withRange(0, 72001).withShiftStep(20), "Ticks");
        builder.addSelectionScrollInput(43, 38, (input, label) -> input.forOptions(List.<Component>of(
            Component.translatable(KEY + ".any"), Component.translatable(KEY + ".line"),
            Component.translatable(KEY + ".category"), Component.translatable(KEY + ".name")))
            .titled(Component.translatable(KEY)), "TrainFilter");
        builder.addTextInput(84, 37, (box, hint) -> {
            box.setMaxLength(128);
            hint.withTooltip(List.of(Component.translatable(KEY + ".station")));
        }, "StationFilter");
    }

    @Override public int totalWaitTicks() { return 0; }
    @Override public boolean tickCompletion(Level level, Train train, CompoundTag context) { return true; }

    int spacing() {
        return Math.max(0, data.contains("Ticks") ? data.getInt("Ticks") : super.totalWaitTicks());
    }

    private static Departure service(Train train, long now, String station) {
        var view = Timetable.train(train.id).orElse(null);
        return new Departure(now, station, train.id, train.name.getString(),
            view == null ? null : view.line().id(), view == null ? null : view.category().id());
    }

    public static void departed(Train train, Level level) {
        if (level.isClientSide) return;
        var station = train.getCurrentStation();
        if (station == null) return;
        var events = history.computeIfAbsent(level, l -> new ArrayDeque<>());
        if (events.size() >= 4096) events.removeLast();
        events.addFirst(service(train, level.getGameTime(), station.name));
    }

    public static boolean hold(Train train, Level level) {
        var events = history.get(level);
        var schedule = train.runtime.schedule;
        if (events == null || events.isEmpty() || train.currentStation == null || schedule == null || schedule.entries.isEmpty()) return false;
        int index = train.runtime.currentEntry - 1;
        if (index < 0 && schedule.cyclic) index = schedule.entries.size() - 1;
        if (index < 0 || index >= schedule.entries.size()) return false;
        var stop = schedule.entries.get(index);
        if (!(stop.instruction instanceof DestinationInstruction destination)) return false;
        for (var group : stop.conditions) for (var condition : group) {
            if (!(condition instanceof TrainSeparationCondition separation) || separation.spacing() <= 0) continue;
            String override = separation.data.getString("StationFilter");
            List<String> stations = !override.isBlank() ? List.of(override)
                : destination instanceof PrioritizedDestinationInstruction priority ? priority.getFilters() : List.of(destination.getFilter());
            if (separation.waiting(service(train, level.getGameTime(), ""), stations, events)) return true;
        }
        return false;
    }

    boolean waiting(Departure now, List<String> stations, Iterable<Departure> events) {
        int interval = spacing();
        List<Pattern> filters = stations.stream().map(s -> Pattern.compile(Glob.toRegexPattern(s, ""))).toList();
        for (var other : events) {
            if (now.tick - other.tick >= interval) break;
            if (other.id.equals(now.id)) continue;
            boolean applies = switch (data.getInt("TrainFilter")) {
                case 1 -> now.line != null && now.line.equals(other.line);
                case 2 -> now.category != null && now.category.equals(other.category);
                case 3 -> now.name.equals(other.name);
                default -> true;
            };
            if (applies && filters.stream().anyMatch(p -> p.matcher(other.station).matches())) return true;
        }
        return false;
    }
}
