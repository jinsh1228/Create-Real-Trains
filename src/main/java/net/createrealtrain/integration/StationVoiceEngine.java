package net.createrealtrain.integration;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.createtraincontrol.announce.audio.TtsMediaServerClient;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.util.EnumMap;
import java.util.Map;

/** Admin-only settings, never loaded from the world or sent to a client. */
interface StationVoiceEngine {
    byte[] synthesize(StationVoices.Voice voice, String text) throws IOException;

    record Speaker(String plugin, String name, String style) {}

    static StationVoiceEngine configured() {
        var path = FMLPaths.CONFIGDIR.get().resolve("createrealtrain-station-voices.json");
        if (!Files.isRegularFile(path)) return null;
        try (var r = Files.newBufferedReader(path)) {
            var config = JsonParser.parseReader(r).getAsJsonObject();
            String base = config.get("url").getAsString().strip();
            URI uri = URI.create(base);
            if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null
                    || uri.getFragment() != null || !java.util.List.of("http","https").contains(uri.getScheme()))
                throw new IllegalArgumentException("URL");
            String token = config.has("token") ? config.get("token").getAsString() : "";
            Map<StationVoices.Voice, Speaker> voices = new EnumMap<>(StationVoices.Voice.class);
            for (var voice : StationVoices.Voice.values()) {
                var speaker = new Speaker(voice.english ? "kokoro_82m" : "voicevox", voice.speaker, "");
                if (config.has(voice.id)) {
                    var row = config.getAsJsonObject(voice.id);
                    speaker = new Speaker(row.get("plugin").getAsString(), row.get("speaker").getAsString(),
                        row.has("style") ? row.get("style").getAsString() : "");
                }
                voices.put(voice, speaker);
            }
            return (voice, text) -> {
                Speaker s = voices.get(voice);
                return TtsMediaServerClient.synthesize(base, token, s.plugin(), s.name(), s.style(), text);
            };
        } catch (IOException | RuntimeException bad) {
            // Never log credentials or a response body.
            LogUtils.getLogger().warn("CRT station voice configuration could not be read: {}", path);
            return null;
        }
    }
}
