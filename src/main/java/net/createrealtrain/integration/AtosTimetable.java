package net.createrealtrain.integration;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.station.GlobalStation;
import de.mrjulsen.crn.api.core.RailwayBackendApi;
import de.mrjulsen.mcdragonlib.util.time.DLTime;
import de.mrjulsen.mcdragonlib.util.time.DLTimeOfDay;
import de.mrjulsen.mcdragonlib.util.time.VanillaTimeSystem;
import net.createtraincontrol.lcd.compat.RailwaysNavigator;
import net.createtraincontrol.train.dispatch.DispatchPlans;
import net.createtraincontrol.train.dispatch.LineDispatch;
import net.createrealtrain.integration.AtosScript.Greeting;
import net.createrealtrain.integration.AtosScript.Profile;
import net.minecraft.server.MinecraftServer;

import java.util.Locale;

/** The same clock and scheduled departure as the CTCS station board. */
final class AtosTimetable {
    private AtosTimetable() {}

    static Profile at(Profile profile, int hour) {
        if (profile.greeting() != Greeting.AUTO) return profile;
        return profile.withGreeting(hour >= 4 && hour < 10 ? Greeting.MORNING : Greeting.STANDARD);
    }

    static Profile now(Profile profile, MinecraftServer server) {
        var clock = RailwaysNavigator.clock();
        int hour = clock == null ? (int)(Math.floorMod(server.overworld().getDayTime() + 6000, 24000) / 1000) : clock.hour();
        return at(profile, hour);
    }

    static String departure(Train train, GlobalStation station) {
        int entry = train.runtime.currentEntry;
        if (train.runtime.getSchedule() == null || DispatchPlans.arrivalOnly(train, entry)
                || DispatchPlans.technicalStop(train, entry)) return "";
        try {
            var journey = RailwayBackendApi.getJourney(train.id).orElse(null);
            if (journey == null) return "";
            for (var stop : journey.stops()) {
                if (stop.entryIndex() != entry || !stop.scheduled().isKnown()) continue;
                if (!station.name.equals(stop.station().name()) && !station.name.equals(stop.scheduledStation().name())
                        && !station.name.equals(stop.stationFilter())) continue;
                long ticks = LineDispatch.boardDeparture(train, entry, stop.scheduled().arrival(),
                    stop.scheduled().departure(), false, RailwayBackendApi.getCurrentTime());
                if (ticks < 0) return "";
                var system = DLTime.defaultTimeSystem();
                var time = new DLTimeOfDay(DLTime.fromGameTicks(ticks, VanillaTimeSystem.INSTANCE), system);
                return String.format(Locale.ROOT, "%02d:%02d", (int)time.getHourOfDay(system), (int)time.getMinuteOfHour(system));
            }
        } catch (RuntimeException | LinkageError missing) {
            com.mojang.logging.LogUtils.getLogger().debug("No timetable for {}", train.id, missing);
        }
        return "";
    }
}
