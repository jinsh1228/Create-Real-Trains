package net.createrealtrain.client;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E5;
import net.createrealtrain.Shinkansen;
import net.createrealtrain.E5Riding;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/** A fast-moving carriage and its occupants must share one interpolated pose.
 * The server's seat positions remain untouched. */
@EventBusSubscriber(modid = "create_real_trains", value = Dist.CLIENT)
public final class E5RiderView {
    private E5RiderView() {}

    public static Vec3 feet(CarriageContraptionEntity car, Player player, float partial) {
        if (!E5Renderer.aligned(car) || Shinkansen.number(car.getContraption()) == 0) return null;
        var feet = E5Riding.feet(car, player, partial);
        if (feet == null) return null;
        var alignment = E5Renderer.alignment(car, partial);
        if (alignment.yaw() != 0) {
            var center = E235Layout.center(car.getContraption());
            var relative = car.toLocalVector(feet, partial).subtract(center);
            feet = car.toGlobalVector(center.add(relative.yRot(alignment.yaw())), partial);
        }
        // toGlobalVector interpolates rotation but still uses the current anchor.
        return feet.add(renderPosition(car, partial).subtract(car.position())).add(alignment.shift());
    }

    private static Vec3 renderPosition(Entity entity, float partial) {
        // LevelRenderer uses xOld/yOld/zOld, not Entity.getPosition's xo/yo/zo.
        return new Vec3(entity.xOld, entity.yOld, entity.zOld).lerp(entity.position(), partial);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderPlayerEvent.Pre event) {
        var player = event.getEntity();
        if (!(player.getVehicle() instanceof CarriageContraptionEntity car)) return;
        float partial = event.getPartialTick();
        var feet = feet(car, player, partial);
        if (feet == null) return;
        // LevelRenderer places the player at its own last/current interpolation. At 320 km/h
        // a single tick of skew would draw the driver's head 4.44 m into the nose.
        var offset = feet.subtract(renderPosition(player, partial));
        if (offset.lengthSqr() > 1e-8) {
            // EntityRenderDispatcher owns and pops this entity's pose after the player pass.
            event.getPoseStack().translate(offset.x, offset.y, offset.z);
        }
    }
}
