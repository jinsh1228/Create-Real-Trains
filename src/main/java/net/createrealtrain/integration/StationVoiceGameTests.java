package net.createrealtrain.integration;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.signal.TrackEdgePoint;
import net.createrealtrain.integration.StationVoices.Name;
import net.createrealtrain.integration.StationVoices.Voice;
import net.createtraincontrol.announce.Part;
import net.createtraincontrol.announce.Var;
import net.createtraincontrol.announce.Word;
import net.createtraincontrol.announce.audio.AudioStore;
import net.createtraincontrol.lcd.train.StationNames;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class StationVoiceGameTests {
    private static final StationNames.Spellings EXAMPLE =
        new StationNames.Spellings("臨海中央", "りんかいちゅうおう", "Rinkai Chuo");

    @GameTest(template = "rail_yard")
    public static void stationNames(GameTestHelper h) {
        var names = new StationNames();
        names.set("MX01", EXAMPLE);
        names.set("MX02", EXAMPLE);
        var a = Name.of(names, "MX01");
        var b = Name.of(names, "MX02");
        var index = new StationVoices();
        index.index(List.of(a,b));
        h.assertTrue(index.lookup("臨海中央").equals(a) && index.lookup("mx02").equals(b), "Share stop across platforms");
        h.assertTrue(a.request(Voice.CAB).text().equals(EXAMPLE.kana())
            && a.request(Voice.MALE_EN).text().equals(EXAMPLE.en()), "Station phonetics");
        for (var v : Voice.values()) h.assertTrue(a.request(v).key().equals(b.request(v).key()), "Same audio for both stops");
        var changed = new Name("MX02", a.ja(), "りんかいなかおう", a.en());
        index.index(List.of(a,changed));
        h.assertTrue(index.lookup("臨海中央")==null && index.lookup("MX02").equals(changed),
            "Do not guess between different readings");
        for (var v : Voice.values()) h.assertTrue(a.request(v).key().equals(changed.request(v).key())==v.english,
            "Changing kana invalidates only the Japanese takes");
        h.assertTrue(!a.request(Voice.CAB).key().equals(a.request(Voice.FEMALE).key()), "Cab has its own Japanese voice");
        var kanaOnly = new StationNames.Spellings("青凪", "あおなぎ", "");
        names.set("MX03", kanaOnly);
        h.assertTrue(Name.of(names,"MX03").en().equals("あおなぎ"), "Reading when English is absent");
        h.succeed();
    }

    // Opt in on the studio machine. Routine GameTests never depend on a running TTS service.
    @GameTest(template = "rail_yard", batch = "crt_voice_studio", timeoutTicks = 3600)
    public static void studioVoices(GameTestHelper h) {
        if (!"1".equals(System.getenv("CRT_STATION_QA"))) {
            h.succeed();
            return;
        }
        var server = h.getLevel().getServer();
        var spelling = StationNames.get(server);
        var station = EdgePointType.STATION.create();
        station.setId(UUID.randomUUID());
        station.name = "CRT_NAME_TEST";
        station.blockEntityPos = h.absolutePos(new net.minecraft.core.BlockPos(1,2,1));
        station.blockEntityDimension = h.getLevel().dimension();
        UUID id = UUID.randomUUID();
        var graph = new TrackGraph(id) {
            @Override @SuppressWarnings("unchecked")
            public <T extends TrackEdgePoint> Collection<T> getPoints(EdgePointType<T> type) {
                return type == EdgePointType.STATION ? (Collection<T>)List.of(station) : super.getPoints(type);
            }
        };
        var old = spelling.of(station.name);
        spelling.set(station.name,EXAMPLE);
        Create.RAILWAYS.trackNetworks.put(id,graph);
        String status = StationVoices.status(true);
        if ("1".equals(System.getenv("CRT_STATION_OFFLINE_QA")))
            h.assertTrue(status.contains("合成停止中") && status.contains("5/5"), "Recover all five words offline");
        h.succeedWhen(() -> {
            var name = StationVoices.station(server,station.name);
            h.assertTrue(name != null && Arrays.stream(Voice.values()).allMatch(v -> !StationVoices.audio(name,v).isEmpty()),
                "Waiting for voice generation");
            try {
                verify(h, server, name);
            } finally {
                spelling.set(station.name,old);
                Create.RAILWAYS.trackNetworks.remove(id);
                StationVoices.status(false);
            }
        });
    }

    private static void verify(GameTestHelper h, MinecraftServer server, Name name) {
        String ja = StationVoices.audio(name, Voice.CAB);
        String en = StationVoices.audio(name, Voice.FEMALE_EN);
        String male = StationVoices.audio(name, Voice.MALE);
        String maleEn = StationVoices.audio(name, Voice.MALE_EN);
        String female = StationVoices.audio(name, Voice.FEMALE);
        h.assertTrue(Set.of(ja,en,male,maleEn,female).size()==5,"Five separate studio roles");
        var p = new AtosScript.Profile(9,"male");
        var speech = AtosCommands.script(server,name.station(),p,
            Map.of("to",name.ja(),"time","12:05","kind","普通","cars","11"));
        var next = AtosScript.compose("next",p,speech);
        var approach = AtosScript.compose("approach",p,speech);
        for (var list : List.of(approach,next)) h.assertTrue(list.contains(Part.file(male)) &&
            list.contains(Part.file(maleEn)) && AtosPlatform.seconds(server,list)>6,"Spoken destination in both languages");
        var f = new AtosScript.Profile(1,"female_gate");
        h.assertTrue(AtosLibrary.station(server,List.of(),f,name.station()).equals(new AtosLibrary.Pair(female,en)),
            "Station by raw Create name");
        String[] slots = {name.ja(),name.station(),"","",""};
        var cab = E235PaLibrary.resolve(server,E235PaLibrary.programs.get("next_left"),slots).parts();
        var pair = AtosConsole.namePreview(server, name.station(), p);
        h.assertTrue(pair.size() == 7 && pair.get(0).equals(male) && pair.get(2).equals(maleEn)
            && pair.get(4).equals(ja) && pair.get(6).equals(en), "Name preview for platform then cabin");
        h.assertTrue(cab.contains(Part.file(en)) && cab.contains(Part.file(ja)),"Onboard name in both languages");
        var manual = List.of(new Word(Var.STATION,"en:"+name.ja(),maleEn),new Word(Var.STATION,"2:"+name.ja(),male));
        var custom = E235PaLibrary.onboardSlots(server,manual,slots);
        h.assertTrue(custom.get("@ja_A").equals(ja) && custom.get("@ja_A2").equals(male)
            && custom.get("@en_A").equals(maleEn) && custom.get("@en_B").equals(maleEn),"Manual overrides");
        h.assertTrue(AtosLibrary.station(server,manual,f,name.station()).en().equals(maleEn),"Platform override");
        StationVoices.status(true);
        h.assertTrue(StationVoices.audio(name,Voice.CAB).equals(ja), "Local audio recovered without new synthesis");
        try {
            Map<String,List<Object>> preview = new LinkedHashMap<>();
            for (var entry : Map.of("platform",next,"approach",approach,"onboard",cab).entrySet()) {
                List<Object> row = new ArrayList<>();
                for (var part : entry.getValue()) {
                    if (part.audio().isBlank()) row.add(part.value());
                    else row.add(AudioStore.file(server,part.audio()).orElseThrow().toAbsolutePath().toString());
                }
                preview.put(entry.getKey(),row);
            }
            Files.writeString(Path.of("station-voice-qa.json"),new com.google.gson.Gson().toJson(preview));
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }
}
