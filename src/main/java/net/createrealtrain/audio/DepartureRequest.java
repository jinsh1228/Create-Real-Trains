package net.createrealtrain.audio;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.createrealtrain.E235Formation;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E235Sounds;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** A crew button, independent of the doors, departure interlock and platform obstruction warning. */
public record DepartureRequest(int entity, int line) implements CustomPacketPayload {
    private static final Type<DepartureRequest> TYPE = new Type<>(
        ResourceLocation.fromNamespaceAndPath("create_real_trains","departure_pa"));
    private static final StreamCodec<ByteBuf,DepartureRequest> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT,DepartureRequest::entity,ByteBufCodecs.VAR_INT,DepartureRequest::line,DepartureRequest::new);
    private static final Map<Train,Long> BUSY = new WeakHashMap<>();
    @Override public Type<DepartureRequest> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE,CODEC,(packet,ctx) -> {
            if (ctx.player() instanceof ServerPlayer crew) packet.play(crew);
        });
    }

    public static boolean canUse(Player crew, CarriageContraptionEntity cab) {
        return inCab(crew,cab) && Math.abs(cab.getCarriage().train.speed) <= .00001;
    }

    public static boolean inCab(Player crew, CarriageContraptionEntity cab) {
        if (crew.isSpectator() || cab.getCarriage() == null || !cab.isAlive()
                || crew.distanceToSqr(cab) > 32*32) return false;
        var train = cab.getCarriage().train;
        var body = cab.getContraption();
        if (body == null || !E235Formation.isE235(train) || E235Layout.isCoach(body)
                || train.derailed) return false;
        // A guard can sit in the rear cab without taking the driver's controls.
        boolean operator = cab.getControllingPlayer().filter(crew.getUUID()::equals).isPresent();
        boolean seated = crew.getVehicle() == cab && !body.getSeats().isEmpty()
            && body.getSeats().getLast().equals(body.getSeatOf(crew.getUUID()));
        return operator || seated;
    }

    private void play(ServerPlayer crew) {
        // Keep the wire format, but reject the former platform key from 0.4.11 clients.
        if (line != 0
                || !(crew.level().getEntity(entity) instanceof CarriageContraptionEntity cab)
                || !canUse(crew,cab)) return;
        var train = cab.getCarriage().train;
        long tick = crew.level().getGameTime();
        if (tick < BUSY.getOrDefault(train,Long.MIN_VALUE)) return;
        BUSY.put(train,tick + 70);

        // Nearby exterior speakers overlap on a long train. Send each listener only the nearest one.
        var closest = new HashMap<ServerPlayer,Vec3>();
        for (var carriage : train.carriages) carriage.forEachPresentEntity(car -> {
            var shell = car.getContraption();
            if (shell == null || !E235Layout.isCar(shell)) return;
            for (int i=0;i<4;i++) {
                int door = (i/2)*4 + (i%2)*3;
                var at = car.toGlobalVector(E235Layout.point(shell,door < 4 ? -2.56 : 2.56,5.46,
                    E235Layout.passengerDoorZ(shell,door)),1);
                for (var player : car.level().players()) {
                    if (!(player instanceof ServerPlayer listener) || listener.distanceToSqr(at)>=16*16) continue;
                    var prev = closest.get(listener);
                    if (prev == null || listener.distanceToSqr(at)<listener.distanceToSqr(prev)) closest.put(listener,at);
                }
            }
        });
        closest.forEach((listener,pos) -> listener.connection.send(new ClientboundSoundPacket(
            E235Sounds.DEPARTURE_JA,SoundSource.BLOCKS,pos.x,pos.y,pos.z,.92f,1f,listener.getRandom().nextLong())));
    }
}
