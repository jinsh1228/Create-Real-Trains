package net.createrealtrain;

import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Keep seat selection, control ownership and sight lines tied to the same physical E5 seat. */
public final class E5Riding {
    private E5Riding() {}

    public static boolean driver(CarriageContraptionEntity car, Player rider) {
        if (rider.getVehicle() != car) return false;
        var body = car.getContraption();
        int n = Shinkansen.number(body);
        return Shinkansen.cab(n) && !body.getSeats().isEmpty()
            && body.getSeats().getLast().equals(body.getSeatOf(rider.getUUID()));
    }

    public static Vec3 feet(CarriageContraptionEntity car, Player rider, float partial) {
        if (rider.getVehicle() != car || car.getContraption().getSeatOf(rider.getUUID()) == null) return null;
        var seat = car.getPassengerPosition(rider, partial);
        return seat == null ? null : seat.add(0, SeatEntity.getCustomEntitySeatOffset(rider) - .125, 0);
    }

    static AABB clickable(E235Layout plan, int index) {
        var seat = plan.seats.get(index);
        var click = seat.click();
        if (plan.origin.z != E5.ORIGIN.getZ() + .5 || seat.cushion().z < plan.origin.z
                && (plan == E235Layout.e5(1) || plan == E235Layout.e5(10)
                || plan == E235Layout.e5(Shinkansen.J + 1) || plan == E235Layout.e5(Shinkansen.J + 16))) return click;
        // The backrest protrudes past the cushion. GranClass seats face the other way.
        return click.expandTowards(0, 0, (plan == E235Layout.e5(10) ? -.485 : .09) * plan.scaleXZ);
    }

    static boolean available(CarriageContraptionEntity car, Player player, int index) {
        var body = car.getContraption();
        if (index < 0 || index >= body.getSeats().size() || (player.isPassenger() && player.getVehicle() != car)) {
            return false;
        }
        var target = body.getSeats().get(index);
        for (var rider : car.getPassengers()) {
            if (rider != player && target.equals(body.getSeatOf(rider.getUUID()))) return false;
        }
        return true;
    }

    static boolean sit(CarriageContraptionEntity car, Player player, int index) {
        if (!available(car, player, index)) return false;
        var body = car.getContraption();
        var target = body.getSeats().get(index);
        if (player.getVehicle() == car && target.equals(body.getSeatOf(player.getUUID()))) return true;
        if (car.getControllingPlayer().filter(player.getUUID()::equals).isPresent() && driver(car, player)) {
            car.stopControlling(E235Layout.controlPosition(body));
        }
        // Create updates its seat map and sends ContraptionSeatMappingPacket even when already
        // mounted. Never call stopRiding between seats: that teleports via the moving aisle exit.
        car.addSittingPassenger(player, index);
        if (player.getVehicle() != car || !target.equals(body.getSeatOf(player.getUUID()))) return false;
        car.positionRider(player);
        return true;
    }
}
