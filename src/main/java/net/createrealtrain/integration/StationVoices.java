package net.createrealtrain.integration;

import com.mojang.logging.LogUtils;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.EdgePointType;
import net.createtraincontrol.announce.Var;
import net.createtraincontrol.announce.audio.AudioClip;
import net.createtraincontrol.announce.audio.AudioStore;
import net.createtraincontrol.lcd.train.StationNames;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** World-local generated station words, separate from the user's CTCS dictionary. */
final class StationVoices extends SavedData {
    enum Voice {
        CAB("cab", "四国めたん", false), FEMALE_EN("femaleEn", "af_sarah", true),
        MALE("male", "玄野武宏", false), MALE_EN("maleEn", "am_echo", true), FEMALE("female", "波音リツ", false);

        final String id, speaker;
        final boolean english;
        Voice(String id, String speaker, boolean english) {
            this.id = id;
            this.speaker = speaker;
            this.english = english;
        }
    }

    record Name(String station, String ja, String reading, String en) {
        static Name of(StationNames names, String key) {
            var label = DestinationNames.station(names, key);
            var kana = names.of(key).kana();
            if (kana.isBlank()) kana = names.of(label.ja()).kana();
            String reading = kana.isBlank() ? label.ja() : kana;
            String en = label.en().isBlank() ? names.of(label.ja()).en() : label.en();
            return new Name(key, label.ja(), reading, en.isBlank() ? reading : en);
        }
        Request request(Voice voice) { return new Request(voice, voice.english ? en : reading); }
    }

    record Request(Voice voice, String text) {
        String key() {
            return AudioStore.sha256((voice.id + "\n" + text).getBytes(StandardCharsets.UTF_8));
        }
    }

    private static volatile StationVoices current;
    private final Map<String,String> stored = new HashMap<>();
    private final Map<Request,String> ready = new HashMap<>();
    private final Map<String,Name> stations = new HashMap<>(), aliases = new HashMap<>();
    private final Map<Request,Integer> retry = new HashMap<>();
    private final LinkedHashSet<Request> required = new LinkedHashSet<>();
    private final Set<Request> missing = new HashSet<>();
    private final Map<String,Float> seconds = new ConcurrentHashMap<>();
    private MinecraftServer server;
    private StationVoiceEngine engine;
    private ExecutorService worker;
    private Request running;
    private String lastFailure = "", priority = "";
    private int nextScan, retryAt;

    static StationVoices load(CompoundTag root, HolderLookup.Provider provider) {
        var state = new StationVoices();
        for (String key : root.getAllKeys()) {
            String id = root.getString(key);
            if (AudioStore.isId(key) && AudioStore.isId(id)) state.stored.put(key, id);
        }
        return state;
    }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider provider) {
        stored.forEach(root::putString);
        return root;
    }

    static void start(ServerStartedEvent event) {
        stop();
        var server = event.getServer();
        current = server.overworld().getDataStorage().computeIfAbsent(
            new Factory<>(StationVoices::new, StationVoices::load), "createrealtrain_station_voices");
        current.server = server;
        current.engine = StationVoiceEngine.configured();
    }

    static void stop() {
        var old = current;
        current = null;
        if (old != null && old.worker != null) old.worker.shutdownNow();
    }

    static Float duration(String id) {
        var s = current;
        return s == null ? null : s.seconds.get(id);
    }

    static void tick(MinecraftServer server) {
        var s = current;
        if (s == null || s.server != server || (s.engine == null && s.stored.isEmpty())) return;
        int tick = server.getTickCount();
        if (tick >= s.nextScan) s.scan();
        if (s.engine != null && s.running == null && tick >= s.retryAt && !s.missing.isEmpty()) {
            for (Request job : s.required) {
                if (s.missing.contains(job) && tick >= s.retry.getOrDefault(job, 0)) {
                    s.generate(job);
                    break;
                }
            }
        }
    }

    private void scan() {
        var names = StationNames.get(server);
        var active = new TreeMap<String,Name>();
        for (var graph : Create.RAILWAYS.trackNetworks.values()) {
            for (var point : graph.getPoints(EdgePointType.STATION)) {
                String key = point.name;
                if (key == null || key.isBlank() || key.length() > StationNames.MAX_LENGTH) continue;
                active.computeIfAbsent(key, k -> Name.of(names, k));
            }
        }
        index(active.values());
        nextScan = server.getTickCount() + 100;
    }

    // A display name shared by platforms is usable only when the two spellings agree.
    void index(Collection<Name> names) {
        stations.clear();
        aliases.clear();
        required.clear();
        Set<String> ambiguous = new HashSet<>();
        for (var name : names) {
            if (name.ja.isBlank() || name.ja.codePoints().noneMatch(Character::isLetterOrDigit)) continue;
            stations.put(Var.normalize(name.station), name);
            String key = Var.normalize(name.ja);
            var first = aliases.putIfAbsent(key, name);
            if (first != null && !(first.reading.equals(name.reading) && first.en.equals(name.en))) ambiguous.add(key);
            for (Voice voice : Voice.values()) {
                if (!AtosLibrary.builtInVoice(name.ja(),voice)) required.add(name.request(voice));
            }
        }
        ambiguous.forEach(aliases::remove);
        var chosen = stations.get(priority);
        if (chosen != null) {
            for (Voice voice : Voice.values()) {
                Request req = chosen.request(voice);
                if (required.contains(req)) required.addFirst(req);
            }
        }
        missing.retainAll(required);
        retry.keySet().retainAll(required);
        for (Request req : required) {
            if (ready.containsKey(req) || missing.contains(req)) continue;
            String id = stored.get(req.key());
            if (id != null) {
                var clip = AudioStore.find(server, id).orElse(null);
                if (clip != null && clip.seconds() > 0) {
                    remember(req, clip);
                    continue;
                }
            }
            missing.add(req);
        }
    }

    Name lookup(String... keys) {
        for (String key : keys) {
            var match = stations.get(Var.normalize(key));
            if (match != null) return match;
        }
        for (String key : keys) {
            var match = aliases.get(Var.normalize(key));
            if (match != null) return match;
        }
        return null;
    }

    static Name station(MinecraftServer server, String... keys) {
        var s = current;
        return s != null && s.server == server ? s.lookup(keys) : null;
    }

    static String audio(Name name, Voice voice) {
        var s = current;
        return name == null || s == null ? "" : s.ready.getOrDefault(name.request(voice), "");
    }

    private void remember(Request req, AudioClip clip) {
        ready.put(req, clip.id());
        seconds.put(clip.id(), clip.seconds());
        missing.remove(req);
        retry.remove(req);
        if (!clip.id().equals(stored.put(req.key(), clip.id()))) setDirty();
    }

    static AudioClip store(MinecraftServer server, Request req, byte[] data) throws IOException {
        if (data.length > AudioStore.MAX_FILE_BYTES || AudioStore.format(data) == null) throw new IOException("format");
        String ext = AudioStore.format(data);
        float duration = "ogg".equals(ext) ? AudioStore.oggSeconds(data) : AudioStore.wavSeconds(data);
        if (!(duration >= .08 && duration <= 15)) throw new IOException("duration");
        var clip = AudioStore.find(server, AudioStore.sha256(data)).orElse(null);
        return clip == null ? AudioStore.put(server, "CRT " + req.voice.id + " " + req.text + "." + ext, data) : clip;
    }

    private void generate(Request req) {
        if (worker == null) worker = Executors.newSingleThreadExecutor(r -> {
            var thread = new Thread(r, "CRT station voices");
            thread.setDaemon(true);
            return thread;
        });
        running = req;
        var source = engine;
        worker.execute(() -> {
            try {
                byte[] bytes = source.synthesize(req.voice, req.text);
                if (Thread.currentThread().isInterrupted() || current != this) return;
                var clip = store(server, req, bytes);
                server.execute(() -> {
                    if (current != this) return;
                    remember(req, clip);
                    running = null;
                    if (retry.isEmpty()) lastFailure = "";
                });
            } catch (IOException | RuntimeException failure) {
                if (current != this) return;
                server.execute(() -> {
                    if (current != this) return;
                    running = null;
                    retry.put(req, server.getTickCount() + 1200);
                    retryAt = server.getTickCount() + 100;
                    lastFailure = req.voice.id + " " + req.text;
                    LogUtils.getLogger().warn("CRT station synthesis failed for {} ({})", lastFailure, failure.getClass().getSimpleName());
                });
            }
        });
    }

    static String prioritize(String station) {
        var s = current;
        if (s == null) return "駅名音声を準備しています";
        s.priority = Var.normalize(station);
        s.scan();
        Name name = s.lookup(station);
        if (s.engine == null || name == null) return "駅名未登録　/atos voices を確認";
        int total = 0, waiting = 0;
        boolean failed = false;
        for (Voice v : Voice.values()) {
            var job = name.request(v);
            if (s.required.contains(job)) total++;
            if (s.missing.contains(job)) waiting++;
            if (s.retry.containsKey(job)) failed = true;
        }
        return (failed ? "駅名 再試行待ち " : "駅名 優先合成中 ") + (total-waiting) + "/" + total;
    }

    static String status(boolean refresh) {
        var s = current;
        if (s == null) return "駅名音声を準備しています";
        if (refresh) {
            s.engine = StationVoiceEngine.configured();
            s.retry.clear();
            s.retryAt = 0;
            s.lastFailure = "";
            s.ready.clear();
            s.missing.clear();
        }
        s.scan();
        return "駅名音声　" + s.stations.size() + "駅　" + (s.required.size() - s.missing.size()) + "/" + s.required.size()
            + (s.engine == null ? "　合成停止中　config/createrealtrain-station-voices.json を確認"
               : s.running == null ? "" : "　合成中 " + s.running.text)
            + (s.lastFailure.isEmpty() ? "" : "　再試行待ち " + s.lastFailure);
    }
}
