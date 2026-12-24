package net.createrealtrain.integration;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.station.GlobalStation;
import net.createrealtrain.integration.AtosScript.Info;
import net.createrealtrain.integration.AtosScript.Profile;
import net.createrealtrain.platform.PlatformBrake;
import net.createtraincontrol.announce.BroadcastRule;
import net.createtraincontrol.announce.BroadcastRule.Kind;
import net.createtraincontrol.announce.BroadcastRule.Trigger;
import net.createtraincontrol.announce.BroadcastRules;
import net.createtraincontrol.announce.Part;
import net.createtraincontrol.announce.TrainBroadcasts;
import net.createtraincontrol.announce.audio.AudioStore;
import net.createtraincontrol.lcd.train.StationNames;
import net.createtraincontrol.train.dispatch.DispatchPlans;
import net.createtraincontrol.train.dispatch.RailServices;
import net.minecraft.server.MinecraftServer;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Native CTCS triggers own the trip clock, trip reset, speaker groups and departure hold. */
public final class AtosPlatform {
    private AtosPlatform() {}

    enum Phase {
        FORECAST(Kind.APPROACH, "next", 72),
        APPROACH(Kind.APPROACH, "approach", 36),
        PASSING(Kind.PASSING, "pass", 0),
        ARRIVAL(Kind.ARRIVAL, "arrival", 0),
        DEPARTURE(Kind.DEPARTURE, "depart", 0);

        final Kind kind;
        final String cue;
        final int seconds;

        Phase(Kind kind, String cue, int seconds) {
            this.kind = kind;
            this.cue = cue;
            this.seconds = seconds;
        }
    }

    record Preset(String station, Profile profile, Phase phase) {
        UUID id() {
            return UUID.nameUUIDFromBytes(("crt:atos/1/" + phase + "/" + profile.mode() + "/"
                + profile.track() + "/" + station).getBytes(StandardCharsets.UTF_8));
        }

        BroadcastRule make(Info fallback) {
            Trigger trigger = switch (phase) {
                case APPROACH, FORECAST, PASSING -> Trigger.BEFORE_ARRIVAL;
                case ARRIVAL -> Trigger.ARRIVAL;
                case DEPARTURE -> Trigger.DEPARTURE;
            };
            var rule=new BroadcastRule(id(), phase.kind, station, "", "",
                AtosScript.compose(phase.cue, profile, fallback), profile.volume(), profile.range(), trigger, phase.seconds, false);
            return phase==Phase.DEPARTURE ? protectSpeech(rule,profile.melody()) : rule;
        }
    }

    // CTCS can shorten the first FILE of a scripted departure. A recording-only
    // rule, however, is entirely cuttable, including its English closing warning.
    static BroadcastRule protectSpeech(BroadcastRule rule,boolean melody) {
        var parts=new ArrayList<>(rule.parts());
        if (!melody) parts.addFirst(Part.pause(0)); // the first spoken number is not a melody
        parts.add(Part.pause(800)); // queue, audio buffer and speaker propagation before door motion
        return new BroadcastRule(rule.id(),rule.kind(),rule.station(),rule.line(),rule.category(),List.copyOf(parts),
            rule.volume(),rule.range(),rule.trigger(),rule.value(),true);
    }

    record Plan(Profile profile, List<BroadcastRule> rules, Map<UUID, Preset> byId) {
        static Plan make(String name, Profile profile, Info fallback) {
            var rules = new ArrayList<BroadcastRule>();
            var byId = new HashMap<UUID, Preset>();
            for (var phase : Phase.values()) {
                var p = new Preset(name, profile, phase);
                rules.add(p.make(fallback));
                byId.put(p.id(), p);
            }
            return new Plan(profile, List.copyOf(rules), Map.copyOf(byId));
        }
    }

    // The traction tick can read the planned departure off the server thread.
    private static volatile Map<String, Plan> plans = Map.of();
    private static final Map<UUID, Long> busy = new HashMap<>();
    private static final Map<Train, UUID> approaching = new java.util.WeakHashMap<>();
    private static final double PLATFORM_GAP = 1.0;
    private static final Map<UUID, String> legacy = new HashMap<>();

    static void reset() {
        plans = Map.of();
        busy.clear();
        approaching.clear();
    }

    // Older CTCS saves still contain Station on disk, but clean() now strips it on load.
    public static void remember(net.minecraft.nbt.ListTag tags) {
        legacy.clear();
        for (var raw : tags) {
            var t = (net.minecraft.nbt.CompoundTag)raw;
            if (t.hasUUID("Id") && t.getUUID("Id").version() == 3 && !t.getString("Station").isBlank())
                legacy.put(t.getUUID("Id"), t.getString("Station"));
        }
    }

    static Preset legacyPreset(BroadcastRule rule, String station) {
        if (station == null || !rule.kind().platform || rule.id().version() != 3) return null;
        for (Phase phase : Phase.values()) {
            if (phase.kind != rule.kind()) continue;
            for (String mode : AtosScript.MODES) {
                for (int n = 0; n <= AtosScript.LAST_TRACK; n++) {
                    var preset = new Preset(station, new Profile(n, mode), phase);
                    if (preset.id().equals(rule.id())) return preset;
                }
            }
        }
        return null;
    }

    static void start(net.neoforged.neoforge.event.server.ServerStartedEvent event) {
        if (AtosLibrary.size() == 0) return;
        var server = event.getServer();
        var saved = AtosSettings.get(server);
        var store = BroadcastRules.get(server);
        var keep = new ArrayList<BroadcastRule>();
        var old = store.rules();
        var names = new java.util.HashSet<String>();
        for (var graph : com.simibubi.create.Create.RAILWAYS.trackNetworks.values())
            for (var point : graph.getPoints(com.simibubi.create.content.trains.graph.EdgePointType.STATION))
                names.add(point.name);
        for (var rule : old) {
            var p = legacyPreset(rule, legacy.get(rule.id()));
            if (p == null && rule.id().version() == 3 && rule.kind().platform) {
                for (String name : names) {
                    p = legacyPreset(rule, name);
                    if (p != null) break;
                }
            }
            if (p == null) keep.add(rule);
            else saved.stations.putIfAbsent(p.station(), p.profile());
        }
        legacy.clear();
        var result = new HashMap<String, Plan>();
        saved.stations.forEach((name, p) -> result.put(name, Plan.make(name, p, empty(server))));
        plans = Map.copyOf(result);
        if (keep.size() != old.size()) {
            saved.setDirty();
            store.replace(keep, store.words());
            TrainBroadcasts.rulesChanged(server);
        }
    }

    private static Info empty(MinecraftServer server) {
        return Info.resolve(server, List.of(), "", "", "", "", "", "", 0, "", 0);
    }

    static Profile profile(String station) {
        Plan plan = plans.get(station);
        return plan == null ? null : plan.profile;
    }

    static UUID channel(String station, Profile profile) {
        return new Preset(station, profile, Phase.DEPARTURE).id();
    }

    static int configure(MinecraftServer server, String name, Profile profile, Info info) {
        if (name.isBlank() || !name.equals(name.strip()) || name.length() > BroadcastRule.MAX_PATTERN
                || name.contains("*") || name.contains("?"))
            throw new IllegalArgumentException("駅名は64文字以内で前後の空白・*・? を除いてください");
        if (AtosLibrary.size() == 0) throw new IllegalArgumentException("ATOS音声を読み込めませんでした");
        var saved = AtosSettings.get(server);
        var updated = new HashMap<>(plans);
        if (profile == null) {
            updated.remove(name);
            saved.stations.remove(name);
        } else {
            updated.put(name, Plan.make(name, profile, info));
            saved.stations.put(name, profile);
        }
        plans = Map.copyOf(updated);
        saved.setDirty();
        net.createtraincontrol.announce.TrainBroadcasts.rebuildSpeakers(server);
        return profile == null ? 0 : Phase.values().length;
    }

    // Only substitute station-specific playback contexts. The CTCS editor, dictionary, idle and train rules
    // always keep their original snapshots. Turning ATOS off immediately restores the original station rules.
    public static List<BroadcastRule> at(List<BroadcastRule> original, GlobalStation station) {
        Plan p = station == null ? null : plans.get(station.name);
        if (p!=null) return p.rules;
        if (station==null || original.stream().noneMatch(PlatformAnnouncement::standClear)) return original;
        return original.stream().map(rule->PlatformAnnouncement.standClear(rule) ? protectSpeech(rule,false) : rule).toList();
    }

    // A departure from rest can cross both thresholds within a few seconds. Budget the run-up
    // to the requested speed, with the current speed as a lower bound during braking.
    static double travelSeconds(double distance, double speed, double target) {
        speed = Math.abs(speed);
        if (speed < .01) return Double.POSITIVE_INFINITY;
        double cruise = Math.max(speed, Math.abs(target));
        double acceleration = 3.0 / 72; // blocks/tick gained per second at 3 km/h/s
        double runUp = (cruise - speed) / acceleration;
        double accelerating = (cruise + speed) * 10 * runUp;
        if (distance <= accelerating)
            return (Math.sqrt(speed * speed + acceleration * Math.max(0, distance) / 10) - speed) / acceleration;
        return runUp + (distance - accelerating) / (20 * cruise);
    }

    static double eta(Train train) {
        return travelSeconds(train.navigation.distanceToDestination, train.speed, train.targetSpeed);
    }

    public static void updateTrip(Train train) {
        var next = train.navigation.destination;
        if (next == null || train.currentStation != null || !next.id.equals(approaching.get(train)))
            approaching.remove(train);
    }

    public static List<BroadcastRule> approaching(List<BroadcastRule> original, GlobalStation station, Train train, MinecraftServer server) {
        Plan p = plans.get(station.name);
        if (p == null) return original;
        // Withhold the rule before CTCS consumes its once-per-trip flag. Re-evaluate on the next sample.
        if (PlatformBrake.stationAlarm(station.id) || PlatformBrake.active(train) || busy(station, server)) return List.of();
        if (train.navigation.destination == null || !station.id.equals(train.navigation.destination.id)) return p.rules;
        double eta = eta(train);
        if (eta > Phase.FORECAST.seconds) return List.of();
        if (eta > Phase.APPROACH.seconds) return eta >= 50 && !station.id.equals(approaching.get(train))
            ? List.of(p.rules.get(Phase.FORECAST.ordinal())) : List.of();
        approaching.put(train, station.id);
        return List.of(p.rules.get(Phase.APPROACH.ordinal()));
    }

    public static void reserveInbound(GlobalStation station, MinecraftServer server, BroadcastRule live, double played) {
        reserve(station, server, Math.max(played, seconds(server, live.parts())) + PLATFORM_GAP);
    }

    static boolean busy(GlobalStation station, MinecraftServer server) {
        return busy.getOrDefault(station.getId(), 0L) > server.overworld().getGameTime();
    }

    public static void reserve(GlobalStation station, MinecraftServer server, double seconds) {
        long now = server.overworld().getGameTime();
        busy.values().removeIf(until -> until <= now);
        busy.put(station.getId(), now + (long) Math.ceil(seconds * 20));
    }

    static String inboundCue(Phase phase, double eta, String destination, boolean terminal, boolean technical) {
        if (technical || eta < 1) return "";
        // A short hop can cross both thresholds on the same sample. Never play both.
        if (phase == Phase.FORECAST)
            return eta >= 50 && !terminal && !DestinationNames.isService(destination) ? "next" : "";
        if (eta < 9) return "short";
        return switch (destination) {
            case "回送" -> "empty";
            case "試運転" -> "test";
            case "臨時" -> "special";
            case "団体" -> "charter";
            default -> terminal ? "terminate" : "approach";
        };
    }

    static double seconds(MinecraftServer server, List<Part> parts) {
        double total = 0;
        for (var part : parts) {
            if (part.audio().isBlank()) {
                total += part.value() / 1000.;
                continue;
            }
            Float clip = AtosLibrary.duration(part.audio());
            total += clip != null ? clip : AudioStore.find(server, part.audio()).orElseThrow(
                () -> new IllegalArgumentException("CTCSの単語音声が見つかりません")).seconds();
        }
        return total;
    }

    // Measure the actual dictionary recordings. Cut only at complete messages.
    static List<Part> fit(MinecraftServer server, Phase phase, double eta, Profile profile,
                          Info info, List<Part> parts) {
        double room = eta - .6;
        if (phase == Phase.FORECAST)
            return seconds(server, parts) + PLATFORM_GAP <= room - Phase.APPROACH.seconds ? parts : List.of();
        if (phase != Phase.APPROACH || seconds(server, parts) <= room) return parts;
        int end = parts.indexOf(Part.file(AtosLibrary.clip(profile.prefix() + "warning").id()));
        if (end > 0) {
            var japanese = parts.subList(0, end + 1);
            if (seconds(server, japanese) <= room) return List.copyOf(japanese);
            var voiceOnly = japanese.subList(2, japanese.size());
            if (seconds(server, voiceOnly) <= room) return List.copyOf(voiceOnly);
        }
        var shortCue = AtosScript.compose("short", profile, info);
        return seconds(server, shortCue) <= room ? shortCue : List.of();
    }

    public static BroadcastRule forTrip(MinecraftServer server, GlobalStation station, String[] labels,
                                        BroadcastRule rule, Train train) {
        Plan plan = plans.get(station.name);
        var preset = plan == null ? null : plan.byId.get(rule.id());
        if (preset == null || AtosLibrary.size() == 0 || !preset.station.equals(station.name)) return rule;
        var phase = preset.phase;
        if (phase == Phase.DEPARTURE) return rule;
        var names = StationNames.get(server);
        String here = DestinationNames.station(names, station.name).ja();
        var schedule = train.runtime.getSchedule();
        boolean technical = schedule != null && DispatchPlans.technicalStop(train, train.runtime.currentEntry);
        if (technical && phase != Phase.PASSING) return null;
        if (phase == Phase.PASSING) return singlePlay(rule, rule.parts());
        String dest = labels[2];
        var sign = RailServices.sign(train.id);
        if (dest.isBlank() && sign != null) dest = sign.destination();
        if (dest.isBlank() && schedule != null) {
            var route = OnboardSystems.route(train, names, false, "");
            if (!schedule.cyclic || (train.runtime.currentTitle != null && !train.runtime.currentTitle.isBlank()))
                dest = route.terminal().ja();
        }
        if (!dest.isBlank() && !DestinationNames.isService(dest))
            dest = DestinationNames.destination(names, dest).ja();
        boolean terminal = schedule != null && !schedule.cyclic && !dest.isBlank()
            && dest.replaceFirst("行き?$", "").equals(here);
        String cue;
        double eta = Double.POSITIVE_INFINITY;
        if (phase == Phase.ARRIVAL) {
            if (DestinationNames.isService(dest) && !dest.equals("臨時")) return null;
            cue = terminal ? "end" : "arrival";
        } else {
            eta = eta(train);
            cue = inboundCue(phase, eta, dest, terminal, technical);
            if (cue.isEmpty()) return null;
        }
        int cars = train.carriages.size();
        Profile profile = phase == Phase.FORECAST ? AtosTimetable.now(preset.profile, server) : preset.profile;
        String time = phase == Phase.FORECAST ? AtosTimetable.departure(train, station) : "";
        String service = sign != null && !sign.name().isBlank() ? sign.name() : labels[1];
        String[] destinations = dest.endsWith("方面") ? new String[]{dest} : dest.split("[＆&・]", 2);
        var second = destinations.length == 2 ? AtosDetails.stop(server, profile, destinations[1]) : null;
        var info = Info.resolve(server, BroadcastRules.wordSnapshot(), here, station.name,
            second != null && second.present() ? destinations[0] : dest, "",
            labels[0], service, cars > 17 ? 0 : cars, time, 0, profile);
        if (second != null && second.present() && info.to().present() && !info.direction())
            info = info.detail(new AtosScript.Details("", 0, List.of(), second));
        info = AtosDetails.live(server, profile, info, service, train.name.getString());
        if (phase == Phase.FORECAST && !info.named() && !info.timed() && info.cars() == 0) return null;
        var parts = fit(server, phase, eta, profile, info, AtosScript.compose(cue, profile, info));
        if (parts.isEmpty()) return null;
        return singlePlay(rule, parts);
    }

    static BroadcastRule singlePlay(BroadcastRule rule, List<Part> parts) {
        // CTCS loops a trailing file until arrival. A sentence must never be interpreted as a melody.
        if (rule.kind().onTheWay()) {
            var once = new ArrayList<>(parts);
            once.add(Part.pause(1));
            parts = List.copyOf(once);
        }
        return new BroadcastRule(rule.id(), rule.kind(), rule.station(), "", "", parts, rule.volume(), rule.range(),
            rule.trigger(), rule.value(), false);
    }
}
