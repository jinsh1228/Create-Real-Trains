package net.createrealtrain.platform;

import com.simibubi.create.content.decoration.slidingDoor.DoorControl;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import net.createrealtrain.E235Formation;
import net.createrealtrain.E235Interaction;
import net.createrealtrain.E235Layout;
import net.createrealtrain.Shinkansen;
import net.createtraincontrol.lcd.train.StationDoors;
import net.createtraincontrol.train.TrainBrakeRelease;
import net.createtraincontrol.train.dispatch.DispatchPlans;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Send a single command per stop or control change, so a manual close stays closed. */
public final class StationPassengerDoors {
    private record Call(UUID station, DoorControl mode) {}
    private static final Map<CarriageContraptionEntity, Call> calls = new WeakHashMap<>();

    private StationPassengerDoors() {}

    public static void tick(Train train, Level level) {
        if (!(level instanceof ServerLevel server) || !E235Formation.isStock(train)) return;
        var station = train.getCurrentStation();
        if (station == null && !train.derailed && train.speed == 0 && net.createrealtrain.Shinkansen.is(train)
                && TrainBrakeRelease.doors(train) > 0) {
            // The driver's key also operates the prefab doors between stations. Keep checking for
            // carriages becoming visible, without replaying the stroke on an already served car.
            var key = new Call(null, DoorControl.ALL);
            for (var carriage : train.carriages) carriage.forEachPresentEntity(car -> {
                if (!key.equals(calls.put(car, key))) apply(car, key.mode);
            });
            return;
        }
        if (station == null || train.derailed || train.speed != 0) {
            for (var carriage : train.carriages) carriage.forEachPresentEntity(car -> {
                // A manual door command while parked away from a station must remain in effect.
                var previous = calls.remove(car);
                if (previous != null && (train.speed != 0 || previous.station == null) && !train.derailed)
                    E235Interaction.setPassengerDoors(car, 0);
            });
            return;
        }
        serve(train, server, station, !DispatchPlans.atTechnicalStop(train) && TrainBrakeRelease.doors(train) >= 0);
    }

    static void serve(Train train, ServerLevel server, GlobalStation station, boolean permitted) {
        var id = station.getId();
        var mode = DoorControl.NONE;
        if (permitted) {
            var dimension = station.getBlockEntityDimension();
            var world = dimension == null ? null : server.getServer().getLevel(dimension);
            var pos = station.getBlockEntityPos();
            if (world != null && pos != null && world.isLoaded(pos)) {
                if (world.getBlockEntity(pos) instanceof StationBlockEntity block)
                    mode = block.doorControls.mode;
            } else {
                var cached = StationDoors.get(server.getServer()).mode(id);
                if (cached != null) mode = cached;
            }
        }
        var call = new Call(id, mode);
        for (var carriage : train.carriages) carriage.forEachPresentEntity(car -> {
            if (!call.equals(calls.put(car, call))) apply(car, call.mode);
        });
    }

    static void apply(CarriageContraptionEntity car, DoorControl mode) {
        if (!(car.level() instanceof ServerLevel level) || !E235Layout.isCar(car.getContraption())) return;
        var mid = PlatformDoors.carPoint(car, 0, 2, 0);
        int requested = 0;
        for (int side = -1; side <= 1; side += 2) {
            int first = side < 0 ? 0 : 4;
            var outward = PlatformDoors.carPoint(car, side, 2, 0).subtract(mid);
            var direction = Direction.getNearest(outward.x, 0, outward.z);
            if (!mode.matches(direction) || !clear(level, car, side, first)) continue;
            int key = Shinkansen.number(car.getContraption());
            if (key == 0) requested |= 15 << first;
            else for (int i = 0; i < Shinkansen.doorPairs(key); i++) {
                int id = first + i;
                if (openingClear(level, car, direction, id)) requested |= 1 << id;
            }
        }
        E235Interaction.setPassengerDoors(car, requested);
    }

    // This runs only on a new station call or changed door command. An unprotected
    // doorway remains usable. A gate in the path must align with that exact door.
    private static boolean openingClear(ServerLevel level, CarriageContraptionEntity car, Direction outward, int id) {
        var point = PlatformDoors.carPoint(car, 0, 2, E235Layout.passengerDoorZ(car.getContraption(), id));
        var projected = BlockPos.containing(point.add(0, .5, 0)).relative(outward, 3);
        for (int offset = -1; offset <= 1; offset++) {
            var pos = projected.relative(outward.getClockWise(), offset);
            if (!level.hasChunkAt(pos)) return false;
            for (int dy = 0; dy <= 1; dy++) {
                var at = pos.above(dy);
                var state = level.getBlockState(at);
                if (!(state.getBlock() instanceof ShinkansenGateBlock)) continue;
                var gate = ShinkansenGateBlock.controller(level, at, state);
                if (gate == null) return false;
                var dock = ShinkansenGateLink.find(level, gate);
                return dock != null && dock.car() == car && dock.door() == id;
            }
        }
        return true;
    }

    private static boolean clear(ServerLevel level, CarriageContraptionEntity car, int side, int first) {
        // Probe the whole bank, including off-centre stops and a one-block height error.
        var center = PlatformDoors.platformAnchor(car, side);
        var along = PlatformDoors.rear(car);
        int half = net.createrealtrain.Shinkansen.number(car.getContraption()) != 0 ? 16
                : E235Layout.isUniform(car.getContraption()) ? 12 : 17;
        for (int n = 0; n <= 2 * half; n++) {
            int i = (n % 2 == 0) ? n / 2 : -(n + 1) / 2;
            var pos = center.relative(along, i);
            if (!level.isLoaded(pos)) return false;
            for (int dy = 0; dy <= 1; dy++) {
                var at = pos.above(dy);
                var state = level.getBlockState(at);
                if (!(state.getBlock() instanceof GateBlock)) continue;
                var anchor = GateBlock.anchor(at, state);
                return level.isLoaded(anchor) && level.getBlockEntity(anchor) instanceof GateBank bank
                    && bank.aligns(level, car, first);
            }
        }
        return true;
    }
}
