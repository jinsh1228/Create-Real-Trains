package net.createrealtrain.integration;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.createrealtrain.integration.E235PaLibrary.Program;
import net.createrealtrain.integration.E235PaLibrary.Step;
import net.createtraincontrol.announce.BroadcastRules;
import net.createtraincontrol.announce.Var;
import net.createtraincontrol.announce.Word;
import net.createtraincontrol.announce.audio.AudioClip;
import net.createtraincontrol.announce.audio.AudioStore;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.event.server.ServerStartingEvent;

/** Independent E5 takes. Only the timing and audio transport are shared with the commuter library. */
final class E5PaLibrary {
    private static final String ROOT = "/assets/create_real_trains/sounds/";
    static final Map<String, AudioClip> clips = new LinkedHashMap<>();
    static final Map<String, Program> programs = new LinkedHashMap<>();
    private static final Map<String, String> stations = new HashMap<>();
    private static final Set<String> SLOTS = Set.of("@ja_A", "@ja_B", "@ja_line", "@en_A", "@en_B", "@en_line");

    private E5PaLibrary() {}

    private static JsonObject json(String file) throws IOException {
        var input = E5PaLibrary.class.getResourceAsStream(ROOT + "e5_pa/" + file + ".json");
        if (input == null) throw new IOException("Missing E5 " + file);
        try (var reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    static void starting(ServerStartingEvent event) {
        clips.clear();
        programs.clear();
        stations.clear();
        var server = event.getServer();
        try {
            var batch = new AudioStore.ImportBatch(server);
            for (var row : json("library").entrySet()) {
                String id = row.getKey();
                String file = switch (id) {
                    case "door_opening", "door_closing" -> "e5/" + id + "_pa.ogg";
                    default -> "e5_pa/" + id + ".ogg";
                };
                try (var input = E5PaLibrary.class.getResourceAsStream(ROOT + file)) {
                    if (input == null) throw new IOException("Missing " + file);
                    byte[] bytes = input.readAllBytes();
                    var clip = AudioStore.find(server, AudioStore.sha256(bytes)).orElse(null);
                    String title = row.getValue().getAsString();
                    if (clip == null) clip = batch.put("E5 " + id + " " + title + ".ogg", bytes);
                    clips.put(id, clip);
                    programs.put(id, new Program(title, List.of(new Step(id, 0))));
                }
            }
            for (var row : json("stations").entrySet()) {
                String id = row.getKey();
                if (!clips.containsKey("ja_" + id) || !clips.containsKey("en_" + id)) throw new IOException(id);
                stations.put(id, id);
                for (var alias : row.getValue().getAsJsonArray())
                    stations.put(Var.normalize(alias.getAsString()), id);
            }
            for (var row : json("programs").entrySet()) {
                var fields = row.getValue().getAsJsonObject();
                var steps = new ArrayList<Step>();
                for (var entry : fields.getAsJsonArray("steps")) {
                    var pair = entry.getAsJsonArray();
                    String id = pair.get(0).getAsString();
                    if (!clips.containsKey(id) && !SLOTS.contains(id)) throw new IOException(id);
                    steps.add(new Step(id, pair.get(1).getAsInt()));
                }
                programs.put(row.getKey(), new Program(fields.get("title").getAsString(), List.copyOf(steps)));
            }
            LogUtils.getLogger().info("E5 onboard PA ready: {} clips, {} programs", clips.size(), programs.size() - clips.size());
        } catch (IOException | RuntimeException e) {
            clips.clear();
            programs.clear();
            stations.clear();
            LogUtils.getLogger().error("Cannot install E5 onboard announcements", e);
        }
    }

    static String stationId(String name) {
        return stations.getOrDefault(Var.normalize(name), "");
    }

    private static void put(Map<String, String> result, String slot, String ja, String en) {
        if (!ja.isBlank()) result.put("@ja_" + slot, ja);
        if (!en.isBlank()) result.put("@en_" + slot, en);
    }

    private static void fill(MinecraftServer server, List<Word> words, Map<String, String> result, String slot, String value) {
        if (value.isBlank()) return;
        boolean line = slot.equals("line");
        var name = line ? null : StationVoices.station(server, value);
        var keys = AtosLibrary.aliases(name, value);
        var type = line ? Var.LINE : Var.STATION;
        String ja = AtosLibrary.recording(server, words, type, "", keys);
        String en = AtosLibrary.recording(server, words, type, "en:", keys);
        for (String key : keys) {
            String id = line ? switch (Var.normalize(key)) {
                case "星見線", "hoshimi line" -> "local_line";
                default -> "";
            } : stationId(key);
            if (id.isBlank()) continue;
            if (ja.isBlank()) ja = clips.get("ja_" + id).id();
            if (en.isBlank()) en = clips.get("en_" + id).id();
            break;
        }
        if (name != null) {
            if (ja.isBlank()) ja = StationVoices.audio(name, StationVoices.Voice.CAB);
            if (en.isBlank()) en = AtosLibrary.cabEnglish(name);
        }
        put(result, slot, ja, en);
        if (!line && (ja.isBlank() || en.isBlank())) YamanotePa.fill(server, result, value, slot);
    }

    static E235PaLibrary.Sequence resolve(MinecraftServer server, Program script, String a, String b, String line) {
        var slots = new HashMap<String, String>();
        var words = BroadcastRules.wordSnapshot();
        for (var step : script.steps()) {
            String key = step.key();
            if (!key.startsWith("@") || slots.containsKey(key)) continue;
            String slot = key.substring(4);
            fill(server, words, slots, slot, switch (slot) {
                case "A" -> a;
                case "B" -> b;
                default -> line;
            });
        }
        var cache = new HashMap<String, AudioClip>();
        return E235PaLibrary.compose(script, slots,
            id -> cache.computeIfAbsent(id, k -> AudioStore.find(server, k).orElse(null)), clips);
    }

    static String routeWord(String line) {
        if (line.contains("北海道新幹線")) return "ja_hokkaido";
        if (line.contains("東北新幹線")) return "ja_line";
        return "ja_line_default";
    }

    /** Insert the door side into its own language block. Unknown/both never guesses a side. */
    static Program approach(String id, String side, String line) {
        var script = programs.get(id);
        boolean exit = side.equals("left") || side.equals("right");
        var steps = new ArrayList<Step>();
        for (var step : script.steps()) {
            if (exit && step.key().equals("en_ladies")) steps.add(new Step("ja_exit_" + side, 855));
            if (id.equals("terminal") && step.key().equals("ja_line"))
                step = new Step(routeWord(line), step.gapMs());
            steps.add(step);
        }
        if (exit) steps.add(new Step("en_exit_" + side, 715));
        return new Program(script.title(), steps);
    }
}
