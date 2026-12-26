package net.createtraincontrol.lcd.compat;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.station.GlobalStation;
import de.mrjulsen.crn.api.core.RailwayBackendApi;
import de.mrjulsen.mcdragonlib.util.time.DLTime;
import de.mrjulsen.mcdragonlib.util.time.DLTimeOfDay;
import de.mrjulsen.mcdragonlib.util.time.VanillaTimeSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.createtraincontrol.train.dispatch.DispatchPlans;
import net.createtraincontrol.train.dispatch.LineDispatch;

/** Load only after Mods.NAVIGATOR. Keep the optional time API out of the vehicle and ATOS classes. */
public final class PassengerNavigator {
    public record Report(UUID train, String line, int minutes, String cause) { }

    private PassengerNavigator() { }

    public static int minutes(long ticks) {
        // Same clock and time system as the Navigator / CTCS time shown in the header.
        double value=DLTime.fromGameTicks(ticks,VanillaTimeSystem.INSTANCE)
            .toGameMinutes(DLTime.defaultTimeSystem());
        return (int)Math.clamp(Math.round(value),0,1440);
    }

    public static List<Report> reports() {
        if (!RailwayBackendApi.isActive()) return List.of();
        List<Report> reports=new ArrayList<>();
        for (var report:RailwayBackendApi.getDisruptions()) {
            // A single cancelled run does not imply a line-wide suspension.
            if (!report.delayed() || report.cancelled() || report.currentDelay()<=0) continue;
            String line=RailwayBackendApi.getTrain(report.trainId()).filter(t->t.hasLine())
                .map(t->t.line().name()).orElse("");
            var cause=report.primaryCause().map(c->c.causeId())
                .filter(id->id.getNamespace().equals("createrailwaysnavigator"))
                .map(id->id.getPath()).orElse("");
            reports.add(new Report(report.trainId(),line,minutes(report.currentDelay()),cause));
        }
        return List.copyOf(reports);
    }

    public static String departure(Train train, GlobalStation station) {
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
