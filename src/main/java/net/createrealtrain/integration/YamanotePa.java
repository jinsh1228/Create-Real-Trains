package net.createrealtrain.integration;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.createtraincontrol.announce.audio.AudioStore;
import net.minecraft.server.MinecraftServer;

/** Self-contained trial station words. Keep the CTCS dictionary and the platform schedule independent. */
final class YamanotePa {
    private static final Map<MinecraftServer,Map<String,String>> installed=new WeakHashMap<>();
    private static final Map<OnboardAnnouncements,Long> approaches=new WeakHashMap<>();

    private YamanotePa() {}

    static String code(String name) {
        return switch (name) {
            case "西日暮里" -> "08";
            case "田端", "田端（駒込方面）", "田端（西日暮里方面）" -> "09";
            case "駒込" -> "10";
            default -> {
                if (name.startsWith("西日暮里（快速") && name.matches("西日暮里（快速[0-9]+）")) yield "08";
                if (name.startsWith("駒込（快速") && name.matches("駒込（快速[0-9]+）")) yield "10";
                yield "";
            }
        };
    }

    static void fill(MinecraftServer server,Map<String,String> slots,String value,String key) {
        String code=code(value);
        if (code.isEmpty() || !slots.getOrDefault("@ja_"+key,"").isBlank()) return;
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
                return;
            }
        }
        slots.put("@ja_"+key,id);
        if (key.equals("A") && slots.getOrDefault("@ja_A2","").isBlank()) slots.put("@ja_A2",id);
        if (slots.getOrDefault("@en_"+key,"").isBlank() && AtosLibrary.size()>0)
            slots.put("@en_"+key,AtosLibrary.clip("en_jy"+code).id());
    }

    static boolean arriving(OnboardAnnouncements state,PassengerInfo info,String name,double speed) {
        if (!info.approaching() || speed<.006 || code(name).isEmpty()) return false;
        // The train-wide LCD cycle changes its start tick exactly once for this approach.
        Long last=approaches.put(state,info.displaySince());
        return last==null || last!=info.displaySince();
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
