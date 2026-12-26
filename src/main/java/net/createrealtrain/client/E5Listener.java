package net.createrealtrain.client;

import com.simibubi.create.CreateClient;
import java.util.UUID;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E5;
import net.createrealtrain.Shinkansen;
import net.createrealtrain.E5InteriorLayout;
import net.createrealtrain.audio.e5.E5CabinMix;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Sample the camera and the car at the same render instant. At 320 km/h a one-tick
 * mismatch puts the ear 4.4 blocks away, enough to jump the saloon partition. */
@EventBusSubscriber(modid = "create_real_trains", value = Dist.CLIENT)
public final class E5Listener {
    private static long sampled = Long.MIN_VALUE;
    private static UUID train;
    private static E5CabinMix mix;
    private static java.lang.ref.WeakReference<Level> world = new java.lang.ref.WeakReference<>(null);

    private E5Listener() {}

    public static E5CabinMix cabin(UUID id) {
        var level = Minecraft.getInstance().level;
        return level != null && level == world.get() && id.equals(train)
                && Math.abs(level.getGameTime() - sampled) <= 2 ? mix : null;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || IrisShaders.shadowPass()) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || level == world.get() && level.getGameTime() == sampled) return;
        if (level != world.get()) world = new java.lang.ref.WeakReference<>(level);
        sampled = level.getGameTime();
        train = null;
        mix = null;
        var eye = event.getCamera().getPosition();
        var left = event.getCamera().getLeftVector();
        var right = new Vec3(-left.x(), -left.y(), -left.z());
        float tick = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        for (var consist : CreateClient.RAILWAYS.trains.values()) {
            if (!Shinkansen.is(consist)) continue;
            for (var member : consist.carriages) {
                var car = member.anyAvailableEntity();
                if (car == null || car.level() != level || car.isRemoved() || car.getContraption() == null) continue;
                boolean seated = firstPerson && mc.cameraEntity != null && mc.cameraEntity.getVehicle() == car;
                if (!seated && (!E5Renderer.aligned(car) || car.position().distanceToSqr(eye) > 48 * 48)) continue;
                int number = Shinkansen.number(car.getContraption());
                if (number == 0) continue;
                var transform = E5Renderer.alignment(car, tick);
                var center = car.toGlobalVector(E235Layout.center(car.getContraption()), tick).add(transform.shift());
                // Inverse of the local yaw correction and compact scale used by CarRenderer.
                var local = car.toLocalVector(eye.subtract(transform.shift()), tick)
                        .subtract(E235Layout.center(car.getContraption())).yRot(-transform.yaw())
                        .scale(1 / E235Layout.COMPACT_SCALE);
                boolean motor = Shinkansen.motor(number);
                boolean j = Shinkansen.n700(number);
                if (!seated && !E5CabinMix.contains(motor, local.x, local.y, local.z, j ? -17.35 : -9.72)) continue;
                var side = car.applyRotation(new Vec3(1, 0, 0).yRot(transform.yaw()), tick);
                var axis = car.applyRotation(new Vec3(0, 0, 1).yRot(transform.yaw()), tick);
                var lane = center.add(axis.scale(local.z * E235Layout.COMPACT_SCALE)).add(0, 3, 0);
                boolean covered = blocked(level, lane, new Vec3(0, 1, 0))
                        && blocked(level, lane, side) && blocked(level, lane, side.scale(-1));
                train = consist.id;
                mix = E5CabinMix.at(motor, local.x, local.z, Shinkansen.divider(number, 13),
                        Shinkansen.divider(number, 14), side.dot(right), axis.dot(right), covered);
                return;
            }
        }
    }

    // A station canopy alone does not make a tunnel. Do not load chunks for an audio effect.
    private static boolean blocked(Level level, Vec3 from, Vec3 axis) {
        for (int d = 3; d <= 9; d++) {
            var pos = BlockPos.containing(from.add(axis.scale(d)));
            if (level.hasChunkAt(pos) && level.getBlockState(pos).isSolidRender(level, pos)) return true;
        }
        return false;
    }
}
