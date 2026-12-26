package net.createrealtrain;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import io.netty.buffer.ByteBuf;
import java.util.Arrays;
import java.util.WeakHashMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Two bits per passenger seat. Both the cushion and the backrest use the same travel. */
public final class N700SSeats {
    private static final String KEY = "CRTN700SSeats";
    private static final int SEATS = 100;
    private static final byte[] UPRIGHT = new byte[SEATS / 4];
    private static final byte[] STILL = new byte[0];
    private static final WeakHashMap<CarriageContraptionEntity, Motion> MOTION = new WeakHashMap<>();
    private static final Motion IDLE = new Motion(UPRIGHT, STILL, 0, 0);

    private N700SSeats() {}

    private static int passengers(int number) {
        if (number == 0) return 0;
        int key = Shinkansen.J + number;
        // The last seat on each control car belongs to the driver.
        return Math.min(SEATS, E235Layout.e5(key).seats.size() - (Shinkansen.cab(key) ? 1 : 0));
    }

    private static int step(byte[] packed, int index) {
        return (packed[index / 4] >>> (2 * (index % 4))) & 3;
    }

    private static byte[] read(CompoundTag data, int count) {
        byte[] packed = data.getByteArray(KEY);
        if (packed.length != UPRIGHT.length || count <= 0) return UPRIGHT;
        if (count < SEATS) {
            // A motor-car item can be reused at a different position in the consist.
            packed = packed.clone();
            for (int i = count; i < SEATS; i++) packed[i / 4] &= ~(3 << (2 * (i % 4)));
        }
        return packed;
    }

    private static void save(CompoundTag data, byte[] packed) {
        if (Arrays.equals(packed, UPRIGHT)) data.remove(KEY);
        else data.putByteArray(KEY, packed.clone());
    }

    public static void pack(Carriage carriage, ItemStack item) {
        int number = N700S.number(carriage);
        if (number == 0) return;
        var packed = read(carriage.leadingBogey().bogeyData, passengers(number));
        if (!Arrays.equals(packed, UPRIGHT))
            CustomData.update(DataComponents.CUSTOM_DATA, item, data -> save(data, packed));
    }

    public static void restore(ItemStack item, CompoundTag bogey) {
        int number = N700S.number(bogey);
        if (number == 0) return;
        var data = item.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        save(bogey, read(data, passengers(number)));
    }

    // 240 travel units fit in one unsigned byte. Three units per tick give exactly
    // 80 ticks full stroke and all four detents are represented without rounding.
    private record Motion(byte[] target, byte[] from, int tick, int returnTicks) {
        float travel(int index, int now, float partial) {
            int end = 80 * step(target, index);
            if (from.length == 0) return end;
            int start = Byte.toUnsignedInt(from[index]);
            float distance = 3f * Math.max(0, (now - tick) + partial);
            return start + Math.clamp(end - start, -distance, distance);
        }

        // Also sent to new trackers partway through a stroke, including a return to 0.
        byte[] starts(byte[] next, int now) {
            byte[] starts = new byte[SEATS];
            boolean moving = false;
            for (int i = 0; i < SEATS; i++) {
                int here = Math.round(travel(i, now, 0));
                starts[i] = (byte) here;
                moving |= here != 80 * step(next, i);
            }
            return moving ? starts : STILL;
        }
    }

    private record Position(int id, byte[] target, byte[] from) implements CustomPacketPayload {
        static final Type<Position> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("create_real_trains", "n700s_seats"));
        static final StreamCodec<ByteBuf, Position> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Position::id, ByteBufCodecs.byteArray(UPRIGHT.length), Position::target,
            ByteBufCodecs.byteArray(SEATS), Position::from, Position::new);
        @Override public Type<Position> type() { return TYPE; }
    }

    public static void packets(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(Position.TYPE, Position.CODEC, (packet, ctx) -> {
            if (ctx.player().level().getEntity(packet.id()) instanceof CarriageContraptionEntity car)
                apply(car, packet);
        });
    }

    private static synchronized void apply(CarriageContraptionEntity car, Position packet) {
        if (packet.target.length != UPRIGHT.length || packet.from.length != 0 && packet.from.length != SEATS) return;
        int max = 0;
        for (byte start : packet.from) max = Math.max(max, Byte.toUnsignedInt(start));
        if (max > 240) return;
        int ticks = Arrays.equals(packet.target, UPRIGHT) ? (max + 2) / 3 : -1;
        MOTION.put(car, ticks == 0 ? IDLE : new Motion(packet.target, packet.from, car.tickCount, ticks));
    }

    private static synchronized Motion state(CarriageContraptionEntity car) {
        Motion motion = MOTION.get(car);
        if (motion != null) return motion;
        var carriage = car.getCarriage();
        int number = N700S.number(carriage);
        if (number == 0) return IDLE;
        var packed = read(carriage.leadingBogey().bogeyData, passengers(number));
        motion = Arrays.equals(packed, UPRIGHT) ? IDLE : new Motion(packed, STILL, 0, -1);
        MOTION.put(car, motion);
        return motion;
    }

    public static boolean active(CarriageContraptionEntity car) {
        var motion = state(car);
        return motion.returnTicks < 0 || car.tickCount - motion.tick < motion.returnTicks;
    }

    public static float recline(CarriageContraptionEntity car, int index, float partialTick) {
        if (index < 0 || index >= SEATS) return 0;
        return state(car).travel(index, car.tickCount, partialTick) / 240f;
    }

    public static void track(CarriageContraptionEntity car, ServerPlayer player) {
        if (N700S.number(car.getCarriage()) == 0) return;
        var motion = state(car);
        PacketDistributor.sendToPlayer(player, new Position(car.getId(), motion.target, motion.starts(motion.target, car.tickCount)));
    }

    public static void adjust(CarriageContraptionEntity car, int index, Player player) {
        if (car.level().isClientSide || index < 0 || index >= passengers(N700S.number(car.getCarriage()))
                || car.getContraption() == null || !E5Riding.available(car, player, index)) return;
        var motion = state(car);
        byte[] next = motion.target.clone();
        int step = (step(next, index) + 1) & 3;
        int shift = 2 * (index % 4);
        next[index / 4] = (byte) ((next[index / 4] & ~(3 << shift)) | (step << shift));
        var packet = new Position(car.getId(), next, motion.starts(next, car.tickCount));
        apply(car, packet);
        save(car.getCarriage().leadingBogey().bogeyData, next);
        Create.RAILWAYS.markTracksDirty();
        PacketDistributor.sendToPlayersTrackingEntity(car, packet);
        player.displayClientMessage(Component.translatable("message.create_real_trains.n700s_seat", step), true);
    }
}
