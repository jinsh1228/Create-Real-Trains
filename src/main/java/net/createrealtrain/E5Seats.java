package net.createrealtrain;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import io.netty.buffer.ByteBuf;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Two bits per seat in E514, with local, interruptible electric travel. */
public final class E5Seats {
    private static final String KEY = "CRTGranClassSeats";
    private static final int SEATS = 18;
    private static final float STROKE = 80;
    private static final WeakHashMap<CarriageContraptionEntity, Motion> MOVING = new WeakHashMap<>();

    private record Motion(float[] from, long target, int tick) {
        float angle(int index, float time) {
            float start = from[index];
            float end = ((target >>> (2 * index)) & 3) / 3f;
            float stroke = Math.max(0, time - tick) / STROKE;
            return start + Math.clamp(end - start, -stroke, stroke);
        }
    }

    private record Position(int id, long seats, boolean instant) implements CustomPacketPayload {
        static final Type<Position> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("create_real_trains", "granclass"));
        static final StreamCodec<ByteBuf, Position> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Position::id, ByteBufCodecs.VAR_LONG, Position::seats,
            ByteBufCodecs.BOOL, Position::instant, Position::new);
        @Override public Type<Position> type() { return TYPE; }
    }

    private E5Seats() {}

    static void packets(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(Position.TYPE, Position.CODEC, (packet, ctx) -> {
            if (ctx.player().level().getEntity(packet.id()) instanceof CarriageContraptionEntity car) {
                move(car, packet.seats(), packet.instant());
            }
        });
    }

    private static synchronized void move(CarriageContraptionEntity car, long seats, boolean instant) {
        float[] from = new float[SEATS];
        for (int i = 0; i < SEATS; i++) {
            from[i] = instant ? ((seats >>> (i * 2)) & 3) / 3f : recline(car, i, 0);
        }
        MOVING.put(car, new Motion(from, seats, car.tickCount));
    }

    public static synchronized float recline(CarriageContraptionEntity car, int index, float partialTick) {
        if (index < 0 || index >= SEATS || car.getCarriage() == null) {
            return 0;
        }
        Motion motion = MOVING.get(car);
        if (motion != null) {
            return motion.angle(index, car.tickCount + partialTick);
        }
        return ((car.getCarriage().leadingBogey().bogeyData.getLong(KEY) >>> (index * 2)) & 3) / 3f;
    }

    static void track(CarriageContraptionEntity car, ServerPlayer player) {
        if (E5.number(car.getContraption()) == 10 && car.getCarriage() != null) {
            long seats = car.getCarriage().leadingBogey().bogeyData.getLong(KEY);
            PacketDistributor.sendToPlayer(player, new Position(car.getId(), seats, true));
        }
    }

    static void adjust(CarriageContraptionEntity car, int index, Player player) {
        if (index < 0 || index >= SEATS || car.getCarriage() == null || E5.number(car.getCarriage()) != 10) {
            return;
        }
        var seat = car.getContraption().getSeats().get(index);
        for (var rider : car.getPassengers()) {
            if (rider != player && seat.equals(car.getContraption().getSeatOf(rider.getUUID()))) {
                return;
            }
        }
        var data = car.getCarriage().leadingBogey().bogeyData;
        long current = data.getLong(KEY);
        int shift = index * 2;
        long step = ((current >>> shift) + 1) & 3;
        long next = (current & ~(3L << shift)) | (step << shift);
        move(car, next, false);
        data.putLong(KEY, next);
        Create.RAILWAYS.markTracksDirty();
        PacketDistributor.sendToPlayersTrackingEntity(car, new Position(car.getId(), next, false));
        player.displayClientMessage(Component.translatable("message.create_real_trains.granclass_seat", Math.round(8.7f + 12.1f * step)), true);
    }
}
