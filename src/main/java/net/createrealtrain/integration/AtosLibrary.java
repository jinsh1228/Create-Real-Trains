package net.createrealtrain.integration;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Platform sounds have their own catalog. The onboard library has no station-specific parts. */
public final class AtosLibrary {
    private static final String ROOT = "/assets/create_real_trains/sounds/atos/";
    private static Map<String, String> stations = Map.of();
    private static Map<String, String> expresses = Map.of();
    private static Map<String, AudioClip> clips = Map.of();
    private static volatile Map<String, Float> durations = Map.of();

    private AtosLibrary() {}

    private static InputStream resource(String name) throws IOException {
        var in = AtosLibrary.class.getResourceAsStream(ROOT + name);
        if (in == null) throw new IOException("Missing ATOS file " + name);
        return in;
    }

    static void starting(ServerStartingEvent event) {
        AtosPlatform.reset();
        stations = Map.of();
        expresses = Map.of();
        clips = Map.of();
        durations = Map.of();
        var server = event.getServer();
        var loaded = new HashMap<String, AudioClip>();
        var names = new HashMap<String, String>();
        var trains = new HashMap<String, String>();
        try (var in = new InputStreamReader(resource("clips.json"), StandardCharsets.UTF_8)) {
            var batch = new AudioStore.ImportBatch(server);
            int added = 0;
            for (var row : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                String key = row.getKey();
                if (key.startsWith("f_jy") || key.startsWith("f_east_stop_"))
                    names.put(row.getValue().getAsString(), key.substring(2));
                if (key.startsWith("f_express_"))
                    trains.put(row.getValue().getAsString().replace("・", ""), key.substring(2));
                byte[] bytes;
                try (var sound = resource(key + ".ogg")) {
                    bytes = sound.readAllBytes();
                }
                var clip = AudioStore.find(server, AudioStore.sha256(bytes)).orElse(null);
                if (clip == null) {
                    String label = "ATOS " + key + " " + row.getValue().getAsString() + ".ogg";
                    clip = batch.put(label, bytes);
                    added++;
                }
                if (clip.seconds() <= 0) throw new IOException("Empty ATOS clip " + key);
                loaded.put(key, clip);
            }
            clips = Map.copyOf(loaded);
            stations = Map.copyOf(names);
            expresses = Map.copyOf(trains);
            var seconds = new HashMap<String, Float>();
            for (var sound : clips.values()) seconds.put(sound.id(), sound.seconds());
            durations = Map.copyOf(seconds);
            LogUtils.getLogger().info("CRT ATOS platform PA: {} clips, {} new CTCS files", clips.size(), added);
        } catch (IOException | RuntimeException error) {
            LogUtils.getLogger().error("Cannot import CRT platform announcements into CTCS", error);
        }
    }

    static int size() { return clips.size(); }
    public static Float duration(String audio) {
        Float seconds = durations.get(audio);
        return seconds != null ? seconds : StationVoices.duration(audio);
    }

    static AudioClip clip(String key) {
        var clip = clips.get(key);
        if (clip == null) throw new IllegalArgumentException("ホーム放送の音源がありません　" + key);
        return clip;
    }

    record Pair(String ja, String en) {
        boolean present() { return !ja.isEmpty(); }
    }

    static String express(String name) {
        return expresses.getOrDefault(name.replace("・", ""), "");
    }

    // Reviewed platform clips already cover many station names. The cab Japanese voice is separate.
    static boolean builtInVoice(String station, StationVoices.Voice voice) {
        if (voice == StationVoices.Voice.CAB) return false;
        if (voice == StationVoices.Voice.MALE_EN && (station.equals("奥多摩") || station.equals("銚子"))) return true;
        String suffix = stations.get(station);
        return suffix != null && (!voice.english || suffix.startsWith("jy"));
    }

    static String yamanoteCode(String station) {
        String suffix = stations.getOrDefault(station, "");
        if (suffix.startsWith("jy")) return suffix.substring(2);
        if (station.matches("(?i)JY(0[1-9]|[12][0-9]|30)")) return station.substring(2);
        return "";
    }

    static String cabEnglish(StationVoices.Name name) {
        if (builtInVoice(name.ja(), StationVoices.Voice.FEMALE_EN))
            return clip("en_" + stations.get(name.ja())).id();
        return StationVoices.audio(name, StationVoices.Voice.FEMALE_EN);
    }

    // Resolve each language independently. Never overwrite a player's dictionary recording.
    static Pair station(MinecraftServer server, List<Word> words, AtosScript.Profile profile, String... keys) {
        return stationReading(server, words, profile, false, keys);
    }

    static Pair destination(MinecraftServer server, List<Word> words, AtosScript.Profile profile, String... keys) {
        return stationReading(server, words, profile, true, keys);
    }

    private static Pair stationReading(MinecraftServer server, List<Word> words, AtosScript.Profile profile,
                                       boolean destination, String... keys) {
        var name = StationVoices.station(server, keys);
        var aliases = aliases(name, keys);
        String ja = destination ? recording(server, words, Var.DESTINATION, "", aliases) : "";
        String en = destination ? recording(server, words, Var.DESTINATION, "en:", aliases) : "";
        if (ja.isEmpty()) ja = recording(server, words, Var.STATION, "", aliases);
        if (en.isEmpty()) en = recording(server, words, Var.STATION, "en:", aliases);
        for (String key : aliases) {
            String suffix = stations.get(key);
            if (suffix == null && key.matches("(?i)JY(0[1-9]|[12][0-9]|30)"))
                suffix = "jy" + key.substring(2);
            if (suffix != null) {
                if (ja.isEmpty()) ja = clip(profile.prefix() + suffix).id();
                if (en.isEmpty() && suffix.startsWith("jy")) en = clip(profile.english() + suffix).id();
                break;
            }
            if (en.isEmpty() && profile.male() && (key.equals("奥多摩") || key.equals("銚子")))
                en = clip(key.equals("奥多摩") ? "em_okutama" : "em_choshi").id();
        }
        if (en.isEmpty()) en = StationVoices.audio(name, profile.male() ? StationVoices.Voice.MALE_EN : StationVoices.Voice.FEMALE_EN);
        if (ja.isEmpty() && !en.isEmpty())
            ja = StationVoices.audio(name, profile.male() ? StationVoices.Voice.MALE : StationVoices.Voice.FEMALE);
        return new Pair(ja, en.isEmpty() ? ja : en);
    }

    static List<String> aliases(StationVoices.Name name, String... keys) {
        var values = new java.util.LinkedHashSet<>(List.of(keys));
        if (name != null) {
            values.add(name.ja());
            values.add(name.station());
        }
        values.removeIf(String::isBlank);
        return List.copyOf(values);
    }

    static String recording(MinecraftServer server, List<Word> words, Var type, String prefix, List<String> keys) {
        for (String key : keys) {
            String audio = E235PaLibrary.word(words, type, prefix + key);
            if (!audio.isEmpty() && AudioStore.file(server, audio).isPresent()) return audio;
        }
        return "";
    }

    static Pair word(MinecraftServer server, List<Word> words, Var type, String... keys) {
        for (String key : keys) {
            if (key.isBlank()) continue;
            var ja = E235PaLibrary.word(words, type, key);
            if (ja.isEmpty() || AudioStore.file(server, ja).isEmpty()) continue;
            var en = E235PaLibrary.word(words, type, "en:" + key);
            if (en.isEmpty() || AudioStore.file(server, en).isEmpty()) en = ja;
            return new Pair(ja, en);
        }
        return new Pair("", "");
    }
}
