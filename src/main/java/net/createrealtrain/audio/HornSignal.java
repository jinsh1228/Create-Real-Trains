package net.createrealtrain.audio;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import io.netty.buffer.ByteBuf;
import java.util.function.Consumer;
import net.createrealtrain.E235Formation;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Only the controlling player may key the cab horn. A lost release expires at the receiver. */
public record HornSignal(int entity, int stage) implements CustomPacketPayload {
    private static final Type<HornSignal> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("create_real_trains","e235_horn"));
    private static final StreamCodec<ByteBuf,HornSignal> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, HornSignal::entity, ByteBufCodecs.VAR_INT, HornSignal::stage, HornSignal::new);
    public static Consumer<HornSignal> client = ignored -> {};

    @Override public Type<HornSignal> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playBidirectional(TYPE, CODEC, (packet, ctx) -> {
            if (packet.stage < 0 || packet.stage > 2) return;
            if (ctx.player() instanceof ServerPlayer driver) {
                if (!(driver.level().getEntity(packet.entity) instanceof CarriageContraptionEntity car)
                    || car.getCarriage() == null || !(E235Formation.isE235(car.getCarriage().train) || net.createrealtrain.Shinkansen.is(car.getCarriage().train))
                    || !car.getControllingPlayer().filter(driver.getUUID()::equals).isPresent()
                    || driver.distanceToSqr(car) > 32 * 32) return;
                PacketDistributor.sendToPlayersTrackingEntity(car, packet);
            } else {
                client.accept(packet);
            }
        });
    }
}
