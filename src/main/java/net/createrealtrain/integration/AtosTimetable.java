package net.createrealtrain.integration;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.station.GlobalStation;
import net.createtraincontrol.timetable.Timetable;
import net.createtraincontrol.train.dispatch.DispatchPlans;
import net.createtraincontrol.train.dispatch.LineDispatch;
import net.createrealtrain.integration.AtosScript.Greeting;
import net.createrealtrain.integration.AtosScript.Profile;
import net.minecraft.server.MinecraftServer;

/** The same clock and scheduled departure as the CTCS station board. */
final class AtosTimetable {
    private AtosTimetable() {}

    static Profile at(Profile profile, int hour) {
        if (profile.greeting() != Greeting.AUTO) return profile;
        return profile.withGreeting(hour >= 4 && hour < 10 ? Greeting.MORNING : Greeting.STANDARD);
    }

    static Profile now(Profile profile, MinecraftServer server) {
        int hour = Math.floorMod(server.overworld().getDayTime() + 6000, 24000) / 1000;
        return at(profile, hour);
    }

    static String departure(Train train, GlobalStation station) {
        int entry = train.runtime.currentEntry;
        if (train.runtime.getSchedule() == null || !net.createtraincontrol.train.dispatch.RailServices.passenger(train.id, entry)
            || DispatchPlans.arrivalOnly(train, entry)
            || DispatchPlans.technicalStop(train, entry)) return "";
        for (var visit : Timetable.visits(station.name)) {
            var stop = visit.stop();
            if (!visit.train().trainId().equals(train.id) || stop.entryIndex() != entry
                || !stop.scheduled().isKnown() || visit.train().cancelled() || stop.station().hidden()) continue;
            long ticks = LineDispatch.boardDeparture(train, entry, stop.scheduled().arrival(),
                stop.scheduled().departure(), false, Timetable.now());
            return ticks < 0 ? "" : Timetable.clock(ticks);
        }
        return "";
    }
}
