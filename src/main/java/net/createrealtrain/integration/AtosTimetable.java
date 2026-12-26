package net.createrealtrain.integration;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.station.GlobalStation;
import net.createtraincontrol.compat.Mods;
import net.createtraincontrol.lcd.compat.PassengerNavigator;
import net.createtraincontrol.lcd.compat.RailwaysNavigator;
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
        var clock = RailwaysNavigator.clock();
        int hour = clock == null ? (int)(Math.floorMod(server.overworld().getDayTime() + 6000, 24000) / 1000) : clock.hour();
        return at(profile, hour);
    }

    static String departure(Train train, GlobalStation station) {
        return Mods.NAVIGATOR ? PassengerNavigator.departure(train, station) : "";
    }
}
