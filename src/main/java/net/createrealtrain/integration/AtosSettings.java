package net.createrealtrain.integration;

import net.createrealtrain.integration.AtosScript.Greeting;
import net.createrealtrain.integration.AtosScript.Profile;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/** CTCS 0.1.55+ station bindings belong to the speakers. Keep the CRT selection outside its global rule list. */
final class AtosSettings extends SavedData {
    final Map<String, Profile> stations = new HashMap<>();

    static AtosSettings get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
            new Factory<>(AtosSettings::new, AtosSettings::load), "createrealtrain_atos");
    }

    static AtosSettings load(CompoundTag root, HolderLookup.Provider access) {
        var data = new AtosSettings();
        for (var row : root.getList("Stations", Tag.TAG_COMPOUND)) {
            var t = (CompoundTag)row;
            String name = t.getString("Station");
            if (name.isBlank()) continue;
            try {
                data.stations.put(name, new Profile(t.getInt("Track"), t.getString("Mode"), t.getBoolean("Numbered"),
                    Greeting.valueOf(t.getString("Greeting")), t.getBoolean("ShortEnglish"), t.getBoolean("CloseEnglish"),
                    t.getBoolean("Melody"), t.getInt("Volume"), t.getInt("Range"),
                    t.contains("CarOrder") ? AtosScript.CarOrder.valueOf(t.getString("CarOrder")) : AtosScript.CarOrder.AUTO));
            } catch (IllegalArgumentException bad) {
                com.mojang.logging.LogUtils.getLogger().warn("Invalid ATOS station {}: {}", name, bad.getMessage());
            }
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider access) {
        ListTag rows = new ListTag();
        stations.forEach((name, p) -> {
            var t = new CompoundTag();
            t.putString("Station", name);
            t.putInt("Track", p.track());
            t.putString("Mode", p.mode());
            t.putBoolean("Numbered", p.numbered());
            t.putString("Greeting", p.greeting().name());
            t.putBoolean("ShortEnglish", p.shortEnglish());
            t.putBoolean("CloseEnglish", p.closeEnglish());
            t.putBoolean("Melody", p.melody());
            t.putInt("Volume", p.volume());
            t.putInt("Range", p.range());
            t.putString("CarOrder", p.carOrder().name());
            rows.add(t);
        });
        root.put("Stations", rows);
        return root;
    }
}
