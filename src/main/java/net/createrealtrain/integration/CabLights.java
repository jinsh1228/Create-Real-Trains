package net.createrealtrain.integration;

import com.simibubi.create.content.trains.entity.Train;

/** Exterior cab signals retain the travel direction while the train is standing. */
public enum CabLights {
    OFF, HEAD, TAIL;

    private static final String LAST_DIRECTION = "E235LightsBackwards";

    static boolean backwards(Train train) {
        var memory = train.carriages.getFirst().leadingBogey().bogeyData;
        boolean backwards;
        if (Math.abs(train.speed) > 1e-5) backwards = train.speed < 0;
        else if (train.navigation.destination != null) backwards = train.navigation.destinationBehindTrain;
        else if (Math.abs(train.targetSpeed) > 1e-5) backwards = train.targetSpeed < 0;
        else return memory != null && memory.contains(LAST_DIRECTION) ? memory.getBoolean(LAST_DIRECTION) : train.currentlyBackwards;
        if (memory != null && (!memory.contains(LAST_DIRECTION) || memory.getBoolean(LAST_DIRECTION) != backwards)) {
            memory.putBoolean(LAST_DIRECTION, backwards);
        }
        return backwards;
    }

    static CabLights forCab(boolean coach, boolean reversedCab, boolean first, boolean last, boolean backwards) {
        if (coach || !(reversedCab ? last : first)) return OFF;
        return backwards == reversedCab ? HEAD : TAIL;
    }
}
