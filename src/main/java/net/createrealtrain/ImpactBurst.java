package net.createrealtrain;

import io.netty.buffer.ByteBuf;
import java.util.function.Consumer;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.joml.Vector3f;

/** A confirmed death on a train's leading face. The client supplies its own model and physics. */
public record ImpactBurst(int entity, int vehicle, Vector3f direction, float speed, float offset) implements CustomPacketPayload {
    static final Type<ImpactBurst> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("create_real_trains","impact_burst"));
    static final StreamCodec<ByteBuf,ImpactBurst> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT,ImpactBurst::entity, ByteBufCodecs.VAR_INT,ImpactBurst::vehicle,
        ByteBufCodecs.VECTOR3F,ImpactBurst::direction,
        ByteBufCodecs.FLOAT,ImpactBurst::speed, ByteBufCodecs.FLOAT,ImpactBurst::offset, ImpactBurst::new);
    public static Consumer<ImpactBurst> client = event -> {};

    static void packets(RegisterPayloadHandlersEvent event) {
        event.registrar("2").playToClient(TYPE,CODEC,(packet,ctx) -> client.accept(packet));
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
