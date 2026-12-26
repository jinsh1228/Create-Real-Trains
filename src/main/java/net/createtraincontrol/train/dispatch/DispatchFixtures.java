package net.createtraincontrol.train.dispatch;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.simibubi.create.content.trains.entity.Train;
import net.createtraincontrol.timetable.Timetable;

/** Service definitions shared by dispatch game tests and generated demonstration worlds. */
final class DispatchFixtures {
    private DispatchFixtures() {}

    static Timetable.Line line(String name) {
        for (var line : Timetable.lines()) if (line.name().equals(name)) return line;
        var line = new Timetable.Line(UUID.randomUUID(), name, 0x62c5af, List.of());
        Timetable.putLine(line);
        return line;
    }

    static Timetable.Tag group(String name, Map<String, String> platforms) {
        var tag = new Timetable.Tag(UUID.randomUUID(), name, Map.copyOf(platforms), false);
        Timetable.putTag(tag);
        return tag;
    }

    /** Isolate departure-board filtering from clock advancement and the timetable's prediction pass. */
    static Timetable.Visit departure(Train train, String stationName, int entry, long arrival, long departure) {
        var station = new Timetable.Station(stationName, stationName, null, "1", false);
        var times = new Timetable.Times(arrival, departure);
        var stop = new Timetable.Stop(entry, stationName, station, station, times, times, 0, Timetable.State.UPCOMING,
            Timetable.Line.NONE, Timetable.Category.NONE, station);
        var view = new Timetable.TrainView(train.id, train.name.getString(), train.carriages.size(), Timetable.Line.NONE,
            Timetable.Category.NONE, station, Timetable.Station.NONE, false,
            new Timetable.Position(null, null, java.util.Set.of(), 0, -1), 0, false, "", train.owner, Timetable.Status.EN_ROUTE);
        return new Timetable.Visit(view, new Timetable.Journey(false, List.of(stop)), stop);
    }
}
