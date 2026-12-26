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
    record Span(Vec3 a, Vec3 b, int flags, int liftA, int liftB) {}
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
                if (feed.tap == null || feed.tap.broken || feed.fixture
                        || player.blockPosition().distSqr(feed.pos)>160*160) continue;
                var terminal = Vec3.atBottomCenterOf(feed.pos).add(0,feed.relay ? 1.04 : 3.65,feed.relay ? -.18 : -.55);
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
                        spans.add(new Span(a.wire, b.wire,
                            (a.support ? 1 : 0) | (b.support ? 2 : 0) | (a.boundary ? 4 : 0) | (b.boundary ? 8 : 0)
                            | (a.dropper ? 16 : 0) | (b.dropper ? 32 : 0) | (a.shinkansen && b.shinkansen ? 192 : 0), a.lift, b.lift));
                        if (spans.size() == MAX) break outer;
                    }
                }
            }
            PacketDistributor.sendToPlayer(player, new WireView(view.dimension, spans));
        }
    }
}
