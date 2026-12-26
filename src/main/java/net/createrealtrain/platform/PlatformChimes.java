package net.createrealtrain.platform;

import java.util.EnumMap;
import java.util.EnumSet;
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
    private static final Map<ServerPlayer, EnumMap<Line, Cue[]>> LAST_HEARD = new WeakHashMap<>();

    enum Line { YAMANOTE, TOKAIDO, TOHOKU }
    record Speaker(Vec3 position, boolean wide, Line line) {
        DeferredHolder<SoundEvent, SoundEvent> sound(boolean opening) {
            if (line == Line.TOKAIDO) return opening ? E235Sounds.J_GATE_OPEN : E235Sounds.J_GATE_CLOSE;
            if (line == Line.TOHOKU) return opening ? E235Sounds.E_GATE_OPEN : E235Sounds.E_GATE_CLOSE;
            if (wide) return opening ? E235Sounds.PLATFORM_OPEN_WIDE : E235Sounds.PLATFORM_CLOSE_WIDE;
            return opening ? E235Sounds.PLATFORM_OPEN : E235Sounds.PLATFORM_CLOSE;
        }
    }
    record Cue(ResourceKey<Level> dimension, Speaker source, boolean opening, long tick) {
        boolean suppresses(Speaker next, boolean open, long now) {
            // A redstone edge can reach the next gate a few ticks later.
            return next.line == source.line && open == opening && now >= tick && now - tick <= 4
                && !source.equals(next) && source.position.distanceToSqr(next.position) < 4 * RANGE * RANGE;
        }

        boolean reversing(Speaker next, boolean open, long now, Changes changes) {
            int duration = source.line == Line.TOKAIDO
                ? (opening ? ShinkansenGate.J_OPEN_TICKS : ShinkansenGate.J_CLOSE_TICKS) : 120;
            if (next.line != source.line || open == opening || now < tick || now - tick >= duration) return false;
            // The nearest speaker can change as a passenger walks. Cancel the old cue
            // when its own leaf reverses with the group, even if another speaker wins.
            return source.equals(next) || changes.commanded(source, open);
        }
    }

    private PlatformChimes() {}

    static void register() { NeoForge.EVENT_BUS.addListener(PlatformChimes::flush); }

    static void queue(ServerLevel level, GateBank bank, int before, int after) {
        PENDING.computeIfAbsent(level, unused -> new Changes()).add(bank, before, after);
    }

    static void queue(ServerLevel level, Speaker speaker, boolean opening) {
        PENDING.computeIfAbsent(level, unused -> new Changes()).add(speaker, opening);
    }

    static final class Changes {
        private final Map<Speaker, Boolean> openings = new LinkedHashMap<>();
        private final EnumSet<Line> lines = EnumSet.noneOf(Line.class);

        boolean commanded(Speaker source, boolean open) {
            return Boolean.valueOf(open).equals(openings.get(source));
        }

        void add(GateBank bank, int before, int after) {
            for (int i = 0; i < 4; i++) {
                int bit = 1 << i;
                if (((before ^ after) & bit) == 0) continue;
                double jamb = -bank.half(i) - .12 * bank.sizeScale();
                Vec3 at = bank.center(i).add(bank.rear().getStepX() * jamb, 1.84 * bank.sizeScale(), bank.rear().getStepZ() * jamb);
                add(new Speaker(at, bank.isWide(i), Line.YAMANOTE), (after & bit) != 0);
            }
        }

        void add(Speaker speaker, boolean opening) {
            // Two opposite commands before the next animation tick leave the leaf where it started.
            lines.add(speaker.line);
            Boolean previous = openings.put(speaker, opening);
            if (previous != null && previous != opening) openings.remove(speaker);
        }

        Speaker nearest(Vec3 listener, boolean opening) {
            return nearest(listener, opening, null);
        }

        Speaker nearest(Vec3 listener, boolean opening, Line line) {
            Speaker source = null;
            double closest = RANGE * RANGE;
            for (var entry : openings.entrySet()) {
                if (entry.getValue() != opening || line != null && entry.getKey().line != line) continue;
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
            for (Line line : changes.lines) {
                deliver(level, player, changes, changes.nearest(at, true, line), true);
                deliver(level, player, changes, changes.nearest(at, false, line), false);
            }
        }
    }

    private static void deliver(ServerLevel level, ServerPlayer player, Changes changes, Speaker source, boolean opening) {
        if (source == null) return;
        // Keep both directions. The previous speaker may reverse a tick after its
        // neighbour. It still needs a stop packet when the new chime is suppressed.
        var history = LAST_HEARD.computeIfAbsent(player, unused -> new EnumMap<>(Line.class))
                .computeIfAbsent(source.line, unused -> new Cue[2]);
        int slot = opening ? 1 : 0;
        var last = history[slot];
        var opposite = history[1 - slot];
        long now = level.getGameTime();
        if (opposite != null && opposite.dimension.equals(level.dimension())
                && opposite.reversing(source, opening, now, changes)) {
            var previous = opposite.source.sound(opposite.opening);
            player.connection.send(new ClientboundStopSoundPacket(previous.getId(), SoundSource.BLOCKS));
            history[1 - slot] = null;
        }
        if (last != null && last.dimension.equals(level.dimension()) && last.suppresses(source, opening, now)) return;
        var at = source.position;
        player.connection.send(new ClientboundSoundPacket(source.sound(opening), SoundSource.BLOCKS, at.x, at.y, at.z,
                .65f, 1f, level.getRandom().nextLong()));
        history[slot] = new Cue(level.dimension(), source, opening, now);
    }
}
