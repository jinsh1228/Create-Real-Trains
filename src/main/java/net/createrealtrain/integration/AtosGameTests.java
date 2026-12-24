package net.createrealtrain.integration;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.signal.TrackEdgePoint;
import net.createrealtrain.integration.AtosPlatform.Phase;
import net.createrealtrain.integration.AtosScript.Info;
import net.createrealtrain.integration.AtosScript.Profile;
import net.createtraincontrol.announce.*;
import net.createtraincontrol.announce.audio.AudioStore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class AtosGameTests {
    @GameTest(template = "rail_yard")
    public static void platformScripts(GameTestHelper h) {
        var server = h.getLevel().getServer();
        h.assertTrue(AtosLibrary.size() >= 1400 && AtosScript.PROGRAMS.size() == 67, "Platform catalog");
        var a = AtosLibrary.clip("f_train").id();
        var b = AtosLibrary.clip("en_train").id();
        var words = List.of(new Word(Var.STATION, "臨海中央", a), new Word(Var.STATION, "en:臨海中央", b),
            new Word(Var.STATION, "浜辺", a), new Word(Var.LINE, "湾岸線", b));
        var info = Info.resolve(server, words, "浜辺", "浜辺 [西]", "臨海中央行き", "浜辺",
            "湾岸線", "快速", 17, "23:59", 25);
        h.assertTrue(info.to().ja().equals(a) && info.to().en().equals(b) && info.via().en().equals(a),
            "Collect station readings independently for both languages");
        for (var mode : AtosScript.MODES) {
            for (int n = 0; n <= 23; n++) {
                var profile = new Profile(n, mode);
                AtosLibrary.clip(profile.english() + "incoming_" + n);
                AtosLibrary.clip(profile.english() + "departing_" + n);
                AtosLibrary.clip(profile.prefix() + "track_" + n);
                for (var cue : AtosScript.PROGRAMS) {
                    var parts = AtosScript.compose(cue, profile, info);
                    var result = Script.resolve(parts, Var.Values.NONE, Map.of(), id -> 1f, s -> Optional.empty());
                    h.assertTrue(!result.isEmpty() && result.parts().size() == parts.size(), "CTCS round trip " + cue);
                    if (cue.equals("approach")) {
                        h.assertTrue(parts.contains(Part.file(AtosLibrary.clip(profile.prefix() + "in_" + n).id()))
                            && parts.contains(Part.file(AtosLibrary.clip(profile.english() + "number_" + n).id()))
                            && parts.contains(Part.file(AtosLibrary.clip(profile.prefix() + "warning").id())),
                            "Track number, tactile strip and voice " + profile);
                    } else if (cue.equals("close")) {
                        h.assertTrue(parts.subList(parts.size() - 3, parts.size()).equals(List.of(
                            Part.file(AtosLibrary.clip(profile.prefix() + "caution").id()), Part.pause(1975),
                            Part.file(AtosLibrary.clip("en_closing_doors").id()))),
                            "Bilingual door warning");
                    } else if (cue.equals("depart")) {
                        h.assertTrue(parts.getLast().equals(Part.file(AtosLibrary.clip("en_closing_doors").id()))
                            && parts.get(parts.size()-2).equals(Part.pause(1975)),
                            "Japanese and English are one automatic departure");
                    } else if (cue.equals("clear")) {
                        h.assertTrue(parts.contains(Part.file(AtosLibrary.clip(profile.english() + "gates").id()))
                            == profile.gates(), "Platform gates " + profile);
                    }
                }
            }
        }
        for (String voice : List.of("f_", "m_")) {
            for (int i = 0; i < 60; i++) {
                if (i < 24) AtosLibrary.clip(voice + "hour_" + i);
                AtosLibrary.clip(voice + "min_" + i);
            }
            for (int i = 1; i <= 17; i++) {
                AtosLibrary.clip(voice + "cars_" + i);
                AtosLibrary.clip("en_cars_" + i);
            }
        }
        var loop = Info.resolve(server, words, "町", "町", "浜辺・臨海中央方面行き", "", "", "内回り", 11, "15:32", 0);
        h.assertTrue(loop.direction() && loop.via().present() && loop.to().en().equals(b), "Two stations in order");
        for (var mode : AtosScript.MODES) {
            var profile = new Profile(2, mode);
            var parts = AtosScript.compose("approach", profile, loop);
            boolean female = mode.startsWith("female");
            int start = parts.indexOf(Part.file(AtosLibrary.clip(profile.english() + "train_to").id()));
            h.assertTrue(start > 0 && parts.subList(start + 1, start + 8).equals(List.of(
                Part.pause(female ? 140 : 200), Part.file(a),
                Part.pause(female ? 155 : 250), Part.file(AtosLibrary.clip(profile.english() + "and").id()),
                Part.pause(female ? 155 : 245), Part.file(b), Part.pause(female ? 365 : 385))),
                "English approach preserves custom names and speaker-specific pauses " + profile);
        }
        for (String cue : List.of("next", "following", "boarding", "approach")) {
            var parts = AtosScript.compose(cue, new Profile(2, "male_gate"), loop);
            h.assertTrue(parts.contains(Part.file(AtosLibrary.clip("em_and").id()))
                && !parts.contains(Part.file(AtosLibrary.clip("m_inner").id())), "Direction " + cue);
        }
        var fullInbound = AtosLibrary.clip("f_arrive").id();
        var fullNext = AtosLibrary.clip("f_train_prefix").id();
        var optional = List.of(words.get(0), words.get(1), new Word(Var.DESTINATION, "接近:臨海中央", fullInbound),
            new Word(Var.DESTINATION, "予告:臨海中央", fullNext));
        var named = Info.resolve(server, optional, "", "", "臨海中央行き", "", "", "", 0, "", 0);
        var approach = AtosScript.compose("approach", new Profile(1, "female"), named);
        var forecast = AtosScript.compose("next", new Profile(1, "female"), named);
        h.assertTrue(approach.contains(Part.file(fullInbound)) && !approach.contains(Part.file(a))
            && !approach.contains(Part.file(AtosLibrary.clip("f_bound").id())) && approach.contains(Part.file(b))
            && forecast.contains(Part.file(fullNext)) && !forecast.contains(Part.file(AtosLibrary.clip("f_for").id())),
            "Context-specific destination phrases keep English and never duplicate a suffix");
        var blank = Info.resolve(server, List.of(), "町", "町", "未登録", "", "", "", 0, "", 0);
        for (var kind : List.of("local", "ordinary", "rapid", "commuter", "special_rapid",
                "express", "limited", "semi", "inner", "outer")) {
            var p = new Profile(17, "male");
            for (String destination : List.of("臨海中央", "")) {
                var trip = Info.resolve(server, words, "浜辺", "浜辺", destination, "", "", kind, 11, "", 0);
                AtosScript.compose("approach", p, trip);
                AtosScript.compose("next", p, trip);
            }
        }
        var generic = AtosScript.compose("approach", new Profile(23, "female"), blank);
        var female = new Profile(23, "female");
        var ja = AtosPlatform.fit(server, Phase.APPROACH, 20, female, blank, generic);
        h.assertTrue(ja.getLast().audio().equals(AtosLibrary.clip("f_warning").id())
            && AtosPlatform.seconds(server, ja) < 20 && ja.size() < generic.size(), "Complete Japanese on short hops");
        h.assertTrue(AtosPlatform.fit(server, Phase.APPROACH, 36, female, blank, generic).equals(generic)
            && AtosPlatform.fit(server, Phase.APPROACH, 2, female, blank, generic).isEmpty()
            && AtosPlatform.fit(server, Phase.FORECAST, 50, female, blank, generic).isEmpty(),
            "Reserve platform time before arrival and protect the next trigger");
        h.assertTrue(generic.contains(Part.file(AtosLibrary.clip("f_arrive").id()))
            && !generic.contains(Part.file(AtosLibrary.clip("f_bound").id())), "Omit missing destinations");
        h.assertTrue(AtosCommands.options("東 1|to=臨海中央|time=23:59").get("station").equals("東 1"), "Custom station");
        if ("1".equals(System.getenv("CRT_ATOS_PREVIEW"))) exportPreview();
        h.succeed();
    }

    @GameTest(template = "rail_yard")
    public static void platformClockAndOrder(GameTestHelper h) {
        var server = h.getLevel().getServer();
        var p = new Profile(9, "male_gate");
        var name = AtosLibrary.clip("m_jy01").id();
        var station = new Word(Var.STATION, "奥多摩", name);
        var english = new Word(Var.STATION, "en:奥多摩", name);
        h.assertTrue(AtosLibrary.station(server, List.of(station), p, "奥多摩").en()
            .equals(AtosLibrary.clip("em_okutama").id()), "Use male reading when only Japanese is registered");
        h.assertTrue(AtosLibrary.station(server, List.of(station, english), p, "奥多摩").en()
            .equals(name), "Explicit station readings take precedence even if the same audio is reused");
        var trip = Info.resolve(server, List.of(), "", "", "品川", "", "", "普通", 11, "12:05", 0, p);
        var sequence = AtosScript.compose("next", p, trip);
        var dep = Part.file(AtosLibrary.clip("em_departure_from").id());
        int first = sequence.indexOf(dep);
        h.assertTrue(first > 0 && sequence.subList(first, first + 11).equals(List.of(
            dep, Part.pause(96), Part.file(AtosLibrary.clip("em_number_9").id()), Part.pause(80),
            Part.file(AtosLibrary.clip("em_will_be").id()), Part.pause(141),
            Part.file(AtosLibrary.clip("em_clock_h12").id()), Part.pause(117),
            Part.file(AtosLibrary.clip("em_clock_m05").id()), Part.pause(104),
            Part.file(AtosLibrary.clip("em_clock_pm").id()))), "Twelve oh five P.M., with measured gaps");

        var cars = Part.file(AtosLibrary.clip("m_cars_11").id());
        h.assertTrue(sequence.getLast().equals(cars)
            && java.util.Collections.frequency(sequence, cars) == 1, "Single Japanese count after forecast");
        var shortCall = new Profile(3, "male", true, AtosScript.Greeting.AUTO, true, true, true, 80, 36);
        var shortParts = AtosScript.compose("approach", shortCall, trip);
        h.assertTrue(shortParts.indexOf(cars) > 0 && shortParts.indexOf(cars)
            < shortParts.indexOf(Part.file(AtosLibrary.clip("east_local").id())), "Count before short English");

        var attention = Part.file(AtosLibrary.clip("em_alert").id());
        h.assertTrue(AtosLibrary.clip("em_attention").id().equals(attention.audio()), "Standalone reuses passing intro");
        for (var mode : AtosScript.MODES) {
            for (int track=0; track<=AtosScript.LAST_TRACK; track++) {
                var voice=new Profile(track,mode);
                var plan=AtosScript.compose("pass",voice,trip);
                var ja=AtosLibrary.clip(voice.prefix()+"pass");
                var en=AtosLibrary.clip(voice.english()+"pass");
                int warning=plan.indexOf(Part.file(AtosLibrary.clip(voice.prefix()+"warning").id()));
                int sentence=plan.indexOf(Part.file(en.id()));
                int jp=plan.indexOf(Part.file(ja.id()));
                h.assertTrue(ja.seconds()>1.75 && en.seconds()>2 && jp>0 && jp<warning && warning<sentence,
                    "Through train: use both corrected takes, in order, for "+mode+" track "+track);
                h.assertTrue(plan.get(sentence+1).equals(Part.pause(voice.male()?85:117))
                    && plan.get(sentence+2).equals(Part.file(AtosLibrary.clip(voice.english()+"number_"+track).id()))
                    && plan.getLast().equals(Part.file(AtosLibrary.clip(voice.english()+"stand").id())),
                    "Keep the platform number and full safety warning after the English stem");
            }
        }
        for (var mode : List.of("male", "male_gate")) {
            for (var cue : List.of("approach", "pass", "attention", "empty", "test", "terminate", "special", "charter")) {
                var plan = AtosScript.compose(cue, new Profile(1, mode), trip);
                h.assertTrue(java.util.Collections.frequency(plan, attention) == 1, "One common male call in " + cue);
            }
        }
        for (var order : AtosScript.CarOrder.values()) {
            var setting = new Profile(1, "male", true, AtosScript.Greeting.AUTO, false, true, true, 90, 36, order);
            var saved = new AtosSettings();
            saved.stations.put("台場", setting);
            var registry = h.getLevel().registryAccess();
            var tag = saved.save(new net.minecraft.nbt.CompoundTag(), registry);
            var loaded = AtosSettings.load(tag, registry).stations.get("台場");
            h.assertTrue(setting.equals(loaded) && AtosTimetable.at(loaded, 8).carOrder() == order, "Preserve car order");
            var parts = AtosScript.compose("approach", loaded, trip);
            int at = parts.indexOf(cars);
            h.assertTrue(switch (order) {
                case OFF -> at < 0;
                case BEFORE -> at > 0 && at < parts.indexOf(attention);
                case AUTO, AFTER -> at == parts.size()-1;
            }, "Position of Japanese car count " + order);
        }
        for (int hour = 0; hour < 24; hour++) for (int m = 0; m < 60; m++) {
            var keys = new ArrayList<String>();
            AtosClock.play(1, hour, m, (gap, k) -> {
                h.assertTrue(gap > 0 && AtosLibrary.clip("em_" + k).seconds() > 0, "Valid fragment and pause");
                keys.add(k);
            });
            h.assertTrue(keys.size() == (m == 0 ? 5 : 6) && keys.getLast().equals(hour < 12 ? "clock_am" : "clock_pm")
                && Integer.parseInt(keys.get(3).substring(7)) == (hour+11)%12+1
                && (m == 0 || Integer.parseInt(keys.get(4).substring(7)) == m), "Valid English time");
        }
        h.succeed();
    }

    // Optional studio export. The preview reuses actual sequence order and pauses from the mod.
    private static void exportPreview() {
        var scripts = new LinkedHashMap<String, Map<String, List<Object>>>();
        var keys = new HashMap<String, String>();
        try (var reader = new java.io.InputStreamReader(AtosGameTests.class.getResourceAsStream(
                "/assets/create_real_trains/sounds/atos/clips.json"), java.nio.charset.StandardCharsets.UTF_8)) {
            for (var key : com.google.gson.JsonParser.parseReader(reader).getAsJsonObject().keySet())
                keys.putIfAbsent(AtosLibrary.clip(key).id(), key);
            for (var mode : AtosScript.MODES) {
                var profile = new Profile(0, mode);
                var plans = new LinkedHashMap<String, List<Object>>();
                java.util.function.Function<String, AtosLibrary.Pair> word = name -> {
                    String ja = "demo_" + profile.prefix() + name;
                    String en = "demo_" + profile.english() + name;
                    keys.put(ja, ja);
                    keys.put(en, en);
                    return new AtosLibrary.Pair(ja, en);
                };
                var info = new Info(word.apply("here"), word.apply("to"), word.apply("via"), word.apply("line"),
                    "rapid", false, 10, 8, 16, 10, "", "");
                for (String cue : AtosScript.PROGRAMS) {
                    var parts = AtosScript.compose(cue, profile, info);
                    var plan = parts.stream().<Object>map(p -> p.type() == Part.Type.PAUSE ? p.value()
                        : java.util.Objects.requireNonNull(keys.get(p.audio()))).toList();
                    plans.put(cue, plan);
                }
                var tamachi = new Info(word.apply("here"), word.apply("ueno"), word.apply("to"), word.apply("line"),
                    "inner", true, 11, -1, -1, 0, "", "");
                plans.put("tamachi", AtosScript.compose("approach", profile, tamachi).stream().<Object>map(
                    p -> p.type() == Part.Type.PAUSE ? p.value() : java.util.Objects.requireNonNull(keys.get(p.audio()))).toList());
                scripts.put(mode, plans);
            }
            Files.writeString(Path.of("atos-preview.json"), new com.google.gson.Gson().toJson(scripts));
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    @GameTest(template = "rail_yard")
    public static void platformTriggers(GameTestHelper h) {
        h.assertTrue(AtosPlatform.inboundCue(Phase.FORECAST, 55, "", false, false).equals("next")
            && AtosPlatform.inboundCue(Phase.FORECAST, 21, "", false, false).isEmpty()
            && AtosPlatform.inboundCue(Phase.APPROACH, 21, "", false, false).equals("approach")
            && AtosPlatform.inboundCue(Phase.APPROACH, 7, "", false, false).equals("short")
            && AtosPlatform.inboundCue(Phase.APPROACH, 20, "回送", false, false).equals("empty")
            && AtosPlatform.inboundCue(Phase.APPROACH, 20, "", true, false).equals("terminate")
            && AtosPlatform.inboundCue(Phase.APPROACH, 20, "", false, true).isEmpty(), "Spacing and trip type");
        var server = h.getLevel().getServer();
        var profile = new Profile(0, "male_gate");
        var info = Info.resolve(server, List.of(), "", "", "", "", "", "", 0, "", 0);
        String station = "新港 0";
        var plan = AtosPlatform.Plan.make(station, profile, info);
        var rules = plan.rules();
        h.assertTrue(rules.size() == 5 && AtosPlatform.Plan.make(station, profile, info).equals(plan), "Idempotent setup");
        h.assertTrue(rules.stream().map(BroadcastRule::id).distinct().count() == 5
            && rules.getLast().id().equals(AtosPlatform.channel(station, profile)), "All five station events");
        for (var rule : rules) {
            var loaded = BroadcastRule.load(rule.save());
            h.assertTrue(loaded.station().isEmpty() && AtosPlatform.legacyPreset(loaded, station).profile().equals(profile),
                "Recover pre-0.1.55 station from the old deterministic ID");
            if (rule.kind().onTheWay()) {
                var live = AtosPlatform.singlePlay(rule, rule.parts());
                var resolved = Script.resolve(live.parts(), Var.Values.NONE, Map.of(), id -> 1f, s -> Optional.empty());
                h.assertTrue(live.loopingMelody(resolved.parts()).equals(resolved.parts()), "Never loop the last sentence");
            }
            for (var part : loaded.parts()) if (!part.audio().isBlank())
                h.assertTrue(AudioStore.file(server, part.audio()).isPresent(), "Playable catalog file");
        }
        var config = new AtosSettings();
        config.stations.put(station, profile);
        var registry = server.registryAccess();
        var nbt = config.save(new net.minecraft.nbt.CompoundTag(), registry);
        h.assertTrue(AtosSettings.load(nbt, registry).stations.equals(config.stations), "Per-station settings survive a restart");
        h.assertTrue(AtosTimetable.at(profile, 4).greeting() == AtosScript.Greeting.MORNING
            && AtosTimetable.at(profile, 9).greeting() == AtosScript.Greeting.MORNING
            && AtosTimetable.at(profile, 10).greeting() == AtosScript.Greeting.STANDARD
            && AtosTimetable.at(profile, 3).greeting() == AtosScript.Greeting.STANDARD, "Greeting boundary");
        for (String mode : AtosScript.MODES) for (int n = 0; n <= 23; n++) {
            var p = new Profile(n, mode);
            var door = AtosScript.compose("doors", p, info);
            h.assertTrue(door.size() == 5 && door.getFirst().audio().equals(AtosLibrary.clip(p.prefix() + "track_" + n).id())
                && door.getLast().audio().equals(AtosLibrary.clip(p.prefix() + "caution").id()), "Japanese closing warning");
            for (String cue : List.of("east_local", "east_rapid")) {
                var parts = AtosScript.compose(cue, p, info);
                h.assertTrue(parts.size() == 5 && parts.get(2).audio().equals(AtosLibrary.clip("east_n" + n).id())
                    && AtosPlatform.seconds(server, parts) > 6, "Short arrival on track " + n);
            }
        }
        var extra = AtosCommands.script(server, station, profile, AtosCommands.options(
            "to=甲府|second=河口湖|name=かいじ|no=1|time=08:30|stops=新宿,渋谷,品川,東京,上野,池袋"));
        var stops = AtosScript.compose("stops", profile, extra).stream().filter(p -> p.type() == Part.Type.FILE)
            .map(Part::audio).toList();
        var order = List.of("m_stop_list", "m_jy17", "m_jy20", "m_jy25", "m_jy01", "m_jy05", "m_jy13", "m_stops",
            "em_stops", "em_jy17", "em_jy20", "em_jy25", "em_jy01", "em_jy05", "em_and", "em_jy13");
        h.assertTrue(stops.equals(order.stream().map(k -> AtosLibrary.clip(k).id()).toList()),
            "Six ordered stops and one final conjunction in English");
        var longList = AtosCommands.script(server, station, profile, AtosCommands.options(
            "stops=東京,神田,秋葉原,御徒町,上野,鶯谷,日暮里,西日暮里,田端,駒込,巣鴨,大塚,池袋,目白"));
        var longParts = AtosScript.compose("stops", profile, longList);
        h.assertTrue(longParts.size() == 62 && AtosPlatform.seconds(server, longParts) < 60, "Full 14-stop sequence");
        var compact = new Profile(23, "male_gate", false, AtosScript.Greeting.AUTO, true, true, false, 80, 40);
        var departure = AtosScript.compose("depart", compact, info);
        for (var mode:List.of(compact,profile)) {
            var preset=new AtosPlatform.Preset(station,mode,AtosPlatform.Phase.DEPARTURE);
            var rule=preset.make(info);
            var voice=rule.afterMelody().parts();
            var normal=AtosScript.compose("depart",mode,info);
            var spoken=normal.subList(mode.melody()?1:0,normal.size());
            h.assertTrue(voice.subList(mode.melody()?0:1,voice.size()-1).equals(spoken)
                    && voice.getLast().equals(Part.pause(800)),
                "Every spoken word survives late departure, followed by the door margin");
        }
        h.assertTrue(departure.getLast().audio().equals(AtosLibrary.clip("en_closing_doors").id())
            && departure.getFirst().audio().equals(AtosLibrary.clip("m_track_23").id()), "No melody, English closing warning");
        var japanese = new Profile(23, "male_gate", true, AtosScript.Greeting.AUTO, false, false, true, 90, 32);
        h.assertTrue(AtosScript.compose("depart", japanese, info).getLast().audio().equals(AtosLibrary.clip("m_caution").id()),
            "Japanese only remains selectable");
        var rapid = AtosCommands.script(server, station, compact, Map.of("kind", "rapid", "to", "東京"));
        var approach = AtosScript.compose("approach", compact, rapid);
        h.assertTrue(approach.getLast().audio().equals(AtosLibrary.clip("east_stand").id())
            && approach.contains(Part.file(AtosLibrary.clip("east_n23").id()))
            && approach.contains(Part.file(AtosLibrary.clip("m_jy01").id())), "Japanese destination and short VC arrival");
        var plain = AtosScript.compose("next", compact, rapid);
        h.assertTrue(plain.getFirst().audio().equals(AtosLibrary.clip("m_next_train").id())
            && !plain.contains(Part.file(AtosLibrary.clip("m_of_23").id())), "Next train without platform");
        var net = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            var req = new AtosConsole.Request(AtosConsole.Action.SAVE, station, compact, "doors", "");
            AtosConsole.Request.CODEC.encode(net, req);
            h.assertTrue(AtosConsole.Request.CODEC.decode(net).equals(req), "Console request round trip");
            var screen = new AtosConsole.Open(List.of(new AtosConsole.Station("甲", null), new AtosConsole.Station(station, compact)));
            AtosConsole.Open.CODEC.encode(net, screen);
            h.assertTrue(AtosConsole.Open.CODEC.decode(net).equals(screen), "Console station list round trip");
        } finally {
            net.release();
        }
        var named = AtosScript.compose("morning_next", profile, extra);
        h.assertTrue(named.contains(Part.file(AtosLibrary.clip("m_go_1").id()))
            && named.contains(Part.file(AtosLibrary.clip("m_morning").id()))
            && named.contains(Part.file(AtosLibrary.clip("m_junction").id())), "Named train, number and paired destinations");
        h.assertTrue(AtosDetails.live(server, profile, info, "特急", "あずさ１２号").details().number() == 12,
            "Read train title and number from the active train");
        h.succeed();
    }

    @GameTest(template = "rail_yard", batch = "atos_speaker")
    public static void platformSpeaker(GameTestHelper h) {
        var station = EdgePointType.STATION.create();
        station.setId(UUID.randomUUID());
        station.name = "CRT-ATOS-Test";
        station.blockEntityPos = h.absolutePos(new BlockPos(1, 2, 1));
        station.blockEntityDimension = h.getLevel().dimension();
        var id = UUID.randomUUID();
        // Only the station index is simulated. Use a real CTCS block entity and playback path.
        var graph = new TrackGraph(id) {
            @Override @SuppressWarnings("unchecked")
            public <T extends TrackEdgePoint> T getPoint(EdgePointType<T> type, UUID key) {
                return type == EdgePointType.STATION && station.id.equals(key) ? (T)station : super.getPoint(type, key);
            }
            @Override @SuppressWarnings("unchecked")
            public <T extends TrackEdgePoint> Collection<T> getPoints(EdgePointType<T> type) {
                return type == EdgePointType.STATION ? (Collection<T>) List.of(station) : super.getPoints(type);
            }
        };
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create_train_controlling_systems:platform_speaker"));
        h.setBlock(new BlockPos(2, 2, 1), block);
        h.runAfterDelay(2, () -> {
            h.assertTrue(PlatformSpeakerBlock.loaded(h.getLevel()).contains(h.absolutePos(new BlockPos(2, 2, 1))),
                "CTCS speaker did not finish loading");
            checkSpeaker(h, station, id, graph);
        });
    }

    private static void checkSpeaker(GameTestHelper h,
            com.simibubi.create.content.trains.station.GlobalStation station, UUID id, TrackGraph graph) {
        var server = h.getLevel().getServer();
        var before = List.copyOf(BroadcastRules.snapshot());
        var words = List.copyOf(BroadcastRules.wordSnapshot());
        Create.RAILWAYS.trackNetworks.put(id, graph);
        try {
            var info = Info.resolve(server, words, station.name, station.name, "", "", "", "", 0, "", 0);
            h.assertTrue(AtosPlatform.configure(server, station.name, new Profile(23, "female"), info) == 5,
                "Install five station phases");
            var bogey = new com.simibubi.create.content.trains.entity.CarriageBogey(com.simibubi.create.AllBlocks.SMALL_BOGEY.get(),
                false, new net.minecraft.nbt.CompoundTag());
            var car = new com.simibubi.create.content.trains.entity.Carriage(bogey, null, 0);
            var train = new com.simibubi.create.content.trains.entity.Train(UUID.randomUUID(), UUID.randomUUID(), graph,
                List.of(car), List.of(), true, 0);
            train.navigation.destination = station;
            train.navigation.distanceToDestination = 600;
            train.speed = 1;
            var fallback = List.<BroadcastRule>of();
            var initial = AtosPlatform.approaching(fallback, station, train, server);
            h.assertTrue(initial.size() == 1 && initial.getFirst().value() == 36,
                "30 s to the platform selects only the approach");
            train.speed = .45;
            h.assertTrue(AtosPlatform.approaching(fallback,station,train,server).isEmpty(),
                "Slowing down must not trigger a forecast after the approach");
            train.navigation.destination = null;
            AtosPlatform.updateTrip(train);
            train.navigation.destination = station;
            h.assertTrue(AtosPlatform.approaching(fallback,station,train,server).getFirst().value() == 72,
                "A new trip can forecast the same platform");
            h.assertTrue(AtosPlatform.travelSeconds(600,.45,1) < 36 &&
                AtosPlatform.travelSeconds(600,-.45,-1) == AtosPlatform.travelSeconds(600,.45,1),
                "Acceleration can consume the whole forecast window in either direction");
            train.speed = 1;
            AtosPlatform.reserve(station,server,8);
            h.assertTrue(AtosPlatform.approaching(fallback,station,train,server).isEmpty(),
                "Wait for the playing forecast before CTCS consumes the approach");
            AtosPlatform.reserve(station,server,0);
            var sample = TrainBroadcasts.class.getDeclaredMethod("sample", net.minecraft.server.MinecraftServer.class,
                long.class, com.simibubi.create.content.trains.entity.Train.class);
            sample.setAccessible(true);
            sample.invoke(null, server, 100L, train);
            sample.invoke(null, server, 120L, train);
            h.assertTrue(AtosPlatform.busy(station, server), "A real CTCS sample schedules the approach at 30s");
            train.navigation.destination = null;
            train.currentStation = station.id;
            train.speed = 0;
            sample.invoke(null, server, 140L, train);
            h.assertTrue(TrainBroadcasts.departureTicks(train) > 100, "Arrival and closing doors hold the train");
            var duration=TrainBroadcasts.class.getDeclaredMethod("fullDeparture",train.getClass());
            var late=TrainBroadcasts.class.getDeclaredMethod("held",int.class,int.class,long.class);
            duration.setAccessible(true);
            late.setAccessible(true);
            int[] hold=(int[])duration.invoke(null,train);
            var spoken=AtosPlatform.at(fallback,station).getLast().afterMelody().parts();
            double required=AtosPlatform.seconds(server,spoken)*20;
            int shortest=(int)late.invoke(null,hold[0],hold[1],12_000L);
            h.assertTrue(hold[1]+.01>=required && shortest>=hold[1] && required>80,
                "Late CTCS departure must hold doors for the entire JA/EN tail: "+shortest+" / "+hold[1]+" / "+required);
            AtosPlatform.reserve(station, server, 0);
            var source = server.createCommandSourceStack().withLevel(h.getLevel())
                .withPosition(net.minecraft.world.phys.Vec3.atCenterOf(station.blockEntityPos)).withSuppressedOutput();
            var commands = server.getCommands().getDispatcher();
            h.assertTrue(commands.execute("atos set 0 male_gate", source) == 5 &&
                AtosPlatform.profile(station.name).track() == 0, "Select nearest station via command");
            h.assertTrue(commands.execute("atos play next 23 female time=23:59|kind=rapid|cars=17", source) == 1,
                "Play with track override and timetable");
            h.assertTrue(commands.execute("atos play close", source) == 0, "Block manual overlap");
            h.assertTrue(commands.execute("atos play stop_button", source) == 1, "Urgent announcement priority");
            h.assertTrue(commands.execute("atos set 23 female CRT-ATOS-Test", source) == 5,
                "Persist named station via command");
            var other = EdgePointType.STATION.create();
            other.name = "Unconfigured";
            h.assertTrue(AtosPlatform.at(before, other) == before && BroadcastRules.snapshot().equals(before),
                "Keep CTCS global rules intact");
            var scheduled = AtosPlatform.at(before, station);
            h.assertTrue(scheduled.size() == 5, "ATOS only on the configured platform");
            for (var rule : scheduled) {
                double seconds = net.createtraincontrol.announce.TrainBroadcasts.playPlatform(server, station,
                    new String[]{"", "", ""}, rule);
                h.assertTrue(seconds > 1 && seconds < 45, "Platform speaker duration " + seconds + " for " + rule.kind());
            }
            h.assertTrue(commands.execute("atos off", source) == 1 && AtosPlatform.profile(station.name) == null,
                "Remove only the chosen preset");
        } catch (ReflectiveOperationException | com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new AssertionError(e);
        } finally {
            AtosPlatform.configure(server, station.name, null, null);
            Create.RAILWAYS.trackNetworks.remove(id);
            net.createtraincontrol.announce.TrainBroadcasts.rebuildSpeakers(server);
            BroadcastRules.get(server).replace(before, words);
            TrainBroadcasts.rulesChanged(server);
        }
        h.succeed();
    }
}
