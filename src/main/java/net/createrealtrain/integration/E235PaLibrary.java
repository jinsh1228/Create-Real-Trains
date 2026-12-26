package net.createrealtrain.integration;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.createtraincontrol.announce.BroadcastRules;
import net.createtraincontrol.announce.Part;
import net.createtraincontrol.announce.Var;
import net.createtraincontrol.announce.Word;
import net.createtraincontrol.announce.audio.AudioClip;
import net.createtraincontrol.announce.audio.AudioStore;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.event.server.ServerStartingEvent;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The reviewed studio edit list. Never bake station names or empty slots into the clips. */
final class E235PaLibrary {
    private static final String ROOT="/assets/create_real_trains/sounds/e235_pa/";
    record Step(String key,int gapMs) {}
    record Program(String title,List<Step> steps) {}
    record Sequence(List<Part> parts, int ticks) {}
    static final Map<String,Program> programs=new LinkedHashMap<>();
    static final Map<String,AudioClip> clips=new LinkedHashMap<>();

    private E235PaLibrary() {}

    private static InputStream resource(String path) throws IOException {
        var in=E235PaLibrary.class.getResourceAsStream(ROOT+path);
        if (in==null) throw new IOException("Missing "+path);
        return in;
    }

    static void starting(ServerStartingEvent event) {
        try {
            install(event.getServer());
        } catch (IOException | RuntimeException e) {
            programs.clear();
            clips.clear();
            LogUtils.getLogger().error("Cannot install E235 onboard announcements in CTCS",e);
        }
    }

    static void install(MinecraftServer server) throws IOException {
        clips.clear();
        programs.clear();
        try (var in=new InputStreamReader(resource("library.json"),StandardCharsets.UTF_8)) {
            var data=JsonParser.parseReader(in).getAsJsonObject();
            var batch = new AudioStore.ImportBatch(server);
            int added=0;
            for (var row:data.getAsJsonObject("clips").entrySet()) {
                String id=row.getKey();
                byte[] bytes;
                try (var sound=resource(id+".ogg")) { bytes=sound.readAllBytes(); }
                var clip=AudioStore.find(server,AudioStore.sha256(bytes)).orElse(null);
                if (clip==null) {
                    clip=batch.put("E235 "+id+" "+row.getValue().getAsString()+".ogg",bytes);
                    added++;
                }
                clips.put(id,clip);
            }
            for (var row:data.getAsJsonObject("programs").entrySet()) {
                var program=row.getValue().getAsJsonObject();
                var steps=new ArrayList<Step>();
                for (var entry:program.getAsJsonArray("steps")) {
                    var pair=entry.getAsJsonArray();
                    var step=new Step(pair.get(0).getAsString(),pair.get(1).getAsInt());
                    if (!step.key.startsWith("@") && !clips.containsKey(step.key)) throw new IOException(step.key);
                    steps.add(step);
                }
                programs.put(row.getKey(),new Program(program.get("title").getAsString(),List.copyOf(steps)));
            }
            LogUtils.getLogger().info("E235 onboard PA v{}: {} clips, {} programs, {} new CTCS files",
                data.get("version").getAsInt(),clips.size(),programs.size(),added);
        }
    }

    // The CTCS dictionary keeps the same city or line usable on every route. An alternative
    // English take or a second Japanese reading is optional.
    static String word(List<Word> words, Var type, String value) {
        if (value.isBlank()) return "";
        String normalized=Var.normalize(value);
        for (Word w:words) if (w.var()==type && Var.normalize(w.value()).equals(normalized)) return w.audio();
        return "";
    }

    static Map<String,String> slots(List<Word> words,String a,String b,String line,String line2,String number) {
        var result=new LinkedHashMap<String,String>();
        for (var key:List.of("A","B","line","line2")) {
            var type=key.startsWith("line") ? Var.LINE : Var.STATION;
            String name=switch(key) { case "A" -> a; case "B" -> b; case "line" -> line; default -> line2; };
            if (name.isBlank()) continue;
            var ja=word(words,type,name);
            var en=word(words,type,"en:"+name);
            result.put("@ja_"+key,ja);
            result.put("@en_"+key,en.isEmpty()?ja:en);
        }
        String repeat=a.isBlank()?"":word(words,Var.STATION,"2:"+a);
        result.put("@ja_A2",repeat.isEmpty()?result.getOrDefault("@ja_A",""):repeat);
        if (!number.isBlank()) result.put("@en_number",word(words,Var.STATION,"number:"+number));
        return result;
    }

    static Sequence compose(Program program, Map<String,String> slots, java.util.function.Function<String,AudioClip> lookup) {
        return compose(program, slots, lookup, clips);
    }

    static Sequence compose(Program program, Map<String,String> slots, java.util.function.Function<String,AudioClip> lookup,
                            Map<String,AudioClip> recordings) {
        List<Part> parts=new ArrayList<>();
        double seconds=0;
        for (Step step:program.steps) {
            String key=step.key;
            // Skip the station code as a unit when its number has no recording.
            if ((key.equals("en_jy") || key.equals("en_jo") || key.equals("@en_number"))
                    && slots.getOrDefault("@en_number","").isBlank()) continue;
            AudioClip clip;
            if (key.startsWith("@")) {
                var id=slots.getOrDefault(key,"");
                clip=id.isEmpty()?null:lookup.apply(id);
            } else clip=recordings.get(key);
            if (clip==null) throw new IllegalArgumentException("CTCSの単語音声が未登録です　"+key);
            if (!parts.isEmpty() && step.gapMs>0) {
                parts.add(Part.pause(step.gapMs));
                seconds+=step.gapMs/1000.;
            }
            parts.add(Part.file(clip.id()));
            seconds+=clip.seconds();
        }
        if (seconds>60 || parts.size()>64) throw new IllegalArgumentException("放送が長すぎます");
        return new Sequence(List.copyOf(parts),(int)Math.ceil(seconds*20)+6);
    }

    static Map<String,String> onboardSlots(MinecraftServer server, List<Word> words, String[] values) {
        var result=slots(words,values[0],values[1],values[2],values[3],values[4]);
        for (int i=0;i<2;i++) {
            var name=StationVoices.station(server,values[i]);
            if (name==null) continue;
            var keys=AtosLibrary.aliases(name,values[i]);
            String ja=AtosLibrary.recording(server,words,Var.STATION,"",keys);
            String en=AtosLibrary.recording(server,words,Var.STATION,"en:",keys);
            if (en.isEmpty()) en=AtosLibrary.cabEnglish(name);
            if (ja.isEmpty() && !en.isEmpty()) ja=StationVoices.audio(name,StationVoices.Voice.CAB);
            String key=i==0?"A":"B";
            result.put("@ja_"+key,ja);
            result.put("@en_"+key,en.isEmpty()?ja:en);
            if (i==0) {
                String repeat=AtosLibrary.recording(server,words,Var.STATION,"2:",keys);
                result.put("@ja_A2",repeat.isEmpty()?ja:repeat);
            }
        }
        YamanotePa.fill(server,result,values[0],"A");
        YamanotePa.fill(server,result,values[1],"B");
        return result;
    }

    static Sequence resolve(MinecraftServer server,Program program,String[] values) {
        var slots=onboardSlots(server,BroadcastRules.wordSnapshot(),values);
        Map<String,AudioClip> cache=new java.util.HashMap<>();
        return compose(program,slots,id->cache.computeIfAbsent(id,key->AudioStore.find(server,key).orElse(null)));
    }
}
