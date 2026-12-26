package net.createtraincontrol.power;

import com.simibubi.create.content.trains.entity.Carriage;
import net.createtraincontrol.train.TrainElectric.Collector;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** Resolve the mounted block, even when Create has dropped the carriage entity outside simulation range. */
final class PantographPickup {
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private PantographPickup() {}

    private static Vec3 rotate(Vec3 local, float initialYaw, float pitch, float yaw) {
        Vec3 v = VecHelper.rotate(local, initialYaw, Direction.Axis.Y);
        v = VecHelper.rotate(v, pitch, Direction.Axis.Z);
        return VecHelper.rotate(v, -yaw, Direction.Axis.Y);
    }

    static RailPower.Pickup sample(ServerLevel level, LineGrid grid, Carriage car, int index, Collector mount) {
        var d = car.getDimensionalIfPresent(level.dimension());
        if (d == null) return null;
        Vec3 local = Vec3.atBottomCenterOf(mount.local());
        Vec3 facing = Vec3.atLowerCornerOf(mount.facing().getNormal());
        Vec3 base, up, forward;
        var entity = d.entity.get();
        if (entity != null && !entity.isRemoved() && entity.getContraption() != null) {
            base = entity.toGlobalVector(local, 1);
            up = entity.applyRotation(UP, 1);
            forward = entity.applyRotation(facing, 1);
        } else {
            // Reproduce Create's alignEntity and toGlobalVector using the train's graph anchors.
            var a = d.rotationAnchors.getFirst();
            var b = d.rotationAnchors.getSecond();
            if (d.positionAnchor == null || a == null || b == null) return null;
            var axis = a.subtract(b);
            if (axis.horizontalDistanceSqr() < 1e-8) return null;
            float initial = mount.assembly().getClockWise().toYRot();
            float pitch = (float) -Math.toDegrees(Math.atan2(axis.y, axis.horizontalDistance()));
            float yaw = (float) Math.toDegrees(Mth.atan2(axis.z, axis.x)) + 180;
            base = d.positionAnchor.add(0, .5, 0)
                .add(rotate(local.subtract(.5, .5, .5), initial, pitch, yaw));
            up = rotate(UP, initial, pitch, yaw);
            forward = rotate(facing, initial, pitch, yaw);
        }

        // The chunk index contains only saved wire nodes. Do not access blocks or load chunks.
        // Include neighbouring endpoints and stagger on diagonal spans, also on a pitched car.
        Vec3 top = base.add(up.scale(PantographContact.MAX_HEIGHT));
        double x0 = Math.min(base.x, top.x) - 3, x1 = Math.max(base.x, top.x) + 3;
        double z0 = Math.min(base.z, top.z) - 3, z1 = Math.max(base.z, top.z) + 3;
        RailPower.Pickup best = null;
        for (int x = Mth.floor(x0) >> 4; x <= (Mth.floor(x1) >> 4); x++) {
            for (int z = Mth.floor(z0) >> 4; z <= (Mth.floor(z1) >> 4); z++) {
                var nodes = grid.chunks.get(ChunkPos.asLong(x, z));
                if (nodes == null) continue;
                for (var a : nodes) {
                    if (a.broken || a.wire.x < x0 || a.wire.x > x1 || a.wire.z < z0 || a.wire.z > z1) continue;
                    for (var pos : a.links) {
                        if (a.pos.compareTo(pos) >= 0) continue;
                        var b = grid.wires.get(pos);
                        if (b == null || b.broken) continue;
                        int count = AirOverlap.paired(a, b) ? 2 : 1;
                        for (int k = 0; k < count; k++) {
                            Vec3 start = AirOverlap.point(a, b, k == 1), end = AirOverlap.point(b, a, k == 1);
                            var hit = PantographContact.hit(base, up, forward, start, end);
                            if (hit == null) continue;
                            double height = hit.subtract(base).dot(up);
                            if (best != null && best.height() <= height) continue;
                            var contact = hit.distanceToSqr(start) <= hit.distanceToSqr(end) ? a : b;
                            best = new RailPower.Pickup(level, grid, contact, index, mount.local(), hit, height);
                        }
                    }
                }
            }
        }
        return best;
    }
}
