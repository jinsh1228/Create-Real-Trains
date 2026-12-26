package net.createtraincontrol.timetable;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import net.createtraincontrol.timetable.Timetable.*;
import net.createtraincontrol.train.dispatch.DispatchPlans;
import net.createtraincontrol.train.dispatch.LineDispatch;
import net.createtraincontrol.train.dispatch.RailServices;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Earliest arrival over the same live departures as the station boards. Server thread only. */
public final class PassengerRoutes {
    private static final String KEY = "create_real_trains.route.";
    private static final int DEFAULT_SECONDS = 30;
    private static final int MAX_SECONDS = 3600;
    private static final Map<ServerPlayer, Long> LAST_SEARCH = new WeakHashMap<>();
    private static long cachedTick = Long.MIN_VALUE;
    private static List<Segment> cached = List.of();
    private static List<String> names = List.of();
    private static long namesTick = Long.MIN_VALUE;

    private PassengerRoutes() {}

    static void clear() {
        LAST_SEARCH.clear();
        cachedTick=namesTick=Long.MIN_VALUE;
        cached=List.of();
        names=List.of();
    }

    /** A group is an explicit walking connection. A shared display label alone is not. */
    private record Place(UUID tag, UUID graph, String name) {}
    record Call(Station station, long arrival, long departure, String line, String category) {
        boolean matches(String name) {
            return station.name().equalsIgnoreCase(name) || station.displayName().equalsIgnoreCase(name);
        }
        Place place(UUID graph) {
            return station.hasTag() ? new Place(station.tagId(), null, "") : new Place(null, graph, station.name());
        }
    }
    record Segment(UUID train, UUID graph, String name, Call from, Call to) {}
    record Leg(UUID train, String name, Call from, Call to) {}
    private record Path(Leg leg, Path previous, int rides) {}

    // An arrival is strictly later than its segment's departure. Scanning by departure therefore
    // sees every possible feeder before the onward train, including at a zero-second interchange.
    static final Comparator<Segment> ORDER = Comparator.comparingLong((Segment s) -> s.from().departure())
        .thenComparingLong(s -> s.to().arrival()).thenComparing(Segment::train);

    static List<Leg> earliest(List<Segment> sorted, String from, String to, long now, long changeTicks) {
        Map<Place, Path> reached = new HashMap<>();
        Map<UUID, Path> aboard = new HashMap<>();
        Path answer = null;
        for (var segment : sorted) {
            var start = segment.from();
            var end = segment.to();
            if (start.departure() < now) continue;
            if (answer != null && start.departure() >= answer.leg.to.arrival) break;
            var through = aboard.get(segment.train());
            // Identity of this visit matters when a loop calls twice at the same platform.
            boolean continuing = through != null && through.leg.to == start;
            var transfer = reached.get(start.place(segment.graph()));
            boolean interchange = transfer != null && start.departure - transfer.leg.to.arrival >= changeTicks;
            Path path;
            if (start.matches(from)) {
                path = new Path(new Leg(segment.train(), segment.name(), start, end), null, 1);
            } else if (continuing && (!interchange || through.rides <= transfer.rides + 1)) {
                path = new Path(new Leg(segment.train(), segment.name(), through.leg.from, end), through.previous, through.rides);
            } else if (interchange) {
                path = new Path(new Leg(segment.train(), segment.name(), start, end), transfer, transfer.rides + 1);
            } else continue;
            aboard.put(segment.train(), path);
            Place here = end.place(segment.graph());
            if (better(path, reached.get(here))) reached.put(here, path);
            if (end.matches(to) && better(path, answer)) answer = path;
        }
        List<Leg> result = new ArrayList<>();
        for (var path = answer; path != null; path = path.previous) result.add(path.leg);
        Collections.reverse(result);
        return List.copyOf(result);
    }

    private static boolean better(Path candidate, Path old) {
        return old == null || candidate.leg.to.arrival < old.leg.to.arrival
            || candidate.leg.to.arrival == old.leg.to.arrival && candidate.rides < old.rides;
    }

    /** Per graph and per search snapshot. Only ambiguous selectors require scanning platform names. */
    static final class Platforms {
        private final Set<String> names;
        private final Map<String, Boolean> wildcards = new HashMap<>();

        Platforms(Set<String> names) {
            this.names = names;
        }

        private boolean matches(String filter) {
            if (!filter.contains("*")) return names.contains(filter);
            return wildcards.computeIfAbsent(filter, key -> RunningTimes.matchStation(key, names) != null);
        }

        // NONE means a reachable stop with no confirmed platform. Null means the train cannot proceed.
        Station resolve(Stop stop, List<String> alternatives) {
            var station = stop.station();
            if (station.isKnown() && names.contains(station.name())) return station;
            if (matches(stop.stationFilter()) || alternatives.stream().anyMatch(this::matches)) return Station.NONE;
            return null;
        }
    }

    record ServiceCall(Station station, boolean passenger, boolean arrivalOnly, int minimumDwell) {
        boolean carriesOnward() { return passenger && !arrivalOnly; }
    }
    @FunctionalInterface
    interface Departure {
        long at(Stop stop, long arrival, long earliest);
    }

    /** Even a non-public stop consumes running time and can terminate a through ride. */
    static void append(List<Segment> out, TrainView train, Journey journey, UUID graph,
                       Function<Stop, ServiceCall> service, Departure departure) {
        if (!train.isOperating()) return;
        var stops = journey.stops();
        int first = 0;
        if (journey.cyclic()) {
            for (int i = 0; i < stops.size(); i++) if (stops.get(i).state() == State.CURRENT) {
                first = i;
                break;
            }
        }
        Call last = null;
        long shift = 0;
        for (int i = 0; i < stops.size(); i++) {
            var stop = stops.get((first + i) % stops.size());
            if (stop.state() == State.PASSED) continue;
            var visit = service.apply(stop);
            if (visit == null || visit.station() == null) break;
            long arrival = stop.realtime().arrival();
            if (arrival < 0) break;
            // Extra timetable slack may absorb a hold. Minimum dwell always starts at the shifted arrival.
            arrival += shift;
            long scheduled = stop.realtime().departure();
            long earliest = scheduled < 0 ? scheduled : Math.max(scheduled, arrival + visit.minimumDwell());
            long leave = departure.at(stop, arrival, earliest);
            if (leave >= 0) leave = Math.max(arrival, leave);
            shift = leave < 0 || scheduled < 0 ? 0 : Math.max(0, leave - scheduled);
            if (visit.station().hidden() || !visit.station().isKnown()) {
                if (!visit.carriesOnward() || leave < 0) last = null;
                continue;
            }
            var call = new Call(visit.station(), arrival, leave, stop.line().name(), stop.category().name());
            if (last != null && last.departure < arrival) {
                out.add(new Segment(train.trainId(), graph, train.trainName(), last, call));
            }
            last = visit.carriesOnward() && leave >= 0 ? call : null;
        }
    }

    private static List<Segment> connections(long tick) {
        if (tick == cachedTick) return cached;
        var all = new ArrayList<Segment>();
        var byGraph = new HashMap<UUID, Platforms>();
        for (var service : Timetable.trains()) {
            if (!service.isOperating() || Timetable.hiddenTrain(service.trainName())) continue;
            var journey = Timetable.journey(service.trainId()).orElse(null);
            var train = Create.RAILWAYS.trains.get(service.trainId());
            if (journey == null || train == null || train.graph == null || train.runtime.getSchedule() == null) continue;
            var platforms = byGraph.computeIfAbsent(train.graph.id, id -> {
                var names = new HashSet<String>();
                for (var station : train.graph.getPoints(EdgePointType.STATION)) names.add(station.name);
                return new Platforms(names);
            });
            // A technical stop and an out-of-service section can both be hidden from the board.
            // Stay on board past the former only. IncludePreviousStation attaches to the shared boundary.
            var entries = train.runtime.getSchedule().entries;
            BitSet empty = new BitSet(entries.size());
            boolean usable = true;
            int previous = -1;
            for (int i = 0; i < entries.size(); i++) {
                var instruction = entries.get(i).instruction;
                if (instruction instanceof TravelSectionInstruction section) {
                    usable = section.usable();
                    if (previous >= 0 && section.includePreviousStation()) empty.set(previous, !usable);
                } else if (instruction instanceof DestinationInstruction) {
                    previous = i;
                    if (!usable) empty.set(i);
                }
            }
            append(all, service, journey, train.graph.id, stop -> {
                int i = stop.entryIndex();
                if (i < 0 || i >= entries.size() || !(entries.get(i).instruction instanceof DestinationInstruction)) return null;
                var entry = entries.get(i);
                var station = platforms.resolve(stop, entry.instruction instanceof PrioritizedDestinationInstruction priority
                    ? priority.getFilters() : List.of());
                boolean passenger = !empty.get(i) && RailServices.passenger(service.trainId(), i);
                return new ServiceCall(station, passenger, DispatchPlans.arrivalOnly(train, i), RunningTimes.dwell(entry));
            }, (s, arrival, earliest) -> LineDispatch.boardDeparture(train, s.entryIndex(), arrival, earliest, true, tick));
        }
        all.sort(ORDER);
        cached = List.copyOf(all);
        cachedTick = tick;
        return cached;
    }

    public static void register(RegisterCommandsEvent event) {
        // Clear cached names and calls on every server start / command-tree reload.
        LAST_SEARCH.clear();
        cachedTick = namesTick = Long.MIN_VALUE;
        cached = List.of();
        names = List.of();
        // Brigadier's unquoted "string" parser rejects Japanese. Tokenise a greedy argument
        // so /crtroute 新宿 品川 and /crtroute "West Yard" Midtown both work.
        event.getDispatcher().register(Commands.literal("crthistory")
            .executes(ctx -> history(ctx.getSource().getPlayerOrException(), 1))
            .then(Commands.argument("page", IntegerArgumentType.integer(1))
                .executes(ctx -> history(ctx.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(ctx, "page")))));
        event.getDispatcher().register(Commands.literal("crtstations")
            .executes(ctx -> menu(ctx.getSource(), 1, ""))
            .then(Commands.argument("page", IntegerArgumentType.integer(1))
                .executes(ctx -> menu(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "page"), ""))
                .then(Commands.argument("from", StringArgumentType.string())
                    .executes(ctx -> menu(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "page"),
                        StringArgumentType.getString(ctx, "from"))))));
        event.getDispatcher().register(Commands.literal("crtroute")
            .executes(ctx -> menu(ctx.getSource(), 1, ""))
            .then(Commands.argument("stations", StringArgumentType.greedyString())
                .suggests((ctx, builder) -> suggest(builder))
                .executes(ctx -> search(ctx.getSource(), StringArgumentType.getString(ctx, "stations")))));
    }

    static List<String> words(String input) throws CommandSyntaxException {
        var reader = new StringReader(input);
        var tokens = new ArrayList<String>();
        while (reader.canRead()) {
            reader.skipWhitespace();
            if (!reader.canRead()) break;
            int start = reader.getCursor();
            if (StringReader.isQuotedStringStart(reader.peek())) {
                tokens.add(reader.readQuotedString());
                if (reader.canRead() && !Character.isWhitespace(reader.peek())) return List.of();
            } else {
                while (reader.canRead() && !Character.isWhitespace(reader.peek())) reader.skip();
                tokens.add(input.substring(start, reader.getCursor()));
            }
            if (tokens.size() > 3 || tokens.getLast().isBlank() || tokens.getLast().length() > 256) return List.of();
        }
        return tokens;
    }

    private static List<String> stations() {
        long tick = Timetable.now();
        if (namesTick != Long.MIN_VALUE && tick >= namesTick && tick - namesTick < 20) return names;
        var unique = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String raw : Timetable.knownStations()) {
            var station = Timetable.station(raw);
            if (!station.isKnown() || station.hidden()) continue;
            unique.add(raw);
            unique.add(station.displayName());
        }
        names = List.copyOf(unique);
        namesTick = tick;
        return names;
    }

    private static CompletableFuture<Suggestions> suggest(SuggestionsBuilder builder) {
        var input = builder.getRemaining();
        if (input.length() > 520) return builder.buildFuture();
        var reader = new StringReader(input);
        int cursor = 0;
        for (int i = 0; i < 2; i++) {
            reader.skipWhitespace();
            cursor = reader.getCursor();
            if (!reader.canRead()) break;
            if (StringReader.isQuotedStringStart(reader.peek())) {
                try {
                    reader.readQuotedString();
                } catch (CommandSyntaxException unfinished) {
                    break;
                }
            } else {
                while (reader.canRead() && !Character.isWhitespace(reader.peek())) reader.skip();
            }
            if (!reader.canRead()) break;
            if (i == 1) return builder.buildFuture();
        }
        var result = builder.createOffset(builder.getStart() + cursor);
        if (cursor < input.length() && StringReader.isQuotedStringStart(input.charAt(cursor))) cursor++;
        String prefix = input.substring(cursor).toLowerCase(Locale.ROOT);
        int count = 0;
        for (var station : stations()) {
            if (!station.toLowerCase(Locale.ROOT).startsWith(prefix)) continue;
            result.suggest(StringArgumentType.escapeIfRequired(station));
            if (++count >= 40) break;
        }
        return result.buildFuture();
    }

    private static final int PAGE_SIZE = 8;

    static String routeCommand(String from, String to, int seconds) {
        return "/crtroute " + StringArgumentType.escapeIfRequired(from) + " "
            + StringArgumentType.escapeIfRequired(to) + " " + seconds;
    }

    private static String pageCommand(int page, String from) {
        return "/crtstations " + page + (from.isEmpty() ? "" : " " + StringArgumentType.escapeIfRequired(from));
    }

    private static Component button(Component label, String command) {
        // Always encode the names themselves in the link. Reordering live platforms
        // while a player reads the menu must never turn an old button into a different trip.
        if (command.length() > 256 || command.codePoints().anyMatch(Character::isISOControl))
            return label.copy().withStyle(ChatFormatting.GRAY);
        return label.copy().withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }

    public static void open(ServerPlayer passenger) {
        menu(passenger.createCommandSourceStack(), 1, "");
    }

    private static int history(ServerPlayer passenger, int page) {
        var choices = stations();
        var publicRoutes = LegacyJourneys.history(passenger).stream()
            .filter(q -> Collections.binarySearch(choices, q.from(), String.CASE_INSENSITIVE_ORDER) >= 0
                && Collections.binarySearch(choices, q.to(), String.CASE_INSENSITIVE_ORDER) >= 0).toList();
        if (publicRoutes.isEmpty()) {
            passenger.sendSystemMessage(Component.translatable(KEY + "no_history"));
            return 0;
        }
        int pages = Math.ceilDiv(publicRoutes.size(), PAGE_SIZE);
        page = Math.min(page, pages);
        passenger.sendSystemMessage(Component.translatable(KEY + "history").withStyle(ChatFormatting.GOLD)
            .append("  " + page + "/" + pages));
        int first = (page - 1) * PAGE_SIZE;
        for (var query : publicRoutes.subList(first, Math.min(first + PAGE_SIZE, publicRoutes.size()))) {
            var label = Component.literal((query.pinned() ? "★ " : "") + query.from() + " → " + query.to());
            passenger.sendSystemMessage(button(label, routeCommand(query.from(), query.to(), DEFAULT_SECONDS)));
        }
        var nav = Component.empty();
        if (page > 1) nav.append(button(Component.literal("◀"), "/crthistory " + (page - 1))).append("   ");
        nav.append(button(Component.translatable(KEY + "choose_from"), "/crtroute"));
        if (page < pages) nav.append("   ").append(button(Component.literal("▶"), "/crthistory " + (page + 1)));
        passenger.sendSystemMessage(nav);
        return 1;
    }

    private static int menu(CommandSourceStack source, int page, String from) {
        if (!(source.getEntity() instanceof ServerPlayer)) return error(source, "usage");
        var choices = stations();
        if (choices.isEmpty()) return error(source, "no_stations");
        if (!from.isEmpty() && Collections.binarySearch(choices, from, String.CASE_INSENSITIVE_ORDER) < 0)
            return error(source, "unknown", from);
        int pages = Math.ceilDiv(choices.size(), PAGE_SIZE);
        page = Math.min(page, pages);
        var heading = from.isEmpty() ? Component.translatable(KEY + "choose_from")
            : Component.translatable(KEY + "choose_to", from);
        source.sendSystemMessage(heading.withStyle(ChatFormatting.GOLD).append("  " + page + "/" + pages));
        int first = (page - 1) * PAGE_SIZE;
        var row = Component.empty();
        for (int i = first; i < Math.min(first + PAGE_SIZE, choices.size()); i++) {
            String name = choices.get(i);
            var label = Component.literal("[" + name + "]");
            row.append(from.equalsIgnoreCase(name) ? label.withStyle(ChatFormatting.GRAY)
                : button(label, from.isEmpty() ? pageCommand(1, name) : routeCommand(from, name, DEFAULT_SECONDS)));
            if ((i - first) % 2 == 1 || i + 1 == choices.size()) {
                source.sendSystemMessage(row);
                row = Component.empty();
            } else row.append("  ");
        }
        var navigation = Component.empty();
        if (page == 1 && from.isEmpty() && source.getEntity() instanceof ServerPlayer player && !LegacyJourneys.history(player).isEmpty()) {
            navigation.append(button(Component.translatable(KEY + "history"), "/crthistory")).append("   ");
        }
        if (page > 1) navigation.append(button(Component.literal("◀"), pageCommand(page - 1, from))).append("   ");
        if (!from.isEmpty()) navigation.append(button(Component.translatable(KEY + "choose_from"), "/crtroute")).append("   ");
        if (page < pages) navigation.append(button(Component.literal("▶"), pageCommand(page + 1, from)));
        if (!navigation.getSiblings().isEmpty()) source.sendSystemMessage(navigation);
        return 1;
    }

    private static int search(CommandSourceStack source, String input) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        var tokens = words(input);
        if (tokens.size() == 1) return menu(source, 1, tokens.getFirst());
        if (tokens.size() < 2) return error(source, "usage");
        int seconds = DEFAULT_SECONDS;
        if (tokens.size() == 3) {
            try {
                seconds = Integer.parseInt(tokens.get(2));
            } catch (NumberFormatException bad) {
                return error(source, "usage");
            }
            if (seconds < 0 || seconds > MAX_SECONDS) return error(source, "usage");
        }
        long now = Timetable.now();
        var previous = LAST_SEARCH.get(player);
        if (previous != null && now >= previous && now - previous < 20) return error(source, "wait");
        LAST_SEARCH.put(player, now);
        String origin = tokens.getFirst(), goal = tokens.get(1);
        for (String name : List.of(origin, goal)) {
            if (Collections.binarySearch(stations(), name, String.CASE_INSENSITIVE_ORDER) < 0) return error(source, "unknown", name);
        }
        if (origin.equalsIgnoreCase(goal)) return error(source, "same");
        var plan = earliest(connections(now), origin, goal, now, seconds * 20L);
        if (plan.isEmpty()) return error(source, "none", origin, goal, seconds);
        var first = plan.getFirst();
        var last = plan.getLast();
        source.sendSystemMessage(Component.translatable(KEY + "summary", origin, goal, Timetable.clock(first.from.departure),
            Timetable.clock(last.to.arrival), plan.size() - 1, seconds).withStyle(ChatFormatting.GOLD));
        for (int i = 0; i < Math.min(12, plan.size()); i++) {
            var leg = plan.get(i);
            String service = String.join(" ", leg.from.line, leg.from.category, leg.name).strip();
            source.sendSystemMessage(Component.translatable(KEY + "leg", i + 1, Timetable.clock(leg.from.departure),
                stopLabel(leg.from.station), service, Timetable.clock(leg.to.arrival), stopLabel(leg.to.station)));
        }
        if (plan.size() > 12) source.sendSystemMessage(Component.translatable(KEY + "more", plan.size() - 12));
        source.sendSystemMessage(Component.empty()
            .append(button(Component.translatable(KEY + "update"), routeCommand(origin, goal, seconds))).append("   ")
            .append(button(Component.translatable(KEY + "return"), routeCommand(goal, origin, seconds))).append("   ")
            .append(button(Component.translatable(KEY + "choose_from"), "/crtroute")));
        return plan.size();
    }

    private static Component stopLabel(Station station) {
        return station.platform().isBlank() ? Component.literal(station.displayName()) :
            Component.translatable(KEY + "platform", station.displayName(), station.platform());
    }

    private static int error(CommandSourceStack source, String key, Object... args) {
        source.sendFailure(Component.translatable(KEY + key, args));
        return 0;
    }
}
