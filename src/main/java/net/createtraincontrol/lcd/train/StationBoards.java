package net.createtraincontrol.lcd.train;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import net.createtraincontrol.timetable.Timetable;
import net.createtraincontrol.timetable.Timetable.Journey;
import net.createtraincontrol.timetable.Timetable.Line;
import net.createtraincontrol.timetable.Timetable.Station;
import net.createtraincontrol.timetable.Timetable.State;
import net.createtraincontrol.timetable.Timetable.Stop;
import net.createtraincontrol.timetable.Timetable.Visit;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.createtraincontrol.lcd.network.StationPayloads;
import net.createtraincontrol.train.dispatch.DispatchPlans;
import net.createtraincontrol.train.dispatch.LineDispatch;
import net.createtraincontrol.train.dispatch.RailServices;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.IntPredicate;

public final class StationBoards {
    // Enough for a concourse board listing a whole station; platform boards show fewer.
    private static final int MAX_ROWS = 20;
    /** Stations before this one that a board's train-position strip can show. */
    static final int APPROACH_STOPS = 3;
    /** Later stops of a departure, for a board's "for X, Y and Z" direction line. */
    static final int VIA_STOPS = 8;
    private static final int MAX_TARGETS = 128;
    private static final Map<String, Cached> CACHE = new LinkedHashMap<>();
    private static final Map<UUID, Window> REQUESTS = new HashMap<>();
    private static boolean reportedError;

    private record Cached(long tick, String json) {}

    private static final class Window {
        long started = System.nanoTime();
        int boards;
        int catalogs;
    }

    private StationBoards() {}

    private static boolean allow(ServerPlayer player, boolean catalog) {
        long now = System.nanoTime();
        var window = REQUESTS.computeIfAbsent(player.getUUID(), id -> new Window());
        if (now - window.started >= TimeUnit.SECONDS.toNanos(1)) {
            window.started = now;
            window.boards = window.catalogs = 0;
        }
        if (catalog) {
            if (window.catalogs >= 4) return false;
            window.catalogs++;
        } else {
            if (window.boards >= 16) return false;
            window.boards++;
        }
        return true;
    }

    public static boolean allowCatalog(ServerPlayer player) {
        return allow(player, true);
    }

    public static void catalog(ServerPlayer player, StationPayloads.CatalogRequest request) {
        if (!allow(player, true)) return;
        var options = new ArrayList<StationPayloads.Option>();
        String filter = request.filter().strip().toLowerCase(Locale.ROOT);
        try {
            if (request.byTag()) {
                for (var tag : Timetable.stationTags()) {
                    String label = text(tag.name());
                    if (!tag.hidden() && label.toLowerCase(Locale.ROOT).contains(filter)) {
                        options.add(new StationPayloads.Option(new StationTarget("tag", tag.id().toString()).key(), label));
                    }
                }
            } else {
                for (String name : Timetable.active() ? Timetable.knownStations() : TimetableBoards.stations()) {
                    if (!name.isBlank() && name.length() <= StationTarget.MAX_NAME && name.toLowerCase(Locale.ROOT).contains(filter)
                        && !Timetable.station(name).hidden()) {
                        options.add(new StationPayloads.Option(new StationTarget("name", name).key(), name));
                    }
                }
            }
            options.sort(Comparator.comparing(StationPayloads.Option::label, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(StationPayloads.Option::key));
        } catch (RuntimeException | LinkageError error) {
            report(error);
            options.clear();
        }
        PacketDistributor.sendToPlayer(player, new StationPayloads.Catalog(request.request(),
                options.subList(0, Math.min(options.size(), StationPayloads.MAX_OPTIONS)), options.size() > StationPayloads.MAX_OPTIONS));
    }

    public static void request(ServerPlayer player, StationPayloads.BoardRequest request) {
        if (!allow(player, false)) return;
        StationTarget target = StationTarget.parse(request.key());
        if (target == null || !target.configured()) return;
        long tick = player.getServer().overworld().getGameTime();
        var cached = CACHE.get(target.key());
        if (cached == null || tick - cached.tick() >= 20) {
            var names = StationNames.get(player.getServer());
            var board = Timetable.active() ? load(target, names)
                : TimetableBoards.load(target, names, player.getServer().overworld().getDayTime());
            cached = new Cached(tick, board.toString());
            if (CACHE.size() >= MAX_TARGETS) CACHE.remove(CACHE.keySet().iterator().next());
            CACHE.put(target.key(), cached);
        }
        PacketDistributor.sendToPlayer(player, new StationPayloads.Board(target.key(), cached.json()));
    }

    public static JsonObject load(StationTarget target, StationNames names) {
        long now = Timetable.now();
        String label = target.value();
        if (!target.configured()) return snapshot(target, label, now, "unconfigured", List.of(), names);
        try {
            if (!Timetable.active()) return snapshot(target, label, now, "inactive", List.of(), names);
            List<Visit> entries;
            if (target.kind().equals("tag")) {
                UUID id = UUID.fromString(target.value());
                var tag = Timetable.tag(id).orElse(null);
                if (tag == null || tag.hidden()) return snapshot(target, label, now, "missing", List.of(), names);
                label = tag.name();
                entries = new ArrayList<>();
                for (var name : tag.platforms().keySet()) {
                    // The index also exposes the booked platform. A diverted departure belongs at its real platform only.
                    for (var visit : Timetable.visits(name)) {
                        if (name.equals(visit.stop().station().name())) entries.add(visit);
                    }
                }
            } else {
                if (!Timetable.knownStations().contains(target.value()) || Timetable.station(target.value()).hidden()) {
                    return snapshot(target, label, now, "missing", List.of(), names);
                }
                entries = Timetable.visits(target.value());
            }
            return snapshot(target, label, now, "ok", entries, names);
        } catch (RuntimeException error) {
            report(error);
            return snapshot(target, label, now, "error", List.of(), names);
        }
    }

    static List<Visit> departures(List<Visit> entries) {
        return departures(entries, v -> v.stop().realtime().departure());
    }

    // Calculate dispatch corrections once per visit, not on every sort comparison.
    private record Departure(Visit visit, long tick) {}

    private static List<Visit> departures(List<Visit> entries, java.util.function.ToLongFunction<Visit> departure) {
        var earliest = new HashMap<UUID, Departure>();
        for (var entry : entries) {
            if (entry.stop().state() == State.PASSED) continue;
            long tick = departure.applyAsLong(entry);
            if (tick < 0) continue;
            var id = entry.train().trainId();
            var old = earliest.get(id);
            if (old == null || tick < old.tick()) earliest.put(id, new Departure(entry, tick));
        }
        return earliest.values().stream().sorted(Comparator.comparingLong(Departure::tick)
                .thenComparing(d -> d.visit().train().trainId()))
            .limit(MAX_ROWS).map(Departure::visit).toList();
    }

    /**
     * {@code stationNames} holds the spellings of the stations this board names, keyed by the text the board uses for
     * them (a tagged station appears under its tag name). Only stations with a spelling are listed. A row's
     * {@code destination} is the schedule's own text where it sets one, and {@code direction} the stations the
     * schedule signs the train as heading towards, both as {@link ScheduleSigns} reads them at this stop.
     */
    public static JsonObject snapshot(StationTarget target, String label, long now, String status, List<Visit> entries,
            StationNames names) {
        var result = new JsonObject();
        var identity = new JsonObject();
        identity.addProperty("key", target.key());
        identity.addProperty("label", text(label));
        identity.addProperty("platform", target.platform());
        result.add("target", identity);
        result.addProperty("now", now);
        result.addProperty("status", status);
        var rows = new JsonArray();
        result.add("entries", rows);
        var spelled = new JsonObject();
        result.add("stationNames", spelled);
        // A tag has no station name of its own: its board takes the spellings of the tagged station the trains call at.
        var shown = departures(entries.stream().filter(entry -> {
            var station = entry.stop().station();
            return !station.hidden() && target.matchesPlatform(station.platform())
                && (target.kind().equals("name") ? target.value().equals(station.name()) : station.hasTag() && target.value().equals(station.tagId().toString()))
                && passengerDeparture(entry);
        }).toList(), entry -> departureTick(entry, now));
        var here = target.kind().equals("name") ? target.value() : shown.isEmpty() ? null : name(shown.getFirst().stop().station());
        if (!names.of(here).isEmpty()) spelled.add(text(label), names.of(here).json());
        for (var entry : shown) {
            var row = new JsonObject();
            var stations = new LinkedHashMap<String, String>();
            var view = entry.train();
            var stop = entry.stop();
            var train = Create.RAILWAYS.trains.get(view.trainId());
            var journey = entry.journey();
            int call = callIndex(journey, stop.entryIndex(), stop.station());
            var signs = signs(entry);
            var configured = RailServices.upcoming(view.trainId(), stop.entryIndex(), stop.category().id(), stop.line().id());
            boolean customDestination = configured != null && !configured.destination().isEmpty();
            String destination = destinationText(entry, signs, configured);
            stations.put(destination, !customDestination && signs.destination() == null ? name(stop.destination()) : destination);
            signs.directionStations().forEach(station -> stations.putIfAbsent(text(station), station));
            row.addProperty("trainId", view.trainId().toString());
            row.addProperty("name", text(view.trainName()));
            row.addProperty("destination", destination);
            row.addProperty("direction", signs.direction());
            var service = stop.category();
            boolean customService = configured != null && configured.id() != null;
            int color = customService ? 0xff000000 | configured.color() : service.color();
            row.addProperty("service", customService ? text(configured.name()) : service.isKnown() ? text(service.name()) : null);
            row.addProperty("serviceColor", PassengerData.color(color));
            // a type set in the dispatch plans: boards show its colours as set instead of picking their own
            row.addProperty("serviceColorSet", customService);
            row.addProperty("serviceLedColor", customService && configured.ledColor() >= 0
                ? String.format(Locale.ROOT, "#%06x", configured.ledColor()) : null);
            row.addProperty("platform", text(stop.station().platform()));
            row.add("line", line(stop.line()));
            if (view.carriageCount() > 0) row.addProperty("carriages", view.carriageCount());
            else row.add("carriages", null);
            var via = new JsonArray();
            for (var viaStop : publicStopovers(train, journey, call)) {
                if (via.size() >= VIA_STOPS) break;
                if (viaStop.isKnown()) {
                    via.add(text(viaStop.displayName()));
                    stations.put(text(viaStop.displayName()), name(viaStop));
                }
            }
            row.add("via", via);
            var approachNames = new HashMap<String, String>();
            var approach = train == null || view.cancelled() ? null : approach(train, journey, call, approachNames);
            row.add("approach", approach);
            if (approach != null) {
                for (var station : approach.getAsJsonArray("stations")) stations.put(station.getAsString(), approachNames.get(station.getAsString()));
            }
            long scheduled = LineDispatch.boardDeparture(train, stop.entryIndex(), stop.scheduled().arrival(), stop.scheduled().departure(), false, now);
            long estimated = departureTick(entry, now);
            row.addProperty("scheduledTime", time(scheduled));
            row.addProperty("departureTime", time(estimated));
            row.addProperty("departureTick", estimated);
            // where the train is for this call: standing at the platform, or on the last stretch in (from the station
            // before, or from the last train detector on the way, as the approach broadcast starts)
            boolean standing = train != null && train.getCurrentStation() != null && !view.cancelled()
                && (stop.state() == State.CURRENT || train.getCurrentStation().name.equals(stop.station().name()));
            row.addProperty("standing", standing);
            row.addProperty("leaving", standing && net.createtraincontrol.announce.TrainBroadcasts.leavingSoon(train));
            row.addProperty("arriving", !standing && approach != null && approach.get("position").getAsDouble() == 0.5
                && arriving(net.createtraincontrol.announce.TrainBroadcasts.lastStretch(train.id), stop.station()));
            row.addProperty("cancelled", view.cancelled());
            row.addProperty("delayed", scheduled >= 0 && estimated > scheduled && (view.delay() > 0 || estimated - scheduled >= 20));
            rows.add(row);
            var added = new ArrayList<String>();
            stations.forEach((shownAs, name) -> {
                if (!spelled.has(shownAs) && !names.of(name).isEmpty()) {
                    spelled.add(shownAs, names.of(name).json());
                    added.add(shownAs);
                }
            });
            if (result.toString().getBytes(StandardCharsets.UTF_8).length > StationPayloads.MAX_JSON) {
                rows.remove(rows.size() - 1);
                added.forEach(spelled::remove);
                break;
            }
        }
        return result;
    }

    private static String destinationText(Visit entry, ScheduleSigns.Signs signs, RailServices.Sign configured) {
        if (configured != null && !configured.destination().isEmpty()) return text(configured.destination());
        if (signs.destination() != null) return text(signs.destination());
        var destination = entry.stop().destination();
        return destination.isKnown() && !destination.hidden() ? text(destination.displayName()) : "";
    }

    public record Call(boolean terminus, String departingDestination) {}

    /** Prefer the current visit over the closest estimated time. A loop can call at one platform twice. */
    public static Call call(Train train, String station) {
        if (train == null || !Timetable.active()) return null;
        return call(Timetable.visits(station), train.id, station, Timetable.now());
    }

    public static Call call(List<Visit> entries, UUID train, String station, long now) {
        var mine = entries.stream().filter(entry -> entry.train().trainId().equals(train)
            && entry.stop().state() != State.PASSED && !entry.stop().station().hidden()
            && station.equals(entry.stop().station().name())).toList();
        var current = mine.stream().min(Comparator.comparingInt((Visit e) -> e.stop().state() == State.CURRENT ? 0 : 1)
            .thenComparingLong(e -> Math.abs(callTick(e) - now))).orElse(null);
        if (current == null) return null;
        var stop = current.stop();
        var body = Create.RAILWAYS.trains.get(train);
        boolean terminal = DispatchPlans.turnback(body, stop.entryIndex()) || DispatchPlans.arrivalOnly(body, stop.entryIndex())
            || sameStation(stop.station(), stop.destination())
            || terminus(current.journey(), callIndex(current.journey(), stop.entryIndex(), stop.station()));
        var departing = current;
        if (terminal && (sameStation(stop.station(), stop.destination()) || DispatchPlans.arrivalOnly(body, stop.entryIndex()))) {
            departing = mine.stream().filter(e -> e != current && callTick(e) >= callTick(current) && passengerDeparture(e))
                .min(Comparator.comparingLong(StationBoards::callTick)).orElse(null);
        }
        if (departing == null) return new Call(true, "");
        var next = departing.stop();
        var configured = RailServices.upcoming(train, next.entryIndex(), next.category().id(), next.line().id());
        return new Call(terminal, destinationText(departing, signs(departing), configured));
    }

    private static long callTick(Visit entry) {
        var times = entry.stop().realtime();
        return times.departure() >= 0 ? times.departure() : times.arrival();
    }

    private static boolean passengerDeparture(Visit entry) {
        if (!entry.train().cancelled() && entry.train().status() == Timetable.Status.IDLE) return false;
        var train = Create.RAILWAYS.trains.get(entry.train().trainId());
        int index = entry.stop().entryIndex();
        return !DispatchPlans.technicalStop(train, index) && !DispatchPlans.arrivalOnly(train, index)
            && RailServices.passenger(entry.train().trainId(), index);
    }

    private static long departureTick(Visit entry, long now) {
        var stop = entry.stop();
        long tick = LineDispatch.boardDeparture(Create.RAILWAYS.trains.get(entry.train().trainId()), stop.entryIndex(),
            stop.realtime().arrival(), stop.realtime().departure(), true, now);
        return notBefore(tick, entry, now);
    }

    /** A visit still awaiting departure must stay visible even when its predicted time has passed. */
    static long notBefore(long tick, Visit entry, long now) {
        return tick >= 0 && tick < now && entry.stop().state() != State.PASSED ? now : tick;
    }

    /** What the train's schedule signs it as at the stop of this departure. */
    private static ScheduleSigns.Signs signs(Visit entry) {
        var train = Create.RAILWAYS.trains.get(entry.train().trainId());
        var schedule = train == null ? null : train.runtime.getSchedule();
        int stop = entry.stop().entryIndex();
        return schedule != null && stop >= 0 && stop < schedule.entries.size()
                && schedule.entries.get(stop).instruction instanceof DestinationInstruction
                ? ScheduleSigns.at(schedule, stop) : ScheduleSigns.Signs.NONE;
    }

    private static JsonObject line(Line line) {
        if (!line.isKnown() || line.name().isBlank()) return null;
        var result = new JsonObject();
        result.addProperty("name", text(line.name()));
        result.addProperty("color", PassengerData.color(line.color()));
        return result;
    }

    /** Whether the train is on the last stretch to {@code stop}'s station (see TrainBroadcasts#lastStretch). */
    private static boolean arriving(com.simibubi.create.content.trains.station.GlobalStation stretch, Station stop) {
        return stretch != null && stretch.name.equals(name(stop));
    }

    private static String name(Station station) {
        return station == null || !station.isKnown() ? null : station.name();
    }

    private static boolean same(Station a, Station b) {
        return a != null && b != null && a.isKnown() && b.isKnown() && a.name().equals(b.name())
            && (!a.hasTag() || !b.hasTag() || a.tagId().equals(b.tagId()))
            && java.util.Objects.equals(a.platform(), b.platform());
    }

    private static boolean terminus(Journey journey, int index) {
        var stops = journey.stops();
        if (index < 0 || stops.size() < 2) return false;
        if (!journey.cyclic() && index == stops.size() - 1) return true;
        if ((!journey.cyclic() && index == 0) || stops.size() < 3) return false;
        return sameStation(stops.get(Math.floorMod(index - 1, stops.size())).station(),
            stops.get((index + 1) % stops.size()).station());
    }

    private static List<Station> publicStopovers(Train train, Journey journey, int call) {
        if (call < 0) return List.of();
        var stops = journey.stops();
        var result = new ArrayList<Station>();
        var departure = stops.get(call);
        boolean managed = DispatchPlans.stopAt(train, departure.entryIndex()) != null;
        for (int distance = 1; distance < stops.size() && result.size() < VIA_STOPS; distance++) {
            if (!journey.cyclic() && call + distance >= stops.size()) break;
            int index = (call + distance) % stops.size();
            var stop = stops.get(index);
            if (stop.station().isKnown() && !stop.station().hidden() && !DispatchPlans.technicalStop(train, stop.entryIndex())) {
                result.add(stop.station());
            }
            if (managed ? DispatchPlans.turnback(train, stop.entryIndex())
                : terminus(journey, index) || sameStation(stop.station(), departure.destination())) break;
        }
        return result;
    }

    private static int callIndex(Journey journey, int entry, Station station) {
        if (journey != null) {
            for (int i = 0; i < journey.stops().size(); i++) {
                var stop = journey.stops().get(i);
                if (stop.entryIndex() == entry && same(stop.station(), station)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static JsonObject approach(Train train, Journey journey, int target, Map<String, String> names) {
        if (target < 0 || train.runtime.paused || train.derailed) {
            return null;
        }
        var stops = journey.stops();
        var runtime = train.runtime;
        var schedule = runtime.schedule;
        if (schedule == null || schedule.entries.isEmpty()) {
            return null;
        }
        var station = train.getCurrentStation();
        var destination = train.navigation.destination;
        // Still at a station while already set on its way (held for its departure broadcast, or waiting on a signal)
        // is still at that station: else the board put a train standing at the station before between the two.
        boolean atStop = station != null;
        int cursor = Math.min(runtime.currentEntry, schedule.entries.size());
        String activeStation;
        if (atStop) {
            if (runtime.state != ScheduleRuntime.State.POST_TRANSIT) {
                int size = schedule.entries.size();
                for (int i = 0; i < size; i++) {
                    cursor--;
                    if (cursor < 0) {
                        if (!schedule.cyclic) {
                            return null;
                        }
                        cursor = size - 1;
                    }
                    if (schedule.entries.get(cursor).instruction instanceof DestinationInstruction) {
                        break;
                    }
                }
            }
            activeStation = station.name;
        } else if (destination != null) {
            activeStation = destination.name;
        } else {
            return null;
        }
        int live = -1;
        for (int i = 0; i < stops.size(); i++) {
            var stop = stops.get(i);
            if (stop.entryIndex() == cursor && activeStation.equals(name(stop.station()))) {
                live = i;
                break;
            }
        }
        int heading = cursor;
        if (live < 0 && stops.stream().noneMatch(stop -> stop.entryIndex() == heading)) {
            // heading for or standing at a stop the boards do not show: the train is on its way to the next one shown
            atStop = false;
            for (int i = 0; i < stops.size(); i++) {
                int entry = stops.get(i).entryIndex();
                if (entry > cursor && (live < 0 || entry < stops.get(live).entryIndex())) live = i;
            }
            if (live < 0 && journey.cyclic() && !stops.isEmpty()) live = 0;
        }
        boolean managed = DispatchPlans.stopAt(train, stops.get(target).entryIndex()) != null;
        return routeApproach(stops.stream().map(Stop::station).toList(), target, journey.cyclic(), live, atStop,
            i -> !managed && !journey.cyclic() && i == 0,
            i -> managed ? DispatchPlans.turnback(train, stops.get(i).entryIndex()) : terminus(journey, i),
            i -> !stops.get(i).station().hidden() && !DispatchPlans.technicalStop(train, stops.get(i).entryIndex()), !managed, names);
    }

    /** Indices are visits in the schedule, so the same platform on the return leg is a different stop. */
    static JsonObject routeApproach(List<Station> stops, int target, boolean cyclic, int live, boolean atStop,
            IntPredicate origin, IntPredicate terminal, IntPredicate passenger, boolean inferReversals, Map<String, String> names) {
        if (live < 0) {
            return null;
        }
        var previous = new JsonArray();
        var journeyNames = new HashMap<String, String>();
        int liveDistance = -1;
        int lastPublicDistance = 0;
        Double position = live == target && atStop ? 0.0 : null;
        for (int distance = 1; distance < stops.size() && previous.size() < APPROACH_STOPS; distance++) {
            int unwrapped = target - distance;
            if (unwrapped < 0 && !cyclic) {
                break;
            }
            int after = Math.floorMod(unwrapped + 1, stops.size());
            if (origin.test(after)) {
                break;
            }
            int index = Math.floorMod(unwrapped, stops.size());
            var stop = stops.get(index);
            if (name(stop) == null || same(stop, stops.get(target))) {
                break;
            }
            boolean end = terminal.test(index) || inferReversals && (cyclic || index > 0)
                && sameStation(stops.get(Math.floorMod(index - 1, stops.size())), stops.get(after));
            if (index == live) {
                // A train running towards the origin of this leg is still on the previous leg.
                if (end && !atStop) {
                    break;
                }
                liveDistance = distance;
            }
            if (passenger.test(index)) {
                String label = text(stop.displayName());
                previous.add(label);
                journeyNames.putIfAbsent(label, stop.name());
                if (atStop && liveDistance == distance) {
                    position = (double) previous.size();
                } else if (live == target || liveDistance >= lastPublicDistance && liveDistance < distance) {
                    if (position == null) {
                        position = previous.size() - .5;
                    }
                }
                lastPublicDistance = distance;
            }
            if (end) {
                break;
            }
        }
        if (previous.isEmpty() || position == null) {
            return null;
        }
        names.putAll(journeyNames);
        var result = new JsonObject();
        result.add("stations", previous);
        result.addProperty("position", position);
        return result;
    }

    private static boolean sameStation(Station a, Station b) {
        return name(a) != null && name(b) != null && (a.name().equals(b.name())
            || a.hasTag() && b.hasTag() && a.tagId().equals(b.tagId()));
    }

    private static String time(long ticks) {
        return ticks < 0 ? null : Timetable.clock(ticks);
    }

    private static String text(String value) {
        return value == null ? "" : value.substring(0, Math.min(value.length(), StationTarget.MAX_NAME));
    }

    private static void report(Throwable error) {
        if (!reportedError) LogUtils.getLogger().warn("CRT LCD could not read station boards", error);
        reportedError = true;
    }

    public static void tick(ServerTickEvent.Post event) {
        long tick = event.getServer().overworld().getGameTime();
        CACHE.entrySet().removeIf(entry -> tick - entry.getValue().tick() >= 20);
        if (tick % 20 == 0) REQUESTS.keySet().removeIf(id -> event.getServer().getPlayerList().getPlayer(id) == null);
    }

    public static void stopped(ServerStoppedEvent event) {
        CACHE.clear();
        REQUESTS.clear();
        reportedError = false;
    }
}
