package net.createtraincontrol.timetable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.DiscoveredPath;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.foundation.gui.ModularGuiLineBuilder;
import net.createmod.catnip.data.Glob;
import net.createmod.catnip.data.Pair;
import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.train.dispatch.DispatchPlans;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Preferred platforms in descending priority. An exact platform locked by dispatch still takes precedence. */
public final class PrioritizedDestinationInstruction extends DestinationInstruction {
    public static final ResourceLocation ID = CreateTrainControl.location("prioritized_destination_instruction");
    private static final String KEY = "create_real_trains.schedule.instruction.prioritized_destination_instruction";

    @Override public ResourceLocation getId() { return ID; }

    public List<String> getFilters() {
        String text = data.getString("Text");
        var filters = text.isBlank() ? data.getList("Filters", Tag.TAG_STRING).stream().map(Tag::getAsString)
            : Arrays.stream(text.split("\\|", 21)).map(String::strip);
        return filters.filter(s -> !s.isBlank() && s.length() <= 256 && s.chars().filter(c -> c == '*').count() <= 3)
            .distinct().limit(20).toList();
    }

    @Override public String getFilter() { return getFilters().stream().findFirst().orElse(""); }

    @Override public Pair<ItemStack, Component> getSummary() {
        return Pair.of(getSecondLineIcon(), Component.literal(String.join(" → ", getFilters())));
    }

    @Override public void initConfigurationWidgets(ModularGuiLineBuilder builder) {
        builder.addTextInput(0, 121, (box, hint) -> {
            box.setMaxLength(512);
            hint.withTooltip(List.of(Component.translatable(KEY + ".hint")));
        }, "Text");
    }

    @Override public DiscoveredPath start(ScheduleRuntime runtime, Level level) {
        var train = runtime.train;
        if (train.graph == null || !train.hasForwardConductor() && !train.hasBackwardConductor()
                || DispatchPlans.stopAt(train, runtime.currentEntry) != null) return super.start(runtime, level);
        boolean avoidTrains = !data.contains("AvoidTrains") || data.getBoolean("AvoidTrains");
        boolean avoidRed = !data.contains("AvoidRedSignal") || data.getBoolean("AvoidRedSignal");
        int allowance = data.contains("DetourAllowance") ? data.getInt("DetourAllowance") : 500;
        DiscoveredPath fallback = null;
        boolean any = false;
        for (String filter : getFilters()) {
            var pattern = Pattern.compile(Glob.toRegexPattern(filter, ""));
            var matching = new ArrayList<GlobalStation>();
            var clear = new ArrayList<GlobalStation>();
            for (var station : train.graph.getPoints(EdgePointType.STATION)) {
                if (!pattern.matcher(station.name).matches()) continue;
                matching.add(station);
                var other = station.getNearestTrain();
                if (avoidTrains && other != null && other != train || avoidRed && occupied(train, station)) continue;
                clear.add(station);
            }
            if (matching.isEmpty()) continue;
            any = true;
            var preferred = train.navigation.findPathTo(matching, Double.MAX_VALUE);
            if (preferred == null) continue;
            if (fallback == null) fallback = preferred;
            var candidate = clear.contains(preferred.destination) ? preferred : clear.isEmpty() ? null
                : train.navigation.findPathTo(clear, Double.MAX_VALUE);
            if (candidate != null && (allowance < 0 || Math.abs(candidate.distance) <= Math.abs(fallback.distance) + allowance)) {
                return candidate;
            }
        }
        if (fallback != null && !data.getBoolean("WaitInstead")) return fallback;
        if (fallback == null) {
            if (any) train.status.failedNavigation();
            else train.status.failedNavigationNoTarget(String.join(", ", getFilters()));
        }
        runtime.startCooldown();
        return null;
    }

    private static boolean occupied(Train train, GlobalStation station) {
        var from = train.graph.locateNode(station.edgeLocation.getFirst());
        var to = train.graph.locateNode(station.edgeLocation.getSecond());
        if (from == null || to == null) return false;
        var edge = train.graph.getConnectionsFrom(from).get(to);
        if (edge == null) return false;
        var id = edge.getEdgeData().getGroupAtPosition(train.graph, station.getLocationOn(edge));
        var group = id == null ? null : Create.RAILWAYS.signalEdgeGroups.get(id);
        return group != null && !group.fallbackGroup && group.isOccupiedUnless(train);
    }
}
