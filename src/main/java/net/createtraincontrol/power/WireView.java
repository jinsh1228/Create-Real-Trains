package net.createtraincontrol.power;

import java.util.*;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Bounded snapshot only on chunk movement or rebuild. A new login always receives its own copy. */
record WireView(ResourceLocation dimension, List<Span> lines) implements CustomPacketPayload {
    record Span(Vec3 a, Vec3 b, int flags, int liftA, int liftB) {
        // Bits 6 and 7 together still mean a normal compound span. With just one
        // set, a non-zero low nibble encodes fittings rather than a feeder cable.
        boolean secondary() { return (flags & 196) == 68 || (flags & 196) == 132; }
        boolean compound() { return (flags & 192) == 192 || secondary() && (flags & 128) != 0; }
        boolean marker() { return flags == 129 || flags == 130; }
        boolean wire() { return !marker() && flags != 64 && flags != 128; }
    }

    static void append(List<Span> spans, LineGrid.Contact a, LineGrid.Contact b) {
        if (spans.size() >= MAX) return;
        boolean highSpeed = a.shinkansen && b.shinkansen;
        boolean pair = AirOverlap.paired(a, b);
        Vec3 left = AirOverlap.point(a, b, false), right = AirOverlap.point(b, a, false);
        spans.add(new Span(left, right,
            ((a.support || a.tensionEnd || a.boundary && pair) && left == a.wire ? 1 : 0)
            | ((b.support || b.tensionEnd || b.boundary && pair) && right == b.wire ? 2 : 0)
            | (a.boundary && !a.neutral && left == a.wire ? 4 : 0)
            | (b.boundary && !b.neutral && right == b.wire ? 8 : 0)
            | (a.dropper ? 16 : 0) | (b.dropper ? 32 : 0) | (highSpeed ? 192 : 0), a.lift, b.lift));
        if (pair && spans.size() < MAX) {
            var x = AirOverlap.point(a, b, true);
            var y = AirOverlap.point(b, a, true);
            spans.add(new Span(x, y, (highSpeed ? 128 : 64) | 4
                | (a.tensionEnd ? 1 : 0) | (b.tensionEnd ? 2 : 0)
                | (a.dropper || a.support || a.boundary ? 16 : 0) | (b.dropper || b.support || b.boundary ? 32 : 0),
                AirOverlap.lift(a, x), AirOverlap.lift(b, y)));
            if (a.tensionEnd && spans.size() < MAX) spans.add(new Span(x, left, 130, AirOverlap.lift(a, x), 0));
            if (b.tensionEnd && spans.size() < MAX) spans.add(new Span(y, right, 130, AirOverlap.lift(b, y), 0));
        }
        if (a.neutral && spans.size() < MAX) spans.add(new Span(left, right, 129, 0, 0));
        if (b.neutral && spans.size() < MAX) spans.add(new Span(right, left, 129, 0, 0));
    }
    private record View(ResourceLocation dimension, ChunkPos chunk, int revision) {}
    private static final Map<net.minecraft.server.level.ServerPlayer, View> SENT = new WeakHashMap<>();
    private static final Type<WireView> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CreateTrainControl.MOD_ID, "catenary"));
    private static final int MAX = 12000;
    private static final StreamCodec<RegistryFriendlyByteBuf,WireView> CODEC = StreamCodec.of((buf, view) -> {
        buf.writeResourceLocation(view.dimension);
        buf.writeVarInt(view.lines.size());
        for (var line : view.lines) {
            buf.writeVec3(line.a);
            buf.writeVec3(line.b);
            buf.writeByte(line.flags);
            buf.writeByte(line.liftA);
            buf.writeByte(line.liftB);
        }
    }, buf -> {
        var dim = buf.readResourceLocation();
        int size = buf.readVarInt();
        if (size < 0 || size > MAX) throw new IllegalArgumentException("Too many spans");
        var spans = new ArrayList<Span>(size);
        for (int i = 0; i < size; i++) spans.add(new Span(buf.readVec3(), buf.readVec3(), buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readUnsignedByte()));
        return new WireView(dim, spans);
    });

    public Type<WireView> type() { return TYPE; }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("18").playToClient(TYPE, CODEC, (view, context) -> WireRenderer.receive(view));
    }

    static void clear() { SENT.clear(); }

    static void sync(ServerLevel level, LineGrid g) {
        if (level.getGameTime() % 5 != 0) return;
        for (var player : level.players()) {
            var chunk = player.chunkPosition();
            var view = new View(level.dimension().location(), chunk, g.version);
            if (view.equals(SENT.put(player, view))) continue;
            var spans = new ArrayList<Span>();
            // The very same contact that seeded the supply flood is the end of the visible lead.
            for (var feed : g.feeds.values()) {
                if (spans.size() >= MAX) break;
                if (feed.fixture || player.blockPosition().distSqr(feed.pos)>160*160) continue;
                var terminal = Vec3.atBottomCenterOf(feed.pos).add(0,feed.relay ? 1.04 : 3.65,feed.relay ? -.18 : -.55);
                if (!feed.bus.isEmpty()) LegacySource.appendBus(spans, MAX, terminal, feed, g);
                else if (feed.tap != null && !feed.tap.broken)
                    spans.add(new Span(terminal,feed.tap.wire,64, feed.relay ? 1 : 0,feed.on() ? 1 : 0));
            }
            for (var lead : g.cables.entrySet()) {
                if (spans.size() >= MAX) break;
                var f = g.feeds.get(lead.getValue());
                if (f==null || player.blockPosition().distSqr(f.pos)>160*160) continue;
                var terminal = Vec3.atBottomCenterOf(f.pos).add(0,f.relay ? .44 : 1.22,f.relay ? -.49 : -1.34);
                spans.add(new Span(terminal,Vec3.atCenterOf(lead.getKey()),128,0,0));
            }
            if (spans.size() >= MAX) {
                PacketDistributor.sendToPlayer(player,new WireView(view.dimension,spans));
                continue;
            }
            // Near chunks first. Never load chunks to answer a client.
            outer: for (int r = 0; r <= 7; r++) {
                for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) != r) continue;
                    var nodes = g.chunks.get(ChunkPos.asLong(chunk.x + x, chunk.z + z));
                    if (nodes == null) continue;
                    for (var a : nodes) for (var pos : a.links) {
                        var b = g.wires.get(pos);
                        if (b == null || a.pos.compareTo(pos) >= 0 || a.broken || b.broken) continue;
                        append(spans, a, b);
                        if (spans.size() == MAX) break outer;
                    }
                }
            }
            PacketDistributor.sendToPlayer(player, new WireView(view.dimension, spans));
        }
    }
}
