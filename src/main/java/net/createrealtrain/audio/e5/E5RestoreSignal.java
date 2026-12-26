package net.createrealtrain.audio.e5;

import com.simibubi.create.content.trains.entity.Train;
import io.netty.buffer.ByteBuf;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** One event per electrical transition, never per collector or per tracked carriage. */
public record E5RestoreSignal(UUID train, boolean start) implements CustomPacketPayload {
    private static final Type<E5RestoreSignal> TYPE = new Type<>(
        ResourceLocation.fromNamespaceAndPath("create_real_trains", "e5_power_restore"));
    private static final StreamCodec<ByteBuf,E5RestoreSignal> CODEC = StreamCodec.composite(
        UUIDUtil.STREAM_CODEC, E5RestoreSignal::train, ByteBufCodecs.BOOL, E5RestoreSignal::start, E5RestoreSignal::new);
    private static final Map<Train,E5PowerCycle> CYCLES = new WeakHashMap<>();
    public static Consumer<E5RestoreSignal> client = ignored -> {};

    @Override public Type<E5RestoreSignal> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, CODEC, (signal, context) -> client.accept(signal));
    }

    /** Server-side intent only. Do not persist the request or replay it to new tracking clients. */
    public static void armStartup(Train train) {
        synchronized (CYCLES) {
            CYCLES.computeIfAbsent(train, unused -> new E5PowerCycle()).armStartup();
        }
    }

    public static void tick(Train train, Level level, int outage) {
        E5PowerCycle.Event action;
        synchronized (CYCLES) {
            var cycle = CYCLES.computeIfAbsent(train, unused -> new E5PowerCycle());
            action = cycle.sample(level.getGameTime(), train.graph != null && !train.derailed, outage);
        }
        if (action == E5PowerCycle.Event.NONE || level.getServer() == null) return;
        var signal = new E5RestoreSignal(train.id, action == E5PowerCycle.Event.START);
        level.getServer().execute(() -> {
            var sent = new HashSet<ServerPlayer>();
            // The entity origin is close to one bogey. Include the far vestibule in the
            // broad phase, then let each client measure the exact distance to the body.
            double radius = E5PowerCycle.RANGE + 32;
            for (var carriage : train.carriages) carriage.forEachPresentEntity(car -> {
                for (var player : car.level().players()) {
                    if (player instanceof ServerPlayer listener && listener.distanceToSqr(car) < radius * radius
                            && sent.add(listener)) PacketDistributor.sendToPlayer(listener, signal);
                }
            });
        });
    }
}
