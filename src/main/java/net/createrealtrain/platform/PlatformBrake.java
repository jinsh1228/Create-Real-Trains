package net.createrealtrain.platform;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.station.GlobalStation;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.createrealtrain.CabProtection;
import net.createtraincontrol.train.MasconNotch;
import net.createtraincontrol.train.TrainBraking;
import net.createtraincontrol.train.TrainMascon;
import net.createtraincontrol.train.TrainTraction;
import net.minecraft.world.phys.Vec3;

/** Follow the actual track towards a bound station, including a manually driven or passing train. */
public final class PlatformBrake {
    private static final Map<Train, UUID> held = Collections.synchronizedMap(new WeakHashMap<>());
    static void clear() { held.clear(); CabProtection.clear(); }
    static void releaseMissing(Set<UUID> active) {
        synchronized (held) { held.values().removeIf(id -> !active.contains(id)); }
    }
    public static boolean active(Train train) {
        if (CabProtection.active(train)) return true;
        if (AlarmState.stations().isEmpty()) return false;
        UUID id = held.get(train);
        return id != null && AlarmState.stations().contains(id);
    }
    public static boolean stationAlarm(UUID station) {
        return station != null && AlarmState.stations().contains(station);
    }
    static double reach(double speed, double deceleration) {
        // Game units are blocks per tick. Leave an 80-block margin on top of the braking distance.
        return Math.clamp(80 + speed * speed / (2 * Math.max(.0001,deceleration)), 256, 2048);
    }
    public static void survey(Train train) {
        CabProtection.survey(train);
        var alarms = AlarmState.stations();
        if (alarms.isEmpty()) return;
        if (train.derailed) { held.remove(train); return; }
        if (active(train)) return;
        held.remove(train);
        UUID at = ahead(train,alarms);
        if (at != null) held.put(train,at);
    }
    static UUID ahead(Train train, Set<UUID> alarms) {
        if (train.currentStation != null && alarms.contains(train.currentStation)) return train.currentStation;
        double range = reach(train.speed,TrainBraking.rate(train,MasconNotch.brake(MasconNotch.EMERGENCY)));
        var nav = train.navigation;
        boolean planned = nav.destination != null;
        double heading = Math.signum(train.speed);
        if (heading == 0) heading = planned ? (nav.destinationBehindTrain ? -1 : 1) : TrainMascon.facing(train);
        if (planned && (heading < 0) == nav.destinationBehindTrain) {
            if (alarms.contains(nav.destination.id) && nav.distanceToDestination >= 0 && nav.distanceToDestination <= range)
                return nav.destination.id;
            range = Math.min(range,nav.distanceToDestination);
        }
        if (heading == 0 || train.graph == null || train.carriages.isEmpty() || !(range > 0)) return null;
        var front = heading > 0 ? train.carriages.getFirst().getLeadingPoint() : train.carriages.getLast().getTrailingPoint();
        if (front == null || front.edge == null) return null;
        var scout = new TravellingPoint();
        scout.node1 = front.node1;
        scout.node2 = front.node2;
        scout.edge = front.edge;
        scout.position = front.position;
        scout.upsideDown = front.upsideDown;
        var selector = planned ? nav.controlSignalScout() : scout.steer(train.manualSteer, new Vec3(0,1,0));
        UUID[] hit = {null};
        double limit = range;
        scout.travel(train.graph, heading * limit, selector, (distance, edge) -> {
            if (distance > limit) return true;
            if (edge.getFirst() instanceof GlobalStation station && station.canApproachFrom(edge.getSecond().getSecond())
                    && alarms.contains(station.id)) {
                hit[0] = station.id;
                return true;
            }
            return false;
        });
        return hit[0];
    }
    public static void apply(Train train, double before) {
        if (!active(train)) return;
        train.targetSpeed = 0;
        if (train.speedBeforeStall != null) train.speedBeforeStall = 0d;
        var state = TrainTraction.state(train);
        double demand = MasconNotch.EMERGENCY_KMH_S;
        if (state != null) state.air.blend(demand,true,0,TrainTraction.currentTick());
        double rate = TrainBraking.rate(train, MasconNotch.brake(MasconNotch.EMERGENCY));
        // A stronger existing stop wins. Throttle and navigation cannot creep past a held stop.
        double limit = Math.max(0,Math.abs(before) - Math.max(.0001,rate));
        train.speed = before * train.speed <= 0 ? 0 : Math.copySign(Math.min(limit,Math.abs(train.speed)),before);
    }
    private PlatformBrake() {}
}
