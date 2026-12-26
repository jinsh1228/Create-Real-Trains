package net.createtraincontrol.train.dispatch;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import net.createtraincontrol.timetable.Timetable;
import net.createtraincontrol.train.TrainBrakeRelease;
import net.createtraincontrol.train.TrainBraking;
import net.createtraincontrol.train.TrainMascon;
import net.createtraincontrol.train.TrainTraction;

/** Station times can hold a scheduled departure or cut traction. They never raise a speed request. */
public final class ScheduledDriving {
    private ScheduledDriving() {}

    private static boolean automatic(Train train) {
        return !train.manualTick && !train.derailed && train.runtime.schedule != null
            && !train.runtime.paused && !train.runtime.completed && !TrainTraction.clientSide(train)
            && TrainMascon.session(train) == null && Timetable.timed(train.id);
    }

    /** During POST_TRANSIT the runtime still points at this station. During booking and
     * navigation the same platform belongs to the preceding destination, skipping markers. */
    private static int origin(Train train) {
        var runtime = train.runtime;
        var schedule = runtime.schedule;
        if (runtime.state == ScheduleRuntime.State.POST_TRANSIT) return runtime.currentEntry;
        int cursor = runtime.currentEntry;
        if (cursor < 0 || cursor > schedule.entries.size()) return -1;
        for (int i = 0; i < schedule.entries.size(); i++) {
            if (--cursor < 0) {
                if (!schedule.cyclic) return -1;
                cursor = schedule.entries.size() - 1;
            }
            if (schedule.entries.get(cursor).instruction instanceof DestinationInstruction) return cursor;
        }
        return -1;
    }

    static long departure(Train train) {
        if (train.currentStation == null || Math.abs(train.speed) > 1e-4 || !automatic(train)) return -1;
        int entry = origin(train);
        if (entry < 0 || entry >= train.runtime.schedule.entries.size()) return -1;
        var times = Timetable.scheduled(train.id, entry).orElse(null);
        if (times == null || !times.isKnown()) return -1;
        var actual = DispatchPlans.actualStopAt(train, entry);
        if (actual != null) return actual.equals(train.currentStation) ? times.departure() : -1;
        var station = train.getCurrentStation();
        if (station == null || !(train.runtime.schedule.entries.get(entry).instruction instanceof DestinationInstruction destination)
                || !RailServices.allows(destination, station.name)) return -1;
        return times.departure();
    }

    /** Leave the platform open until there is just enough time to play the announcement,
     * close the doors and release the brake. Signal and single-track admission still follow. */
    static boolean beforeBooking(Train train, long now) {
        long due = departure(train);
        if (due <= now) return false;
        int entry = train.runtime.currentEntry;
        return entry >= 0 && entry < train.runtime.schedule.entries.size()
            && train.runtime.schedule.entries.get(entry).instruction instanceof DestinationInstruction
            && due - now > TrainBrakeRelease.sequenceTicks(train);
    }

    /** Final check after the actual door and brake sequence, including a shortened announcement. */
    public static boolean beforeLeaving(Train train, long now) {
        return departure(train) > now;
    }

    /** Show only explicitly set times. The selected train may be standing at the origin even
     * when Create has advanced its cursor to the next destination to book a path. */
    public static DispatchPanel.Timing timing(Train train, long now, boolean held) {
        if (train == null || train.runtime.schedule == null || !Timetable.timed(train.id)) return DispatchPanel.Timing.NONE;
        // Follow the same stop as the board, also while finishing the door sequence.
        var stop = Timetable.journey(train.id).flatMap(Timetable.Journey::currentStop).orElse(null);
        if (stop == null) return DispatchPanel.Timing.NONE;
        var times = Timetable.scheduled(train.id, stop.entryIndex()).orElse(null);
        if (times == null || !times.isKnown()) return DispatchPanel.Timing.NONE;
        boolean originShown = train.currentStation != null && stop.entryIndex() == origin(train);
        boolean driving = !held && automatic(train) && train.navigation.waitingForSignal == null;
        boolean waiting = driving && originShown && times.departure() > now
            && (train.runtime.state == ScheduleRuntime.State.PRE_TRANSIT && beforeBooking(train, now)
                || TrainBrakeRelease.sequenceLeft(train) == 0 && beforeLeaving(train, now));
        var state = TrainTraction.state(train);
        boolean coasting = driving && train.currentStation == null && train.navigation.destination != null
            && state != null && state.coastSequence == state.controlSequence && state.coastArrival == times.arrival()
            && !state.protection.braking() && !TrainMascon.emergency(train) && Math.abs(train.speed) > 1e-4;
        long delay = Timetable.delay(train.id);
        if (originShown) delay = Math.max(delay, now - times.departure());
        return new DispatchPanel.Timing(Timetable.clock(times.arrival()), Timetable.clock(times.departure()),
            Math.clamp(delay / LineDispatch.TICKS, 0, Integer.MAX_VALUE), coasting, waiting);
    }

    /** ETA at the present speed followed by a service stop. Hysteresis keeps a nearly
     * punctual train from alternating coasting and power on consecutive ticks. */
    static boolean canCoast(double speed, double cap, double distance, double braking, long remaining, boolean already) {
        if (!(speed * cap > 0) || !Double.isFinite(cap) || Math.abs(speed) > Math.abs(cap) || !Double.isFinite(distance)
                || !(braking > 0) || !Double.isFinite(braking) || remaining <= 0) return false;
        double v = Math.abs(speed);
        if (v < (already ? 15 : 22) / 72d) return false;
        double stopping = v * v / (2 * braking);
        if (distance <= Math.max(48, stopping + 2 * LineDispatch.TICKS * v)) return false;
        double running = (distance - stopping) / v + v / braking;
        return remaining - running > (already ? 2 : 5) * LineDispatch.TICKS;
    }

    static double coastSpeed(double speed, double cap, double drag) {
        return Math.copySign(Math.clamp(Math.abs(speed) - drag, 0, Math.abs(cap)), speed);
    }

    /** Invoked after signal, speed pattern and spacing regulation. Return to normal Create
     * control when slack runs out, leaving acceleration and braking to the traction model. */
    public static boolean coast(Train train, double cap) {
        if (!automatic(train)) return false;
        var nav = train.navigation;
        var state = TrainTraction.state(train);
        int entry = train.runtime.currentEntry;
        var times = Timetable.scheduled(train.id, entry).orElse(null);
        if (state == null || !TrainTraction.managed(train) || train.currentStation != null || nav.destination == null
                || nav.waitingForSignal != null || state.protection.braking() || TrainMascon.emergency(train)
                || train.carriageWaitingForChunks != -1 || train.speedBeforeStall != null
                || times == null || !times.isKnown() || entry < 0 || entry >= train.runtime.schedule.entries.size()
                || !(train.runtime.schedule.entries.get(entry).instruction instanceof DestinationInstruction)) {
            return false;
        }
        boolean already = state.coastSequence == state.controlSequence && state.coastArrival == times.arrival();
        if (!canCoast(train.speed, cap, nav.distanceToDestination, TrainBraking.planned(train),
                times.arrival() - Timetable.now(), already)) {
            return false;
        }
        state.coastSequence = state.controlSequence + 1;
        state.coastArrival = times.arrival();
        state.demandUntil = TrainTraction.currentTick() - 1;
        state.stationCreep = false;
        train.speed = coastSpeed(train.speed, cap, TrainBraking.coasting(train));
        return true;
    }
}
