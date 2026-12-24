package net.createrealtrain.platform;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.createrealtrain.E235Sounds;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

final class PlatformChimes {
    static final int RANGE = 16;
    private static final Map<ServerLevel, Changes> PENDING = new WeakHashMap<>();
    private static final Map<ServerPlayer, Cue> LAST_HEARD = new WeakHashMap<>();

    record Speaker(Vec3 position, boolean wide) {
        DeferredHolder<SoundEvent, SoundEvent> sound(boolean opening) {
            if (wide) return opening ? E235Sounds.PLATFORM_OPEN_WIDE : E235Sounds.PLATFORM_CLOSE_WIDE;
            return opening ? E235Sounds.PLATFORM_OPEN : E235Sounds.PLATFORM_CLOSE;
        }
    }
    private record Cue(ResourceKey<Level> dimension, Speaker source, boolean opening, long tick) {}

    private PlatformChimes() {}

    static void register() { NeoForge.EVENT_BUS.addListener(PlatformChimes::flush); }

    static void queue(ServerLevel level, GateBank bank, int before, int after) {
        PENDING.computeIfAbsent(level, unused -> new Changes()).add(bank, before, after);
    }

    static final class Changes {
        private final Map<Speaker, Boolean> openings = new LinkedHashMap<>();

        void add(GateBank bank, int before, int after) {
            for (int i = 0; i < 4; i++) {
                int bit = 1 << i;
                if (((before ^ after) & bit) == 0) continue;
                double jamb = -bank.half(i) - .12 * bank.sizeScale();
                Vec3 at = bank.center(i).add(bank.rear().getStepX() * jamb, 1.84 * bank.sizeScale(), bank.rear().getStepZ() * jamb);
                var speaker = new Speaker(at, bank.isWide(i));
                boolean opening = (after & bit) != 0;
                // Two opposite commands before the next animation tick leave the leaf where it started.
                Boolean previous = openings.put(speaker, opening);
                if (previous != null && previous != opening) openings.remove(speaker);
            }
        }

        Speaker nearest(Vec3 listener, boolean opening) {
            Speaker source = null;
            double closest = RANGE * RANGE;
            for (var entry : openings.entrySet()) {
                if (entry.getValue() != opening) continue;
                double distance = listener.distanceToSqr(entry.getKey().position);
                if (distance < closest) {
                    source = entry.getKey();
                    closest = distance;
                }
            }
            return source;
        }
    }

    private static void flush(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Changes changes = PENDING.remove(level);
        if (changes == null || changes.openings.isEmpty()) return;
        for (var player : level.players()) {
            Vec3 at = player.getEyePosition();
            deliver(level, player, changes.nearest(at, true), true);
            deliver(level, player, changes.nearest(at, false), false);
        }
    }

    private static void deliver(ServerLevel level, ServerPlayer player, Speaker source, boolean opening) {
        if (source == null) return;
        var last = LAST_HEARD.get(player);
        long now = level.getGameTime();
        if (last != null && last.dimension.equals(level.dimension())) {
            long elapsed = now - last.tick;
            // A redstone edge can reach adjacent modules a few ticks apart.
            if (last.opening == opening && elapsed >= 0 && elapsed <= 4 && !last.source.equals(source)
                    && last.source.position.distanceToSqr(source.position) < 4 * RANGE * RANGE) return;
            if (last.opening != opening && last.source.equals(source) && elapsed >= 0 && elapsed < 120) {
                var previous = last.source.sound(last.opening);
                player.connection.send(new ClientboundStopSoundPacket(previous.getId(), SoundSource.BLOCKS));
            }
        }
        var at = source.position;
        player.connection.send(new ClientboundSoundPacket(source.sound(opening), SoundSource.BLOCKS, at.x, at.y, at.z,
                .65f, 1f, level.getRandom().nextLong()));
        LAST_HEARD.put(player, new Cue(level.dimension(), source, opening, now));
    }
}
