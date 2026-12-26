package net.createtraincontrol.timetable;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.*;
import net.createtraincontrol.timetable.PassengerRoutes.Platforms;
import net.createtraincontrol.timetable.PassengerRoutes.Segment;
import net.createtraincontrol.timetable.PassengerRoutes.ServiceCall;
import net.createtraincontrol.timetable.Timetable.*;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PassengerRoutesTest {
    private static final UUID GRAPH = UUID.randomUUID();
    private static final Station A = station("A"), B = station("B"), C = station("C");

    private static Station station(String name) {
        return new Station(name, name, null, "", false);
    }

    private static Stop stop(int entry, Station station, long at) {
        return new Stop(entry, station.name(), station, station, new Times(at, at), Times.UNKNOWN, 10,
            State.UPCOMING, Line.NONE, Category.NONE, Station.NONE);
    }

    private static TrainView train(String name, boolean cancelled) {
        return new TrainView(UUID.randomUUID(), name, 4, Line.NONE, Category.NONE, Station.NONE, Station.NONE,
            false, null, 0, cancelled, "", null, Status.EN_ROUTE);
    }

    private static ServiceCall passenger(Stop stop) {
        return new ServiceCall(stop.station(), true, false, 0);
    }

    private static final PassengerRoutes.Departure TIMETABLE = (stop, arrival, earliest) -> earliest;

    private static void run(List<Segment> out, String name, Stop... calls) {
        PassengerRoutes.append(out, train(name, false), new Journey(false, List.of(calls)), GRAPH,
            PassengerRoutesTest::passenger, TIMETABLE);
    }

    @Test
    void menuButtonsKeepTheSelectedNamesIncludingSpacesQuotesAndJapanese() throws CommandSyntaxException {
        for (String name : List.of("東京", "East Yard", "A \"West\"", "A\\B", "2番線", "新宿・品川")) {
            var command=PassengerRoutes.routeCommand(name,"大崎 1",45);
            assertEquals(List.of(name,"大崎 1","45"),PassengerRoutes.words(command.substring("/crtroute ".length())));
        }
    }

    @Test
    void laterExpressBeatsDirectButOnlyWhenConnectionCanBeMade() {
        var services = new ArrayList<Segment>();
        run(services, "Local", stop(0, A, 5), stop(1, C, 90));
        run(services, "Express", stop(0, B, 40), stop(1, C, 60));
        run(services, "Shuttle", stop(0, A, 10), stop(1, B, 20));
        services.sort(PassengerRoutes.ORDER);
        var fastest = PassengerRoutes.earliest(services, "A", "C", 0, 20);
        assertEquals(List.of("Shuttle", "Express"), fastest.stream().map(PassengerRoutes.Leg::name).toList());
        assertEquals(60, fastest.getLast().to().arrival());
        assertEquals("Local", PassengerRoutes.earliest(services, "A", "C", 0, 21).getFirst().name());
        assertTrue(PassengerRoutes.earliest(services, "A", "C", 11, 0).isEmpty());
    }

    @Test
    void sharedDisplayNameDoesNotJoinDifferentStationsButTagsConnectSeparateGraphs() {
        UUID hub = UUID.randomUUID();
        var arrival = new Station("East 1", "Central", hub, "1", false);
        var other = new Station("West 1", "Central", UUID.randomUUID(), "1", false);
        var transfer = new Station("East 2", "Central", hub, "2", false);
        var trips = new ArrayList<Segment>();
        run(trips, "A", stop(0, A, 0), stop(1, arrival, 20));
        run(trips, "Wrong line", stop(0, other, 25), stop(1, C, 35));
        assertTrue(PassengerRoutes.earliest(trips, "A", "C", 0, 0).isEmpty());
        PassengerRoutes.append(trips, train("East", false), new Journey(false, List.of(stop(0, transfer, 30), stop(1, C, 70))),
            UUID.randomUUID(), PassengerRoutesTest::passenger, TIMETABLE);
        var route = PassengerRoutes.earliest(trips, "A", "C", 0, 10);
        assertEquals(2, route.size());
        assertEquals("East", route.getLast().name());
        assertEquals("Wrong line", PassengerRoutes.earliest(trips, "Central", "C", 0, 0).getFirst().name());
        assertEquals("East", PassengerRoutes.earliest(trips, "East 2", "C", 0, 0).getFirst().name());
    }

    @Test
    void identicalRawNamesOnDisconnectedGraphsNeverCreateAFreeTransfer() {
        var trips = new ArrayList<Segment>();
        run(trips, "A", stop(0, A, 0), stop(1, B, 20));
        PassengerRoutes.append(trips, train("B", false), new Journey(false, List.of(stop(0, B, 30), stop(1, C, 70))),
            UUID.randomUUID(), PassengerRoutesTest::passenger, TIMETABLE);
        assertTrue(PassengerRoutes.earliest(trips, "A", "C", 0, 0).isEmpty());
    }

    @Test
    void hiddenStopsAllowThroughTravelButDeadheadsAndCancelledTrainsDoNot() {
        var hidden = new Station("Yard", "Yard", null, "", true);
        var journey = new Journey(false, List.of(stop(0, A, 0), stop(1, hidden, 10), stop(2, C, 20)));
        var trips = new ArrayList<Segment>();
        PassengerRoutes.append(trips, train("Cancelled", true), journey, GRAPH, PassengerRoutesTest::passenger, TIMETABLE);
        PassengerRoutes.append(trips, train("Depot", false), journey, GRAPH,
            s -> new ServiceCall(s.station(), s.entryIndex() != 1, false, 0), TIMETABLE);
        PassengerRoutes.append(trips, train("Turnback", false), journey, GRAPH,
            s -> new ServiceCall(s.station(), true, s.entryIndex() == 1, 0), TIMETABLE);
        assertTrue(trips.isEmpty());
        PassengerRoutes.append(trips, train("Direct", false), journey, GRAPH, PassengerRoutesTest::passenger, TIMETABLE);
        assertTrue(PassengerRoutes.earliest(trips, "A", "Yard", 0, 0).isEmpty());
        assertEquals("Direct", PassengerRoutes.earliest(trips, "A", "C", 0, 1200).getFirst().name());
    }

    @Test
    void dispatchHoldPreservesMinimumDwellAndRejectsMissedTransfer() {
        var trips = new ArrayList<Segment>();
        var b = new Stop(1, "B", B, B, new Times(200, 240), Times.UNKNOWN, 200,
            State.UPCOMING, Line.NONE, Category.NONE, C);
        var journey = new Journey(false, List.of(stop(0, A, 0), b, stop(2, C, 300)));
        PassengerRoutes.append(trips, train("Held", false), journey, GRAPH,
            s -> new ServiceCall(s.station(), true, false, s == b ? 40 : 0),
            (s, arrival, earliest) -> {
                if (s == b) assertEquals(300, arrival);
                return s.entryIndex() == 0 ? 100 : earliest;
            });
        assertEquals(340, trips.getLast().from().departure());
        assertEquals(400, trips.getLast().to().arrival());
        run(trips, "Connection", stop(0, C, 380), stop(1, station("D"), 440));
        trips.sort(PassengerRoutes.ORDER);
        assertTrue(PassengerRoutes.earliest(trips, "A", "D", 0, 0).isEmpty());
    }

    @Test
    void hiddenCallAppliesItsOwnHoldAndScheduledSlackCanAbsorbIt() {
        var hidden = new Station("Yard", "Yard", null, "", true);
        var b = new Stop(2, "B", B, B, new Times(200, 360), Times.UNKNOWN, 100,
            State.UPCOMING, Line.NONE, Category.NONE, C);
        var journey = new Journey(false, List.of(stop(0, A, 0), stop(1, hidden, 100), b, stop(3, C, 400)));
        var trips = new ArrayList<Segment>();
        PassengerRoutes.append(trips, train("Held", false), journey, GRAPH,
            s -> new ServiceCall(s.station(), true, false, s == b ? 40 : 0),
            (s, arrival, earliest) -> s.station() == hidden ? 200 : earliest);
        assertEquals(300, trips.getFirst().to().arrival());
        assertEquals(360, trips.getLast().from().departure());
        assertEquals(400, trips.getLast().to().arrival());
    }

    @Test
    void missingPlatformCutsOffTheRestOfThisTrainEvenIfTheNameExistsElsewhere() {
        var platforms = new Platforms(Set.of("A", "B", "D", "E"));
        var journey = new Journey(false, List.of(stop(0, A, 0), stop(1, B, 10), stop(2, C, 20),
            stop(3, station("D"), 30), stop(4, station("E"), 40)));
        var trips = new ArrayList<Segment>();
        PassengerRoutes.append(trips, train("Broken", false), journey, GRAPH,
            s -> new ServiceCall(platforms.resolve(s, List.of()), true, false, 0), TIMETABLE);
        assertEquals(1, trips.size());
        assertEquals(B, trips.getFirst().to().station());
        assertEquals(Station.NONE, platforms.resolve(stop(2, C, 20), List.of("C", "D")));
    }

    @Test
    void unresolvedWildcardAllowsThroughTravelOnlyWithMatchingPlatforms() {
        var platforms = new Platforms(Set.of("A", "B East 1", "B East 2", "C"));
        var unknown = new Stop(1, "B*East*", Station.NONE, Station.NONE, new Times(10, 10),
            Times.UNKNOWN, 10, State.UPCOMING, Line.NONE, Category.NONE, C);
        var journey = new Journey(false, List.of(stop(0, A, 0), unknown, stop(2, C, 20)));
        var trips = new ArrayList<Segment>();
        PassengerRoutes.append(trips, train("Direct", false), journey, GRAPH,
            s -> new ServiceCall(platforms.resolve(s, List.of()), true, false, 0), TIMETABLE);
        assertEquals(1, trips.size());
        assertEquals(C, trips.getFirst().to().station());
        assertTrue(PassengerRoutes.earliest(trips, "A", "B East 1", 0, 0).isEmpty());
        assertNull(new Platforms(Set.of("B West 1")).resolve(unknown, List.of()));
    }

    @Test
    void throughRiderKeepsSeatWhileBetterConnectionAtIntermediateStopIsMissed() {
        var services = new ArrayList<Segment>();
        run(services, "Through", stop(0, A, 10), stop(1, B, 20), stop(2, C, 80));
        run(services, "Express", stop(0, B, 21), stop(1, C, 50));
        services.sort(PassengerRoutes.ORDER);
        var result = PassengerRoutes.earliest(services, "A", "C", 0, 600);
        assertEquals(1, result.size());
        assertEquals(80, result.getFirst().to().arrival());
        assertEquals(10, result.getFirst().from().departure());
    }

    @Test
    void ringStartsAtCurrentVisitAndDoesNotInventAnotherCycle() {
        var now = new Stop(2, "A", A, A, new Times(0, 5), Times.UNKNOWN, 1, State.CURRENT, Line.NONE, Category.NONE, C);
        var journey = new Journey(true, List.of(stop(0, B, 20), stop(1, C, 30), now));
        var services = new ArrayList<Segment>();
        PassengerRoutes.append(services, train("Ring", false), journey, GRAPH, PassengerRoutesTest::passenger, TIMETABLE);
        assertEquals(1, PassengerRoutes.earliest(services, "A", "C", 0, 600).size());
        assertTrue(PassengerRoutes.earliest(services, "C", "A", 0, 0).isEmpty());
    }

    @Test
    void acceptsJapaneseAndQuotedNames() throws CommandSyntaxException {
        assertEquals(List.of("新宿", "品川", "45"), PassengerRoutes.words("新宿 品川 45"));
        assertEquals(List.of("West Yard", "北口"), PassengerRoutes.words("\"West Yard\" 北口"));
        assertTrue(PassengerRoutes.words("A B 5 10").isEmpty());
        assertTrue(PassengerRoutes.words("\"A\"B").isEmpty());
    }
}
