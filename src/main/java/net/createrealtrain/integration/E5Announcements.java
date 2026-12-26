package net.createrealtrain.integration;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.stream.Stream;
import net.createrealtrain.E235Auxiliary.Supply;
import net.createrealtrain.E235Auxiliary;
import net.createrealtrain.E235DoorCycle;
import net.createrealtrain.E235Emergency;
import net.createrealtrain.E5;
import net.createrealtrain.E5Coupling;
import net.createrealtrain.E5Riding;
import net.createtraincontrol.announce.BroadcastRule;
import net.createtraincontrol.announce.BroadcastRules;
import net.createtraincontrol.announce.TrainBroadcasts;
import net.createtraincontrol.announce.audio.ServerAudio;
import net.createtraincontrol.timetable.Timetable;
import net.createtraincontrol.train.TrainTraction;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** One channel and one stop sequence per physical consist, including a coupled train. */
final class E5Announcements {
    private static final UUID CHANNEL = UUID.fromString("64f293ad-00e5-4a3d-b871-c72e46fdbd44");
    private static final Map<Train, E5Announcements> states = new WeakHashMap<>();
    private final OnboardAnnouncements journey = new OnboardAnnouncements();
    private final Outage outage = new Outage();
    private final UnscheduledRide ride = new UnscheduledRide();
    private int busyUntil, retryAt;
    private boolean onReserve;
    private String next = "", second = "", terminal = "", transfer = "";

    static void clear() { states.clear(); }

    // A manual test line need not have any registered stops. Never invent a station or train name.
    static final class UnscheduledRide {
        private int stoppedSince = -1, movingSince = -1;
        private boolean ready;

        boolean due(int now, boolean manual, double speed) {
            if (!manual) {
                ready = false;
                stoppedSince = movingSince = -1;
            } else if (speed < .002) {
                if (stoppedSince < 0) stoppedSince = now;
                if (now - stoppedSince >= 100) ready = true;
                movingSince = -1;
            } else {
                stoppedSince = -1;
                if (speed * 72 < 8) movingSince = -1;
                else if (movingSince < 0) movingSince = now;
            }
            return ready && movingSince >= 0 && now - movingSince >= 240;
        }

        void announced() { ready = false; }
    }

    static final class Outage {
        private int poweredSince = -1, stoppedSince = -1;
        private boolean armed;

        boolean due(int now, Supply supply, boolean powered, boolean stopped) {
            if (supply == Supply.NORMAL && powered) {
                if (poweredSince < 0) poweredSince = now;
                if (now - poweredSince >= 60) armed = true;
                stoppedSince = -1;
            } else {
                poweredSince = -1;
                if (supply == Supply.DARK) armed = false;
                if (!armed || supply != Supply.RESERVE || !stopped) stoppedSince = -1;
                else if (stoppedSince < 0) stoppedSince = now;
            }
            return stoppedSince >= 0 && now - stoppedSince >= 60;
        }

        void announced() { armed = false; stoppedSince = -1; }
    }

    static void commands(RegisterCommandsEvent event) {
        var cue = Commands.argument("program", StringArgumentType.word())
            .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                Stream.concat(E5PaLibrary.programs.keySet().stream(), Stream.of("stop")), builder))
            .executes(ctx -> manual(ctx.getSource(), StringArgumentType.getString(ctx, "program"), ""))
            .then(Commands.argument("words", StringArgumentType.greedyString())
                .executes(ctx -> manual(ctx.getSource(), StringArgumentType.getString(ctx, "program"),
                    StringArgumentType.getString(ctx, "words"))));
        event.getDispatcher().register(Commands.literal("e5").then(Commands.literal("pa").then(cue)));
    }

    private static int manual(CommandSourceStack source, String id, String words) {
        var player = source.getPlayer();
        if (player == null || player.isSpectator()
                || !(player.getVehicle() instanceof CarriageContraptionEntity car)
                || car.getCarriage() == null || !E5Riding.driver(car, player) || E5Coupling.linked(car.getCarriage())) {
            source.sendFailure(Component.literal("E5系の編成端の乗務員席から操作してください"));
            return 0;
        }
        var train = car.getCarriage().train;
        if (train == null || !E5.is(train)) return 0;
        var server = source.getServer();
        var state = states.computeIfAbsent(train, k -> new E5Announcements());
        if (id.equals("stop")) {
            state.stop(server, train);
            return 1;
        }
        var script = E5PaLibrary.programs.get(id);
        if (script == null) {
            source.sendFailure(Component.literal("未登録のE5放送　" + id));
            return 0;
        }
        var params = words.split("\\|", -1);
        if (params.length > 3) {
            source.sendFailure(Component.literal("指定順　駅A | 駅Bまたは行先 | 乗換路線"));
            return 0;
        }
        boolean bound = switch (id) {
            case "depart", "tohoku", "generic", "combined" -> true;
            default -> false;
        };
        String[] names = {state.next, bound ? state.terminal : state.second, state.transfer};
        for (int i = 0; i < params.length; i++) if (!params[i].isBlank()) names[i] = params[i].strip();
        try {
            boolean reserve = id.equals("power") && E235Auxiliary.supply(train) == Supply.RESERVE;
            state.play(server, train, script, names[0], names[1], names[2], reserve);
            if (reserve) state.outage.announced();
            if (id.equals("courtesy")) state.ride.announced();
            source.sendSuccess(() -> Component.literal("E5 車内放送　" + script.title()), false);
            return 1;
        } catch (IllegalArgumentException e) {
            source.sendFailure(Component.literal(e.getMessage()));
            return 0;
        }
    }

    static void tick(MinecraftServer server, Train train, DestinationNames.Route route, PassengerInfo info, String key) {
        if (E5PaLibrary.programs.isEmpty()) return;
        var state = states.computeIfAbsent(train, k -> new E5Announcements());
        state.update(server, train, route, info, key);
    }

    private void update(MinecraftServer server, Train train, DestinationNames.Route route, PassengerInfo info, String key) {
        int now = server.getTickCount();
        double speed = Math.abs(train.speed);
        next = route.next().ja();
        terminal = route.terminal().ja();
        second = "";
        var stops = info.stops();
        for (int i = 0; i + 1 < stops.size(); i++) {
            if (stops.get(i).name().equals(route.next())) {
                second = stops.get(i + 1).name().ja();
                break;
            }
        }
        transfer = info.connections().isEmpty() ? "" : info.connections().getFirst().name().ja();
        var schedule = train.runtime.getSchedule();
        boolean scheduled = schedule != null && !train.runtime.paused && !train.runtime.completed
            && train.navigation.destination != null && key.equals(train.navigation.destination.name)
            && !train.derailed && !Timetable.station(key).hidden();
        String cue = journey.cue(now, route.current().ja(), speed, next, scheduled ? key : "",
            info.approaching(), info.displaySince());
        boolean powered = TrainTraction.supplied(train);
        boolean emergency = E235Emergency.shown(train) || train.derailed;
        boolean warning = outage.due(now, info.supply(), powered, speed < .002);
        boolean courtesy = ride.due(now, schedule == null && train.navigation.destination == null && !train.derailed, speed);
        if (now < busyUntil && (emergency || info.supply() == Supply.DARK
                || onReserve && (info.supply() != Supply.RESERVE || speed >= .002)
                || !onReserve && info.supply() == Supply.RESERVE
                || doorVoice(train, server.overworld().getGameTime()))) stop(server, train);
        if (emergency || now < busyUntil || !warning && (now < retryAt || cue.isEmpty() && !courtesy)) return;
        if (doorVoice(train, server.overworld().getGameTime())) return;
        if (warning) {
            play(server, train, E5PaLibrary.programs.get("power"), "", "", "", true);
            outage.announced();
            return;
        }
        if (!powered || info.supply() != Supply.NORMAL) return;
        if (courtesy) {
            play(server, train, E5PaLibrary.programs.get("courtesy"), "", "", "", false);
            ride.announced();
            return;
        }
        boolean approaching = cue.equals("arrival");
        var kind = approaching ? BroadcastRule.Kind.INTERIOR_ARRIVING : BroadcastRule.Kind.INTERIOR;
        for (var rule : BroadcastRules.snapshot()) {
            if (rule.kind() == kind && !rule.parts().isEmpty() && rule.forStation(key)) {
                journey.consumed(cue, info.displaySince());
                return;
            }
        }

        String station = StationVoices.station(server, key) != null
            || !E235PaLibrary.word(BroadcastRules.wordSnapshot(), net.createtraincontrol.announce.Var.STATION, key).isBlank()
            ? key : next;
        boolean last = !info.loop() && second.isBlank() && next.equals(terminal)
            && (!schedule.cyclic || net.createtraincontrol.train.dispatch.DispatchPlans.arrivalOnly(train, train.runtime.currentEntry)
                || net.createtraincontrol.train.dispatch.DispatchPlans.turnback(train, train.runtime.currentEntry));
        String id = approaching ? arrival(last, second, transfer) : departure(info.line(), info.service(), second, terminal);
        var script = approaching ? E5PaLibrary.approach(id, info.side(), info.line()) : E5PaLibrary.programs.get(id);
        try {
            play(server, train, script, station, approaching ? second : terminal, transfer, false);
        } catch (IllegalArgumentException missing) {
            // Unavailable transfer/second names never suppress the next station or substitute a sample name.
            var simple = approaching ? E5PaLibrary.approach("arrive", info.side(), info.line()) : E5PaLibrary.programs.get("next");
            try {
                play(server, train, simple, next, "", "", false);
            } catch (IllegalArgumentException unknown) {
                retryAt = now + 40;
                LogUtils.getLogger().debug("E5 PA waiting for {} on {}: {}", next, train.id, unknown.getMessage());
                return;
            }
        }
        journey.consumed(cue, info.displaySince());
        retryAt = 0;
    }

    static String arrival(boolean last, String second, String transfer) {
        if (last) return "terminal";
        return !second.isBlank() && !transfer.isBlank() ? "arrival_full" : "arrive";
    }

    static String departure(String line, String service, String second, String terminal) {
        // The long studio takes explicitly say Hayabusa and list exactly two stops.
        if (!service.contains("はやぶさ") || second.isBlank() || !second.equals(terminal)) return "next";
        return switch (E5PaLibrary.routeWord(line)) {
            case "ja_hokkaido" -> "depart";
            case "ja_line" -> "tohoku";
            default -> "generic";
        };
    }

    private static boolean doorVoice(Train train, long now) {
        // Opening/closing voice events are played locally by E5DoorAnnouncement.
        for (var car : train.carriages) {
            for (int j = 0; j < E5.doorPairs(E5.number(car)); j++) {
                for (int id = j; id <= j + 4; id += 4) {
                    var tag = E235DoorCycle.motion(car, id);
                    if (tag.contains("At") && now - tag.getLong("At") < 29 && now >= tag.getLong("At")) return true;
                }
            }
        }
        return false;
    }

    private void stop(MinecraftServer server, Train train) {
        if (busyUntil > server.getTickCount())
            ServerAudio.stop(server.getPlayerList().getPlayers(), "crt/train/" + train.id + "/" + CHANNEL);
        busyUntil = 0;
        onReserve = false;
    }

    private void play(MinecraftServer server, Train train, E235PaLibrary.Program script,
                      String a, String b, String line, boolean reserve) {
        if (train.derailed || E235Emergency.shown(train) || server.getTickCount() < busyUntil
                || doorVoice(train, server.overworld().getGameTime()))
            throw new IllegalArgumentException("車内放送中またはドア動作中です");
        if (reserve ? Math.abs(train.speed) >= .002
                : E235Auxiliary.supply(train) != Supply.NORMAL || !TrainTraction.supplied(train))
            throw new IllegalArgumentException("車内放送の電源または停車状態を確認してください");
        var sequence = E5PaLibrary.resolve(server, script, a, b, line);
        var rule = new BroadcastRule(CHANNEL, BroadcastRule.Kind.INTERIOR, "", "", "", sequence.parts(),
            100, 32, BroadcastRule.Trigger.AFTER_DEPARTURE, 0, false);
        if (reserve) TrainBroadcasts.playE5Outage(server, train, rule);
        else TrainBroadcasts.playInterior(server, train, TrainBroadcasts.labels(train), train.navigation.destination, rule);
        busyUntil = server.getTickCount() + sequence.ticks();
        onReserve = reserve;
    }
}
