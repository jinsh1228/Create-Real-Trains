package net.createrealtrain.platform;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235Layout;
import net.createrealtrain.Shinkansen;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Match against the actual world coordinates of the passenger leaves, never the crew door. */
final class ShinkansenGateLink {
    private ShinkansenGateLink() {}

    static ShinkansenGate.Dock find(ServerLevel level, ShinkansenGate gate) {
        var inward = Vec3.atLowerCornerOf(gate.facing().getNormal());
        var along = Vec3.atLowerCornerOf(gate.along().getNormal());
        var target = gate.center().add(inward.scale(3));
        // Query the local track section. No train registry scan or chunk tickets.
        // The carriage entity can be indexed at its leading bogie, 11 blocks
        // from the centre and up to 26 from a far-end doorway.
        var span = along.scale(26);
        var bounds = new AABB(target.subtract(span), target.add(span)).inflate(2, 3, 2);
        ShinkansenGate.Dock dock = null;
        for (var car : level.getEntitiesOfClass(CarriageContraptionEntity.class, bounds)) {
            var member = car.getCarriage();
            var body = car.getContraption();
            if (!car.isAlive() || body == null || member == null || member.train == null
                || member.train.derailed || Math.abs(member.train.speed) > .001) continue;
            int key = Shinkansen.number(body);
            if (key == 0 || Shinkansen.n700(key) != gate.j()) continue;
            var mid = PlatformDoors.carPoint(car, 0, 2, 0);
            var right = PlatformDoors.carPoint(car, 1, 2, 0).subtract(mid).normalize();
            var axis = PlatformDoors.carPoint(car, 0, 2, 1).subtract(mid).normalize();
            if (Math.abs(right.dot(inward)) < .998 || Math.abs(axis.dot(along)) < .998) continue;
            int base = right.dot(inward) > 0 ? 0 : 4;
            // Nearest grid cell is at most half a block away. Wider accessible doors
            // need tighter alignment to keep the full opening within the jambs.
            double tolerance = Math.min(.52, gate.half() - Shinkansen.doorHalf(key) * E235Layout.COMPACT_SCALE);
            for (int slot = 0; slot < Shinkansen.doorPairs(key); slot++) {
                double z = E235Layout.passengerDoorZ(body, slot);
                var delta = PlatformDoors.carPoint(car, 0, 2, z).subtract(target);
                if (Math.abs(delta.y) > .58 || Math.abs(delta.dot(inward)) > .34
                        || Math.abs(delta.dot(along)) > tolerance) continue;
                if (dock != null) return null;
                dock = new ShinkansenGate.Dock(car, base + slot);
            }
        }
        return dock;
    }

    static void chime(ServerLevel level, ShinkansenGate gate, boolean opening) {
        var at = gate.center().add(Vec3.atLowerCornerOf(gate.along().getNormal())
                .scale(gate.half() + .10)).add(0, gate.height() - .08, 0);
        PlatformChimes.queue(level, new PlatformChimes.Speaker(at, false, gate.j()
                ? PlatformChimes.Line.TOKAIDO : PlatformChimes.Line.TOHOKU), opening);
    }
}
