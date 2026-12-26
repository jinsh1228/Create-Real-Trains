package net.createtraincontrol.timetable;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/** Optional, read-only hints. Never restore a running session, an absolute ETA or a departed train. */
final class LegacyJourneys {
    private LegacyJourneys() {}

    record Sample(String station, int ticks, int previous) {}
    record Query(String from, String to, boolean pinned, long recorded) {}
    private static Map<UUID, Map<Integer, Sample>> legs = Map.of();
    private static final Map<ServerPlayer, List<Query>> histories = new WeakHashMap<>();

    static void clear() {
        legs = Map.of();
        histories.clear();
    }

    private static CompoundTag read(MinecraftServer server, String file, long limit) {
        Path path = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(file);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            return null;
        }
        try {
            var data = NbtIo.readCompressed(path, NbtAccounter.create(limit));
            if (data.getInt("Version") == 1) {
                return data;
            }
            LogUtils.getLogger().warn("Unsupported legacy journey format in {}. Keeping the original.", file);
        } catch (IOException | RuntimeException ex) {
            LogUtils.getLogger().warn("Cannot read {}. Keeping the original.", file, ex);
        }
        return null;
    }

    static void load(MinecraftServer server) {
        clear();
        var data = read(server, "createrailwaysnavigator_train_data.nbt", 32L << 20);
        if (data != null) {
            legs = samples(data);
            LogUtils.getLogger().info("Read legacy running-time hints for {} trains. Live observations take precedence.", legs.size());
        }
    }

    static Map<UUID, Map<Integer, Sample>> samples(CompoundTag data) {
        Map<UUID, Map<Integer, Sample>> out = new HashMap<>();
        var trains = data.getCompound("Trains");
        for (String key : trains.getAllKeys()) {
            var train = trains.getCompound(key);
            if (!train.hasUUID("TrainId") || !train.getUUID("TrainId").toString().equals(key)) {
                continue;
            }
            var samples = new TreeMap<Integer, Sample>();
            var stops = train.getCompound("Stops");
            for (String index : stops.getAllKeys()) {
                int entry;
                try {
                    entry = Integer.parseInt(index);
                } catch (NumberFormatException ex) {
                    continue;
                }
                var stop = stops.getCompound(index);
                String station = stop.getString("Station");
                if (entry < 0 || !Integer.toString(entry).equals(index) || station.isBlank() || station.length() > 256) {
                    continue;
                }
                var leg = stop.getCompound("Leg");
                int ticks = leg.getInt("Reference");
                boolean observed = stop.getInt("Visits") > 0 && leg.contains("Seeded", Tag.TAG_BYTE)
                    && !leg.getBoolean("Seeded") && ticks > 0 && ticks <= 1_728_000;
                samples.put(entry, new Sample(station, observed ? ticks : 0, -1));
            }
            if (!samples.isEmpty()) {
                int previous = samples.lastKey();
                for (var entry : samples.entrySet()) {
                    var sample = entry.getValue();
                    entry.setValue(new Sample(sample.station(), sample.ticks(), previous));
                    previous = entry.getKey();
                }
                out.put(train.getUUID("TrainId"), Map.copyOf(samples));
            }
        }
        return Map.copyOf(out);
    }

    static int ticks(UUID train, int previous, int entry, String from, String to) {
        return ticks(legs.get(train), previous, entry, from, to);
    }

    static int ticks(Map<Integer, Sample> samples, int previous, int entry, String from, String to) {
        if (samples == null || previous < 0 || previous == entry || from.equals(to)) {
            return 0;
        }
        var a = samples.get(previous);
        var b = samples.get(entry);
        if (a == null || b == null || b.previous() != previous || !a.station().equals(from) || !b.station().equals(to)) {
            return 0;
        }
        return b.ticks();
    }

    static List<Query> history(ServerPlayer player) {
        return histories.computeIfAbsent(player, owner -> {
            var data = read(owner.serverLevel().getServer(), "crn_usersettings_" + owner.getUUID() + ".nbt", 4L << 20);
            return data == null ? List.of() : queries(data);
        });
    }

    static List<Query> queries(CompoundTag data) {
        var history = data.getCompound("RecentSearchQueries");
        var result = new ArrayList<Query>();
        for (String key : List.of("Pinned", "Queries")) {
            for (Tag tag : history.getList(key, Tag.TAG_COMPOUND)) {
                var row = (CompoundTag) tag;
                String a = row.getString("Start");
                String b = row.getString("End");
                if (!a.isBlank() && !b.isBlank() && !a.equalsIgnoreCase(b) && a.length() <= 256 && b.length() <= 256
                        && a.codePoints().noneMatch(Character::isISOControl) && b.codePoints().noneMatch(Character::isISOControl)) {
                    result.add(new Query(a, b, key.equals("Pinned"), row.getLong("creationTime")));
                }
            }
        }
        result.sort(Comparator.comparing(Query::pinned).thenComparingLong(Query::recorded).reversed());
        var unique = new LinkedHashMap<List<String>, Query>();
        for (var query : result) {
            unique.putIfAbsent(List.of(query.from(), query.to()), query);
        }
        return List.copyOf(unique.values());
    }
}
