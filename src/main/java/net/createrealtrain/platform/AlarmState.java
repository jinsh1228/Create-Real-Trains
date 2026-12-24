package net.createrealtrain.platform;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** A latched button continues to protect its station even when the platform chunk unloads. */
final class AlarmState extends SavedData {
    private record Source(String dimension, BlockPos pos) {}
    private final Map<Source,UUID> pressed = new HashMap<>();
    // Train ticks can run off the server thread. Never ask them to load chunks or read mutable NBT.
    private static volatile Set<UUID> active = Set.of();

    static AlarmState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
            new Factory<>(AlarmState::new, AlarmState::load), "createrealtrain_platform_sos");
    }
    static Set<UUID> stations() { return active; }
    static void clear() { active = Set.of(); PlatformBrake.clear(); }
    void publish() {
        var current = Set.copyOf(pressed.values());
        active = current;
        PlatformBrake.releaseMissing(current);
    }

    void set(ServerLevel level, BlockPos pos, UUID station) {
        var key = new Source(level.dimension().location().toString(), pos.immutable());
        var previous = station == null ? pressed.remove(key) : pressed.put(key, station);
        if (!java.util.Objects.equals(previous, station)) {
            setDirty();
            publish();
        }
    }
    static AlarmState load(CompoundTag root, HolderLookup.Provider registries) {
        var data = new AlarmState();
        for (var item : root.getList("Buttons", Tag.TAG_COMPOUND)) {
            var t = (CompoundTag)item;
            if (t.hasUUID("Platform")) data.pressed.put(
                new Source(t.getString("Dimension"), BlockPos.of(t.getLong("Pos"))), t.getUUID("Platform"));
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        var list = new ListTag();
        pressed.forEach((source, id) -> {
            var t = new CompoundTag();
            t.putString("Dimension", source.dimension);
            t.putLong("Pos", source.pos.asLong());
            t.putUUID("Platform", id);
            list.add(t);
        });
        root.put("Buttons", list);
        return root;
    }
}
