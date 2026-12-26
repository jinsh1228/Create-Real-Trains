package net.createrealtrain.integration;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.createtraincontrol.announce.audio.AudioStore;
import net.minecraft.server.MinecraftServer;

/** Onboard fallback after the station dictionary and generated recordings have been resolved. */
final class YamanotePa {
    private static final Map<MinecraftServer,Map<String,String>> installed=new WeakHashMap<>();

    private YamanotePa() {}

    static String code(String name) {
        return switch (name) {
            case "西日暮里" -> "08";
            case "田端", "田端（駒込方面）", "田端（西日暮里方面）" -> "09";
            case "駒込" -> "10";
            default -> {
                if (name.startsWith("西日暮里（快速") && name.matches("西日暮里（快速[0-9]+）")) yield "08";
                if (name.startsWith("駒込（快速") && name.matches("駒込（快速[0-9]+）")) yield "10";
                yield AtosLibrary.yamanoteCode(name);
            }
        };
    }

    static void fill(MinecraftServer server,Map<String,String> slots,String value,String key) {
        if (value.isBlank()) return;
        var name = StationVoices.station(server, value);
        String display = name == null ? value : name.ja();
        String code = code(display);
        if (code.isEmpty()) return;
        String ja = slots.getOrDefault("@ja_" + key, "");
        if (ja.isBlank() && (code.equals("08") || code.equals("09") || code.equals("10"))) {
            ja = dedicated(server, code);
        }
        if (ja.isBlank() && AtosLibrary.size() > 0) ja = AtosLibrary.clip("f_jy" + code).id();
        if (!ja.isBlank()) {
            slots.put("@ja_" + key, ja);
            if (key.equals("A") && slots.getOrDefault("@ja_A2", "").isBlank()) slots.put("@ja_A2", ja);
        }
        if (slots.getOrDefault("@en_" + key, "").isBlank() && AtosLibrary.size() > 0) {
            slots.put("@en_" + key, AtosLibrary.clip("en_jy" + code).id());
        }
    }

    private static String dedicated(MinecraftServer server, String code) {
        var words=installed.computeIfAbsent(server,s->new HashMap<>());
        String id=words.get(code);
        if (id==null) {
            String path="/assets/create_real_trains/sounds/e235_pa/jy"+code+".ogg";
            try (var in=YamanotePa.class.getResourceAsStream(path)) {
                if (in==null) throw new IOException("Missing "+path);
                var bytes=in.readAllBytes();
                var clip=AudioStore.find(server,AudioStore.sha256(bytes)).orElse(null);
                if (clip==null) clip=AudioStore.put(server,"E235 JY"+code+".ogg",bytes);
                id=clip.id();
                words.put(code,id);
            } catch (IOException e) {
                LogUtils.getLogger().warn("E235 JY{} station audio unavailable",code,e);
                return "";
            }
        }
        return id;
    }

    static E235PaLibrary.Program approach(String id) {
        var parts=new ArrayList<E235PaLibrary.Step>();
        for (var part:E235PaLibrary.programs.get("near").steps()) {
            switch (part.key()) {
                case "en_jo", "@en_number" -> { /* This route does not use the JO prefix. */ }
                case "ja_right","en_right" -> {
                    if (!id.equals("arrival")) parts.add(new E235PaLibrary.Step(
                        part.key().substring(0,3)+(id.equals("arrival_left")?"left":"right"),part.gapMs()));
                }
                default -> parts.add(part);
            }
        }
        return new E235PaLibrary.Program("まもなく",parts);
    }
}
