package net.createtraincontrol.announce;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.station.GlobalStation;
import net.createtraincontrol.timetable.Timetable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Station groups map a single passenger-facing name to separate Create platforms. */
final class StationNames {
    record Name(String station, String platform) { }

    private StationNames() { }

    static Map<String, Name> groups() {
        var out = new HashMap<String, Name>();
        for (var tag : Timetable.stationTags()) {
            for (String raw : tag.platforms().keySet()) {
                var station = Timetable.station(raw);
                if (!station.hidden()) out.put(raw, new Name(station.displayName(), station.platform()));
            }
        }
        return Map.copyOf(out);
    }

    /** Whether a speaker set to {@code station} and {@code platform} ("" for all) plays for a station block named {@code name}. */
    static boolean plays(String station, String platform, Name name) {
        return !station.isEmpty() && name.station().equals(station) && (platform.isEmpty() || platform.equals(name.platform()));
    }

    static Name of(GlobalStation station, Map<String, Name> groups) {
        return groups.getOrDefault(station.name, new Name(station.name, ""));
    }

    static List<GlobalStation> stations() {
        List<GlobalStation> out = new ArrayList<>();
        Create.RAILWAYS.trackNetworks.values().forEach(graph -> out.addAll(graph.getPoints(EdgePointType.STATION)));
        return out;
    }

    /** Every station and platform, sorted, each once: what a platform speaker can be set to. */
    static List<Name> all() {
        Map<String, Name> groups = groups();
        Set<Name> out = new LinkedHashSet<>();
        stations().stream().filter(station -> !Timetable.station(station.name).hidden()).map(station -> of(station, groups))
            .sorted(Comparator.comparing(Name::station).thenComparing(Name::platform)).forEach(out::add);
        return List.copyOf(out);
    }
}
