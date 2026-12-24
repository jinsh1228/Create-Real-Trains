package net.createrealtrain.diy;

import io.netty.buffer.ByteBuf;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

record PassengerDoorCue(int entityId, BlockPos anchor, boolean platform, boolean opening, long started, float from) implements CustomPacketPayload {
    static final Type<PassengerDoorCue> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("create_real_trains", "diy_door"));
    static final StreamCodec<ByteBuf, PassengerDoorCue> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, PassengerDoorCue::entityId, BlockPos.STREAM_CODEC, PassengerDoorCue::anchor,
        ByteBufCodecs.BOOL, PassengerDoorCue::platform, ByteBufCodecs.BOOL, PassengerDoorCue::opening,
        ByteBufCodecs.VAR_LONG, PassengerDoorCue::started, ByteBufCodecs.FLOAT, PassengerDoorCue::from, PassengerDoorCue::new);
    static Consumer<PassengerDoorCue> client = cue -> {};
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("2").playToClient(TYPE, CODEC, (cue, ctx) -> client.accept(cue));
    }
    static void send(PassengerDoorDrive door, boolean open) {
        var entity = door.entity();
        var cue = new PassengerDoorCue(entity == null ? -1 : entity.getId(), door.anchor(), door.block().platform,
            open,door.motion().getLong("At"),door.motion().getFloat("From"));
        if (entity == null) PacketDistributor.sendToPlayersTrackingChunk(door.level(), new ChunkPos(door.anchor()), cue);
        else PacketDistributor.sendToPlayersTrackingEntity(entity, cue);
    }
}
