package net.createrealtrain;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

/** Low-voltage train line, separate from the traction battery. Charge is in service ticks. */
public final class E235Auxiliary {
    static final int CAPACITY = 30 * 60 * 20;
    public static final int RESERVE_DELAY = 60;
    private static final String CHARGE = "E235AuxiliaryCharge";
    private static final String OUTAGE = "E235AuxiliaryOutage";
    private static final Map<Train,Float> QUEUED = new WeakHashMap<>();

    public enum Supply { NORMAL, RESERVE, DARK }
    private E235Auxiliary() {}

    static int integrate(int charge, boolean live) {
        return Math.clamp(charge + (live ? 4 : -1), 0, CAPACITY);
    }

    public static int charge(Train train) {
        var data = train.carriages.getFirst().leadingBogey().bogeyData;
        return data.contains(CHARGE) ? Math.clamp(data.getInt(CHARGE),0,CAPACITY) : CAPACITY;
    }

    public static Supply supply(Train train) {
        if (Seibu2071.is(train)) return Supply.NORMAL;
        if (charge(train)==0) return Supply.DARK;
        return train.carriages.getFirst().leadingBogey().bogeyData.getInt(OUTAGE) >= RESERVE_DELAY ? Supply.RESERVE : Supply.NORMAL;
    }

    public static void tick(Train train, Level level) {
        if (level.isClientSide || !E235Formation.isStock(train) || Seibu2071.is(train)) return;
        var data = train.carriages.getFirst().leadingBogey().bogeyData;
        E235Power.rememberTravel(train, train.speed);
        E235Emergency.tick(train);
        boolean live = E235Power.energized(train);
        N700S.batteryTick(train,live);
        E235Variant.tick(train,live);
        live |= E235Variant.running(train);
        int last = charge(train), next = integrate(last,live);
        data.putInt(CHARGE,next);
        int outage = live ? 0 : Math.min(RESERVE_DELAY, data.getInt(OUTAGE) + 1);
        data.putInt(OUTAGE,outage);
        if (Shinkansen.is(train)) net.createrealtrain.audio.e5.E5RestoreSignal.tick(train,level,outage);
        if (last!=next && (next%200==0 || next==CAPACITY)) Create.RAILWAYS.markTracksDirty();
        if (QUEUED.containsKey(train)) {
            if (train.navigation.destination==null || train.derailed || train.runtime.paused) QUEUED.remove(train);
            else if (live && !E235Interaction.interlocked(train,level.getGameTime())) {
                play(train,QUEUED.remove(train));
                E235Interaction.holdDepartureUntil(train,level.getGameTime()+20);
            }
        }
    }

    public static void vent(Train train, double pressure) {
        if (train.navigation.destination!=null && !train.runtime.paused) {
            for (var carriage:train.carriages) {
                var car=carriage.anyAvailableEntity();
                if (car==null) continue;
                long now=car.level().getGameTime();
                E235Interaction.secureConsist(train,now,true);
                if (E235Interaction.interlocked(train,now)) {
                    QUEUED.put(train,(float)pressure);
                    return;
                }
                break;
            }
        }
        play(train,(float)pressure);
    }

    private static void play(Train train,float pressure) {
        // A single 16-block radius leaves holes at the gangways on the E5's 32-block pitch.
        // Listen to the closest bogie, sending only one vent event per listener.
        boolean e5 = Shinkansen.is(train);
        var closest = new java.util.HashMap<ServerPlayer,Vec3>();
        for (var carriage : train.carriages) carriage.forEachPresentEntity(car -> {
            var center = E235Layout.point(car.getContraption(),0,.85,0);
            double half = e5 ? E5.BOGEY_SPACING * .5 : 0;
            var front = car.toGlobalVector(center.add(0,0,-half),1);
            var rear = e5 ? car.toGlobalVector(center.add(0,0,half),1) : front;
            for (var player : car.level().players()) {
                var at = e5 && player.distanceToSqr(rear) < player.distanceToSqr(front) ? rear : front;
                if (!(player instanceof ServerPlayer server) || server.distanceToSqr(at) >= 16 * 16) continue;
                var previous = closest.get(server);
                if (previous == null || server.distanceToSqr(at) < server.distanceToSqr(previous))
                    closest.put(server,at);
            }
        });
        closest.forEach((server,at) -> server.connection.send(new ClientboundSoundPacket(
            N700S.is(train) ? E235Sounds.N700S_RELEASE : e5 ? E235Sounds.E5_RELEASE : E235Sounds.E235_BRAKE_RELEASE,SoundSource.NEUTRAL,at.x,at.y,at.z,
            .30f+.46f*pressure,1.06f-.06f*pressure,server.getRandom().nextLong())));
    }
}
