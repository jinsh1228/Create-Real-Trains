package net.createtraincontrol.lcd.train;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import net.createtraincontrol.timetable.Timetable;
import net.createtraincontrol.train.dispatch.RailServices;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Passenger-facing subset of the common timetable, shared by station announcements and vehicle displays. */
public final class PassengerData {
    private PassengerData() {}

    public static JsonObject train(UUID trainId) {
        var result = new JsonObject();
        result.add("service", JsonNull.INSTANCE);
        result.add("line", JsonNull.INSTANCE);
        result.add("destination", JsonNull.INSTANCE);
        var train = Timetable.train(trainId).orElse(null);
        if (train == null) return result;
        var category = train.category();
        var line = train.line();
        var configured = RailServices.sign(trainId);
        if (configured == null) configured = RailServices.upcoming(trainId, -1, category.id(), line.id());

        if (configured != null && configured.id() != null) {
            result.add("service", service(configured.id(), configured.name(), 0xff000000 | configured.color()));
        } else if (category.isKnown()) {
            result.add("service", service(category.id(), category.name(), category.color()));
        }
        if (line.isKnown()) {
            var value = new JsonObject();
            value.addProperty("id", line.id().toString());
            value.addProperty("name", line.name());
            value.addProperty("color", color(line.color()));
            result.add("line", value);
        }
        var destination = train.destination();
        if (configured != null && !configured.destination().isEmpty()) {
            destination = Timetable.Station.of(configured.destination());
        }
        if (destination.isKnown() && !destination.hidden()) {
            var value = new JsonObject();
            value.addProperty("name", destination.name());
            value.addProperty("label", destination.displayName());
            value.addProperty("platform", destination.platform().isBlank() ? null : destination.platform());
            value.addProperty("custom", false);
            result.add("destination", value);
        }
        return result;
    }

    private static JsonObject service(UUID id, String name, int argb) {
        var value = new JsonObject();
        value.addProperty("source", "create_real_trains");
        value.addProperty("id", id.toString());
        value.addProperty("name", name);
        value.addProperty("color", color(argb));
        return value;
    }

    /** Indexed by the Create entry so repeated stops on different legs stay distinct. */
    static Map<Integer, Integer> sectionColors(UUID trainId) {
        var journey = Timetable.journey(trainId).orElse(null);
        if (journey == null) return Map.of();
        var colors = new HashMap<Integer, Integer>();
        for (var stop : journey.stops()) {
            if (stop.line().isKnown() && stop.line().color() >>> 24 != 0) {
                colors.put(stop.entryIndex(), stop.line().color());
            }
        }
        return colors;
    }

    /** Convert ARGB to CSS #rrggbbaa. Transparent denotes an unconfigured colour. */
    static String color(int argb) {
        return argb >>> 24 == 0 ? null : String.format(Locale.ROOT, "#%08x", Integer.rotateLeft(argb, 8));
    }
}
