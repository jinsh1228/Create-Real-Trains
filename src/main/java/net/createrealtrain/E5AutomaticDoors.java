package net.createrealtrain;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Sensors operate on the train, in local coordinates, including the E514 at the far end. */
final class E5AutomaticDoors {
    private static final Map<CarriageContraptionEntity, long[]> LAST = new WeakHashMap<>();
    static final int HOLD = 34;

    private E5AutomaticDoors() {}

    static void request(CarriageContraptionEntity car, int id) {
        LAST.computeIfAbsent(car, unused -> new long[5])[id - 10] = car.level().getGameTime() + HOLD;
        E235Interaction.setDoor(car, id, true);
    }

    static boolean senses(int number, int door, double x, double y, double z) {
        if (y < 1.42 || y > 4.35) return false;
        boolean cabin = door >= 13;
        double mid = cabin ? Shinkansen.aisle(number) : 0;
        double plane = cabin ? Shinkansen.divider(number, door) : door == 10 ? -21.72 : 21.72;
        double dz = Math.abs(z - plane);
        // The second leaf of a gangway sees someone approaching through the first.
        return dz <= (cabin ? 2.48 : 3.38) && Math.abs(x - mid) < (dz < .8 ? 1.2 : .98);
    }

    static boolean automatic(int number, int door) {
        return door == 13 || door == 14 || door == 11 || door == 10 && Shinkansen.motor(number);
    }

    static void tick(ServerTickEvent.Post event) {
        if ((event.getServer().getTickCount() & 1) != 0 || !event.getServer().tickRateManager().runsNormally()) return;
        for (var train : Create.RAILWAYS.trains.values()) {
            if (!Shinkansen.is(train) || E235Auxiliary.supply(train) == E235Auxiliary.Supply.DARK) continue;
            for (var unit : train.carriages) {
                int number = Shinkansen.number(unit);
                if (number != 0) unit.forEachPresentEntity(car -> update(car, number));
            }
        }
    }

    static void update(CarriageContraptionEntity car, int number) {
        if (!(car.level() instanceof ServerLevel level) || car.getContraption() == null || car.getCarriage() == null) return;
        var body = car.getContraption();
        var center = E235Layout.center(body);
        long now = level.getGameTime();
        int occupancy = 0;
        for (var player : level.players()) {
            if (!player.isAlive() || player.isSpectator() || player.isPassenger() || player.distanceToSqr(car) > 42*42) continue;
            var p = car.toLocalVector(player.position(), 1).subtract(center).scale(1 / E235Layout.COMPACT_SCALE);
            for (int id = 10; id <= 14; id++) {
                if (automatic(number, id) && senses(number, id, p.x, p.y, p.z)) occupancy |= 1 << id;
            }
        }
        var last = LAST.get(car);
        int mask = car.getCarriage().leadingBogey().bogeyData.getInt(CabDoors.MASK);
        if (occupancy == 0 && last == null && (mask & 0x6c00) == 0) return;
        if (last == null) {
            last = new long[5];
            LAST.put(car, last);
        }
        int allowed = E235Interaction.interiorDoorMask(car.getCarriage());
        boolean active = false;
        for (int id = 10; id <= 14; id++) {
            if (!automatic(number, id) || (allowed & (1 << id)) == 0) continue;
            boolean open = E235Layout.doorOpen(body, id);
            int slot = id - 10;
            if ((occupancy & (1 << id)) != 0 || (open && last[slot] == 0)) last[slot] = now + HOLD;
            boolean target = last[slot] > now;
            if (open != target) E235Interaction.setDoor(car, id, target);
            if (!target) last[slot] = 0;
            active |= target;
        }
        if (!active) LAST.remove(car);
    }
}
