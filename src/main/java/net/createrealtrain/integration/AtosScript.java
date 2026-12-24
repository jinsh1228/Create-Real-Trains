package net.createrealtrain.integration;

import net.createrealtrain.integration.AtosLibrary.Pair;
import net.createtraincontrol.announce.audio.AudioPackets;
import net.createtraincontrol.announce.Part;
import net.createtraincontrol.announce.Var;
import net.createtraincontrol.announce.Word;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Compose whole grammatical groups. A missing dictionary entry never leaves a dangling suffix. */
final class AtosScript {
    static final int LAST_TRACK = 23;
    static final List<String> MODES = List.of("female", "male", "female_gate", "male_gate");
    static final Set<Integer> DELAYS = Set.of(5, 10, 15, 20, 25, 30, 40, 50, 60);
    static final List<String> PROGRAMS = List.of(
        "next", "following", "approach", "short", "arrival", "boarding", "depart", "close", "leave",
        "pass", "empty", "terminate", "end", "test", "special", "charter", "first", "last",
        "transfer", "next_stop", "stops", "local_after", "direct", "via", "cars", "green", "reserved",
        "short_front", "short_middle", "short_rear", "split", "ahead", "overtake", "connection",
        "priority", "queue", "queue3", "gap", "watch", "clear", "rush", "wait", "later", "soon_depart",
        "attention", "delay", "cancel", "change", "suspend", "resume", "check", "signal", "weather",
        "emergency", "stop_button", "fall", "smoke", "phone", "bag", "chime", "melody", "doors", "morning",
        "next_plain", "morning_next", "east_local", "east_rapid");
    private static final List<String> SERVICES = List.of("local", "ordinary", "rapid", "commuter",
        "special_rapid", "semi", "express", "limited", "inner", "outer");
    private static final Map<String, String> ALIASES = Map.ofEntries(
        Map.entry("各駅停車", "local"), Map.entry("各停", "local"), Map.entry("普通", "ordinary"),
        Map.entry("快速", "rapid"), Map.entry("通勤快速", "commuter"), Map.entry("特別快速", "special_rapid"),
        Map.entry("特快", "special_rapid"), Map.entry("区間快速", "semi"), Map.entry("急行", "express"),
        Map.entry("特急", "limited"), Map.entry("内回り", "inner"), Map.entry("外回り", "outer"));

    enum Greeting { AUTO, MORNING, STANDARD, NONE }
    enum CarOrder { AUTO, BEFORE, AFTER, OFF }

    record Profile(int track, String mode, boolean numbered, Greeting greeting, boolean shortEnglish,
                   boolean closeEnglish, boolean melody, int volume, int range, CarOrder carOrder) {
        Profile(int track, String mode, boolean numbered, Greeting greeting, boolean shortEnglish,
                boolean closeEnglish, boolean melody, int volume, int range) {
            this(track, mode, numbered, greeting, shortEnglish, closeEnglish, melody, volume, range, CarOrder.AUTO);
        }
        Profile(int track, String mode) {
            this(track, mode, true, Greeting.AUTO, false, true, true, 90, 32);
        }

        Profile withGreeting(Greeting setting) {
            return new Profile(track, mode, numbered, setting, shortEnglish, closeEnglish, melody, volume, range, carOrder);
        }

        Profile {
            if (greeting == null || carOrder == null || volume < 1 || volume > 100 || range < 4 || range > 128)
                throw new IllegalArgumentException("音量は1〜100、範囲は4〜128ブロックです");
            if (track < 0 || track > LAST_TRACK || !MODES.contains(mode))
                throw new IllegalArgumentException("番線は0〜23、声は " + String.join(" / ", MODES));
        }
        boolean male() { return mode.startsWith("male"); }
        String prefix() { return mode.startsWith("female") ? "f_" : "m_"; }
        String english() { return mode.startsWith("female") ? "en_" : "em_"; }
        boolean gates() { return mode.endsWith("_gate"); }
    }

    record Details(String title, int number, List<Pair> stops, Pair second) {
        static final Details EMPTY = new Details("", 0, List.of(), new Pair("", ""));
        Details {
            stops = List.copyOf(stops);
            if (stops.size() > 14) throw new IllegalArgumentException("停車駅は1回に14駅までです");
            if (number < 0 || number > 99 || number > 0 && title.isEmpty())
                throw new IllegalArgumentException("号数は愛称と一緒に1〜99で指定してください");
        }
    }

    record Info(Pair here, Pair to, Pair via, Pair line, String service, boolean direction,
                int cars, int hour, int minute, int delay, String approachPhrase, String forecastPhrase, Details details) {
        Info(Pair here, Pair to, Pair via, Pair line, String service, boolean direction, int cars, int hour,
             int minute, int delay, String approachPhrase, String forecastPhrase) {
            this(here, to, via, line, service, direction, cars, hour, minute, delay, approachPhrase, forecastPhrase, Details.EMPTY);
        }
        Info detail(Details d) {
            if (d.second.present() && (!to.present() || direction))
                throw new IllegalArgumentException("二つの行先を指定してください");
            return new Info(here, to, via, line, d.title.isEmpty() ? service : "limited", direction, cars, hour,
                minute, delay, approachPhrase, forecastPhrase, d);
        }
        boolean timed() { return hour >= 0; }
        boolean named() { return to.present() || !service.isEmpty(); }
        static Info resolve(MinecraftServer server, List<Word> words, String station, String rawStation,
                            String dest, String via, String line, String service, int cars, String time, int delay) {
            return resolve(server, words, station, rawStation, dest, via, line, service, cars, time, delay,
                new Profile(1, "female"));
        }
        static Info resolve(MinecraftServer server, List<Word> words, String station, String rawStation,
                            String dest, String via, String line, String service, int cars, String time, int delay,
                            Profile profile) {
            int hour = -1, minute = -1;
            if (!time.isEmpty()) {
                if (!time.matches("([01]?[0-9]|2[0-3]):[0-5][0-9]"))
                    throw new IllegalArgumentException("時刻は 0:00〜23:59 の範囲です");
                var clock = time.split(":");
                hour = Integer.parseInt(clock[0]);
                minute = Integer.parseInt(clock[1]);
            }
            if (cars < 0 || cars > 17) throw new IllegalArgumentException("両数は1〜17です");
            if (delay != 0 && !DELAYS.contains(delay))
                throw new IllegalArgumentException("遅れは5、10、15、20、25、30、40、50、60分から選んでください");
            var here = AtosLibrary.station(server, words, profile, station, rawStation);
            String base = dest.replaceFirst("行き?$", "");
            boolean direction = base.endsWith("方面");
            if (direction) base = base.substring(0, base.length() - 2);
            var to = AtosLibrary.destination(server, words, profile, base, dest);
            var first = AtosLibrary.station(server, words, profile, via);
            if (direction && base.contains("・")) {
                // Accept a single recorded direction or two independent station names.
                first = new Pair("", "");
                if (!to.present()) {
                    var pair = base.split("・", 2);
                    var a = AtosLibrary.station(server, words, profile, pair[0]);
                    var b = AtosLibrary.station(server, words, profile, pair[1]);
                    if (a.present() && b.present()) {
                        first = a;
                        to = b;
                    }
                }
            }
            String ending = base + (direction ? "方面" : "");
            return new Info(here, to, first,
                AtosLibrary.word(server, words, Var.LINE, line), AtosScript.service(service), direction,
                cars, hour, minute, delay,
                to.present() ? AtosLibrary.word(server, words, Var.DESTINATION, "接近:" + ending).ja() : "",
                to.present() ? AtosLibrary.word(server, words, Var.DESTINATION, "予告:" + ending).ja() : "");
        }
    }

    static String service(String name) {
        return SERVICES.contains(name) ? name : ALIASES.getOrDefault(name, "");
    }

    private final Profile profile;
    private final Info info;
    private final List<Part> parts = new ArrayList<>();

    private AtosScript(Profile profile, Info info) {
        this.profile = profile;
        this.info = info;
    }

    static List<Part> compose(String cue, Profile profile, Info info) {
        if (!PROGRAMS.contains(cue)) throw new IllegalArgumentException("放送名を確認してください　" + cue);
        var script = new AtosScript(profile, info);
        script.build(cue);
        // Live sequences bypass the 32-part editor. Keep a slot for the no-loop marker.
        if (script.parts.isEmpty() || script.parts.size() >= AudioPackets.PlaySequence.MAX_PARTS)
            throw new IllegalArgumentException("ホーム放送が長すぎます");
        return List.copyOf(script.parts);
    }

    private void play(int gap, String id) {
        if (!parts.isEmpty() && gap > 0) parts.add(Part.pause(gap));
        parts.add(Part.file(id));
    }
    private void cue(String name) { play(0, AtosLibrary.clip(name).id()); }
    private void ja(int gap, String key) { play(gap, AtosLibrary.clip(profile.prefix() + key).id()); }
    private void en(int gap, String key) { play(gap, AtosLibrary.clip(profile.english() + key).id()); }
    private void track(int gap) { en(gap, "number_" + profile.track); }
    private int gap(int female, int male) { return profile.prefix().equals("f_") ? female : male; }
    private boolean pair() { return info.direction && info.to.present() && info.via.present(); }
    private void japaneseDestination(boolean inbound) {
        // A name with a different continuation can have a different accent.
        // A dictionary phrase includes the suffix and both places on a loop.
        String phrase = inbound ? info.approachPhrase : info.forecastPhrase;
        int lead = inbound ? gap(315, 285) : 335;
        if (info.details.second.present()) {
            play(lead, info.to.ja());
            ja(0, "junction");
            play(240, info.details.second.ja());
            ja(0, inbound ? "bound" : "for");
            return;
        }
        if (!phrase.isEmpty()) {
            play(lead, phrase);
            return;
        }
        if (pair()) play(inbound ? gap(385, 265) : 325, info.via.ja());
        play(pair() ? (inbound ? gap(235, 285) : 205) : lead, info.to.ja());
        if (inbound) ja(0, info.direction ? "toward" : "bound");
        else ja(0, info.direction ? "to_direction" : "for");
    }
    private void englishDestination(boolean approach) {
        // Include the observed boundary between the two stations. The dictionary
        // decides the word length, so even a long custom name finishes in full.
        int lead = approach ? gap(140, 200) : 130;
        if (pair()) {
            play(approach ? lead : 120, info.via.en());
            en(approach ? gap(155, 250) : 110, "and");
            lead = approach ? gap(155, 245) : 130;
        }
        play(lead, info.to.en());
        if (info.details.second.present()) {
            en(110, "and");
            play(110, info.details.second.en());
        }
    }

    private static void require(boolean found, String what) {
        if (!found) throw new IllegalArgumentException("必要な情報がありません　" + what);
    }

    private void bilingual(String key) {
        ja(340, key);
        en(540, key);
    }

    private void build(String key) {
        int n = profile.track;
        switch (key) {
            case "next", "following", "boarding", "next_plain", "morning_next" -> board(key);
            case "morning" -> ja(0, "morning");
            case "attention" -> {
                ja(0, "attention");
                en(540, profile.male() ? "alert" : "attention");
            }
            case "east_local", "east_rapid" -> compactEnglish(key, 0);
            case "approach", "short", "pass", "terminate", "empty", "test", "charter", "special" -> inbound(key);
            case "arrival" -> {
                if (info.here.present()) {
                    play(0, info.here.ja());
                    play(480, info.here.ja());
                }
                ja(770, "thank_you");
            }
            case "depart", "doors", "close", "leave" -> {
                if (key.equals("depart") && profile.melody) cue("depart");
                ja(890, "track_" + n);
                if (key.equals("leave")) {
                    ja(110, "leave");
                    en(480, "leave");
                    track(35);
                } else {
                    ja(gap(215, 145), "shutting");
                    ja(gap(850, 730), "caution");
                    // Shinagawa platform 4: the same female English voice follows the male Japanese voice.
                    // The observed 2.10 s silence includes about 125 ms at the edges of the two clips.
                    if (key.equals("close") || (key.equals("depart") && profile.closeEnglish))
                        play(1975, AtosLibrary.clip("en_closing_doors").id());
                }
            }
            case "clear" -> {
                if (profile.gates()) bilingual("gates");
                else bilingual("clear");
            }
            case "change" -> {
                ja(0, "change");
                ja(280, "track_" + n);
                ja(0, "new_track");
                en(560, "change");
                track(35);
            }
            case "cars" -> {
                require(info.cars > 0, "cars=1〜17");
                japaneseCars(0);
                en(490, "cars_" + info.cars);
            }
            case "transfer", "direct" -> {
                require(info.line.present(), "CTCS 路線 / line=");
                play(0, info.line.ja());
                ja(0, key);
                en(550, key);
                play(50, info.line.en());
            }
            case "next_stop", "local_after", "stops", "via" -> {
                if (key.equals("stops") && !info.details.stops.isEmpty()) {
                    var names = info.details.stops;
                    ja(0, "stop_list");
                    for (Pair stop : names) play(215, stop.ja());
                    ja(0, "stops");
                    en(540, "stops");
                    for (int i = 0; i < names.size(); i++) {
                        if (i > 0 && i == names.size() - 1) en(120, "and");
                        play(120, names.get(i).en());
                    }
                    return;
                }
                require(info.to.present(), "CTCS 駅 / to=");
                if (key.equals("next_stop")) ja(0, "stop");
                if (key.equals("stops")) ja(0, "stop_list");
                if (key.equals("via")) require(info.via.present(), "CTCS 駅 / via=");
                boolean two = info.via.present() && (key.equals("via") || key.equals("stops"));
                if (two) {
                    play(130, info.via.ja());
                    if (key.equals("via")) ja(0, "via");
                }
                play(130, info.to.ja());
                ja(0, key.equals("via") ? "for" : key.equals("local_after") ? key : "stops");
                en(540, key.equals("next_stop") ? "stop" : key.equals("via") ? "train" : key);
                if (key.equals("via")) en(0, "is_for");
                if (two && key.equals("stops")) {
                    play(50, info.via.en());
                    en(30, "and");
                }
                play(50, info.to.en());
                if (key.equals("via")) {
                    en(40, "via");
                    play(45, info.via.en());
                }
            }
            case "delay" -> {
                ja(0, "attention");
                ja(360, "next");
                ja(120, "of_" + n);
                ja(0, "topic");
                if (info.delay > 0) {
                    ja(140, "delay_" + info.delay);
                    ja(0, "late");
                    en(510, "delay_" + info.delay);
                } else bilingual("delay");
            }
            case "signal", "weather" -> {
                ja(0, "attention");
                ja(360, key);
                ja(80, "suspend");
                en(490, key);
                en(230, "suspend");
            }
            case "chime" -> cue("approach");
            case "melody" -> cue("depart");
            default -> bilingual(key);
        }
    }

    private void board(String key) {
        int n = profile.track;
        boolean boarding = key.equals("boarding");
        boolean plain = key.equals("next_plain") || !profile.numbered;
        boolean morning = key.equals("morning_next") || profile.greeting == Greeting.MORNING;
        if (key.equals("next_plain") || key.equals("morning_next")) key = "next";
        if (boarding) {
            ja(0, "track_" + n);
            ja(0, "boarding");
        } else {
            if (key.equals("next")) {
                if (morning) ja(0, "morning");
                else if (profile.greeting == Greeting.STANDARD || profile.greeting == Greeting.AUTO && info.timed())
                    ja(0, "operator");
            }
            boolean express = info.service.equals("limited");
            if (plain && !express && key.equals("next")) ja(805, "next_train");
            else {
                ja(845, key);
                if (!plain) ja(335, "of_" + n);
                ja(plain ? 80 : 330, express ? "train_topic" : "topic");
            }
        }
        if (info.timed()) {
            ja(430, "hour_" + info.hour);
            ja(250, "min_" + info.minute);
        }
        boolean classified = !info.service.isEmpty() && !(info.direction && info.to.present());
        if (classified) ja(425, info.service);
        expressName();
        if (info.to.present()) {
            japaneseDestination(false);
        } else if (!info.service.isEmpty()) ja(0, "is");
        else if (info.timed()) ja(0, "is");
        else if (info.cars == 0) ja(80, "soon_depart");
        // The timed English forecast is a complete phrase. The car count can be
        // placed on either side of it, depending on the station's announcement order.
        boolean timed = profile.male() && key.equals("next") && info.timed() && !plain;
        if (timed) {
            if (profile.carOrder == CarOrder.BEFORE) japaneseCars(470);
            timedDeparture(classified);
            if (profile.carOrder == CarOrder.AFTER || profile.carOrder == CarOrder.AUTO) japaneseCars(1430);
            return;
        }
        if (info.cars > 0) {
            if (info.named() || info.timed()) japaneseCars(320);
            else ja(100, "cars_" + info.cars);
        }
        if (plain && !boarding) return;
        if (info.named()) {
            if (key.equals("next")) en(740, "departing_" + n);
            else {
                en(500, key);
                track(35);
            }
            if (classified) {
                en(40, "is_" + info.service + (info.to.present() ? "_to" : ""));
            } else en(40, "is_for");
            if (info.to.present()) englishDestination(false);
        } else if (info.cars == 0 && !info.timed()) {
            en(500, "leaves");
            track(40);
        }
        if (info.cars > 0) en(420, "cars_" + info.cars);
    }

    private void japaneseCars(int lead) {
        if (info.cars <= 0) return;
        boolean eleven = profile.male() && info.cars == 11;
        ja(lead, eleven ? "prefix_11" : "train_prefix");
        ja(eleven ? 293 : 110, "cars_" + info.cars);
    }

    private String englishKind(boolean classified) {
        if (!classified) return "train";
        return switch (info.service) {
            case "ordinary", "local" -> "local";
            case "rapid", "limited" -> info.service;
            default -> "train";
        };
    }

    private void maleService(String kind, boolean arrival) {
        int gap = arrival ? (kind.equals("local") ? 409 : 434)
            : (info.hour < 12 ? 197 : 189) - (kind.equals("rapid") ? 20 : 0);
        en(gap, (arrival ? "detail_" : "clock_") + kind);
        boolean shiosai = kind.equals("limited") && info.details.number == 3
            && info.details.title.equals(AtosLibrary.clip("m_express_11").id());
        if (shiosai) en(159, "shiosai_3");
        if (info.to.present()) {
            en(shiosai ? 97 : switch (kind) {
                case "local" -> arrival ? 104 : 102;
                case "rapid" -> arrival ? 102 : 128;
                default -> 117;
            }, "bound_for");
            if (pair() || info.details.second.present()) englishDestination(arrival);
            else play(95, info.to.en());
        }
    }

    private void timedDeparture(boolean classified) {
        AtosClock.play(profile.track, info.hour, info.minute, this::en);
        maleService(englishKind(classified), false);
    }

    private void expressName() {
        if (!info.details.title.isEmpty()) {
            play(180, info.details.title);
            if (info.details.number > 0) ja(80, "go_" + info.details.number);
        }
    }

    // Milliseconds of silence between the actual cut points of the approved takes.
    private static final int[] NUMBER_GAP = {331,261,261,196,156,176,291,291,241,276,261,331,
        301,266,286,296,326,326,311,321,306,301,301,306};
    private static final int[] WARNING_GAP = {574,630,635,592,633,558,631,627,615,627,610,487,
        493,509,485,484,484,456,474,509,589,434,508,449};
    private void compactEnglish(String key, int lead) {
        int n = profile.track;
        play(lead, AtosLibrary.clip(key).id());
        play(NUMBER_GAP[n], AtosLibrary.clip("east_n" + n).id());
        play(WARNING_GAP[n], AtosLibrary.clip("east_stand").id());
    }

    private void inbound(String key) {
        int n = profile.track;
        boolean normal = key.equals("approach");
        boolean pass = key.equals("pass");
        if (!key.equals("short")) cue("approach");
        ja(gap(1110, 975), "soon");
        ja(gap(420, 265), (pass ? "pass_" : "in_") + n);
        if (key.equals("short")) {
            ja(90, "pending");
            return;
        }
        boolean classified = !info.service.isEmpty() && !(info.direction && info.to.present());
        if (normal) {
            if (classified) ja(gap(280, 235), info.service);
            expressName();
            if (info.to.present()) {
                japaneseDestination(true);
            } else ja(145, classified ? "coming" : "arrive");
        } else ja(265, key);
        ja(gap(1930, 1160), "warning");
        boolean shortForm = normal && profile.shortEnglish && !info.direction && !info.details.second.present()
            && List.of("rapid", "local", "ordinary").contains(info.service);
        var order = profile.carOrder;
        if (order == CarOrder.AUTO) order = shortForm ? CarOrder.BEFORE : CarOrder.AFTER;
        if (normal && order == CarOrder.BEFORE) japaneseCars(1510);
        englishInbound(normal, pass, key, classified, shortForm);
        if (normal && order == CarOrder.AFTER) japaneseCars(1260);
    }

    private void englishInbound(boolean normal, boolean pass, String key, boolean classified, boolean shortForm) {
        int n = profile.track;
        if (shortForm) {
            compactEnglish(info.service.equals("rapid") ? "east_rapid" : "east_local", gap(2010, 1490));
            return;
        }
        en(gap(2010, 1960), "alert");
        int lead = gap(380, 390);
        if (normal && profile.male() && !englishKind(classified).equals("train")) {
            maleService(englishKind(classified), true);
            en(info.to.present() ? 285 : 155, "on");
            track(162);
        } else if (normal && info.named()) {
            if (info.to.present()) {
                en(lead, (classified ? info.service : "train") + "_to");
                englishDestination(true);
                en(gap(365, 385), "on");
            } else en(lead, info.service + "_on");
            track(gap(170, 160));
        } else if (normal) en(lead, "incoming_" + n);
        else if (pass) {
            en(gap(350, 489), "pass");
            track(gap(117, 85));
        } else en(lead, key);
        en(gap(255, pass ? 337 : 290), "safety");
        en(gap(495, pass ? 389 : 394), "stand");
    }
}
