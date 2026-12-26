package net.createrealtrain.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.Objects;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E5;
import net.createrealtrain.Shinkansen;
import net.createrealtrain.E5InteriorLayout;
import net.createrealtrain.Seibu2071;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.joml.Matrix4f;

/** The windows and door openings transmit light from the saloon to the scene around a moving car. */
@EventBusSubscriber(modid = "create_real_trains", value = Dist.CLIENT)
public final class E235CabinGlow {
    private static final int APERTURES_PER_SIDE = 7;
    private static final double RANGE_FROM_CAMERA = 29;
    private static volatile WindowLightSink sink = CarWindowLight.INSTANCE;

    private E235CabinGlow() {}

    public static void setSink(WindowLightSink next) {
        sink = Objects.requireNonNullElse(next, CarWindowLight.INSTANCE);
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        VeilLighting.release();
        HeadlightProjection.release();
        CarMesh.invalidate();
    }

    static float skyDarkening(Level level,float partial) {
        // The client's integer sky-darkening cache can stay at zero at night.
        float daylight = Mth.clamp(.5f+2*Mth.cos(level.getTimeOfDay(partial)*Mth.TWO_PI),0,1);
        daylight *= (1-level.getRainLevel(partial)*.3125f)*(1-level.getThunderLevel(partial)*.3125f);
        return 11*(1-daylight);
    }

    private static float darkness(Level level,BlockPos cell,float skyDarkening) {
        float ambient = Math.max(0,level.getBrightness(LightLayer.SKY,cell)-skyDarkening);
        return Mth.clamp((13-ambient)/9f,0,1);
    }

    @SubscribeEvent
    public static void illuminate(RenderLevelStageEvent event) {
        if (event.getStage()==RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            var level=Minecraft.getInstance().level;
            if (level!=null) HeadlightProjection.draw(event,skyDarkening(level,event.getPartialTick().getGameTimeDeltaPartialTick(true)));
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || IrisShaders.shadowPass()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var view = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        float skyDarkening = skyDarkening(mc.level,partial);
        var model = new Matrix4f(RenderSystem.getModelViewMatrix()).invert().mul(event.getModelViewMatrix());
        var buffers = mc.renderBuffers().bufferSource();
        WindowLightSink target = sink;
        for (var candidate : mc.level.entitiesForRendering()) {
            if (candidate instanceof CarriageContraptionEntity entity && entity.validForRender && !entity.firstPositionUpdate
                    && E235Layout.isCar(entity.getContraption()) && Seibu2071.number(entity.getContraption())==0) {
                draw(entity,partial,view,model,skyDarkening,buffers,target);
            }
        }
        target.flush(buffers);
    }

    private static void draw(CarriageContraptionEntity entity,float partial,Vec3 view,Matrix4f model,
                             float skyDarkening,MultiBufferSource buffers,WindowLightSink target) {
        var supply=net.createrealtrain.integration.OnboardClient.supply(entity);
        if (supply==net.createrealtrain.E235Auxiliary.Supply.DARK) return;
        var level = entity.level();
        var car = entity.getContraption();
        var center = entity.toGlobalVector(E235Layout.center(car),partial);
        if (center.distanceToSqr(view)>45*45) return;
        int number = Shinkansen.number(car);
        int doors = Shinkansen.doorPairs(number);
        boolean j = Shinkansen.n700(number);
        int n = Shinkansen.car(number);
        int rows = j ? net.createrealtrain.N700SInteriorLayout.rows(n) : E5InteriorLayout.rows(number);
        double first = j ? net.createrealtrain.N700SInteriorLayout.first(n) : E5InteriorLayout.first(number);
        double pitch = j ? net.createrealtrain.N700SInteriorLayout.pitch(n) : E5InteriorLayout.pitch(number);
        int count = number == 0 ? APERTURES_PER_SIDE : doors + (rows + 3) / 4;
        for (int side=-1;side<=1;side+=2) {
            var outward = entity.applyRotation(new Vec3((j ? .465 : .78)*side,j ? -.885 : -.626,0),partial).normalize();
            for (int index=0;index<count;index++) {
                int door = (side<0 ? 0 : 4)+(number == 0 ? index/2 : index);
                boolean doorway = number == 0 ? (index&1)==0 : index < doors;
                double opening = doorway ? CarRenderer.passengerDoorOpening(entity,door,partial) : 0;
                double z;
                if (number != 0) {
                    z = doorway ? E235Layout.passengerDoorZ(car,door) :
                        first + Math.min(rows-1, (index-doors)*4+1) * pitch;
                } else {
                    double doorZ = E235Layout.passengerDoorZ(car,door);
                    z = doorway ? doorZ+.54*(1-opening)
                        : (doorZ+E235Layout.passengerDoorZ(car,door+1))*.5;
                }
                var origin = entity.toGlobalVector(E235Layout.point(car,side*(number == 0 ? 2.632 : 3.02),
                        (number == 0 ? 4.26 : 4.04)-.37*opening,z),partial);
                double distance = origin.distanceTo(view);
                if (distance>=RANGE_FROM_CAMERA) continue;
                var cell = BlockPos.containing(origin);
                if (!level.isLoaded(cell)) continue;
                float dark = darkness(level,cell,skyDarkening);
                if (dark<=.02f) continue;
                float range = (float)(6.2+opening*1.4);
                float strength = (float)((doorway ? .37+.49*opening : .46)*dark*(supply==net.createrealtrain.E235Auxiliary.Supply.RESERVE ? .16 : 1)
                        *Mth.clamp((RANGE_FROM_CAMERA-distance)/9,0,1));
                // J windows are small, tinted apertures. The open doorway is the dominant light on a platform.
                if (j) strength *= doorway ? .045f + .91f*(float)opening : .20f;
                int color = doorway && opening>.4 || j && net.createrealtrain.N700S.green(n) ? 0xfff2db : 0xe3f0e4;
                target.draw(level,view,model,buffers,origin,outward,range,strength,color);
                if (target == CarWindowLight.INSTANCE) VeilLighting.window(origin,outward,color,range,strength);
            }
        }
    }
}
