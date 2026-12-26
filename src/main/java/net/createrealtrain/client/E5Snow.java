package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.WeakHashMap;
import net.createrealtrain.E235Layout;
import net.createrealtrain.integration.OnboardClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Bogie spray in car space, then a slowly dispersing cloud in world space.
 * No Minecraft particles, server ticks or new network traffic. */
@EventBusSubscriber(modid="create_real_trains", value=Dist.CLIENT)
public final class E5Snow {
    private static final RenderType POWDER = RenderType.create("crt_e5_powder",
        DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP, VertexFormat.Mode.QUADS, 65536,
        RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.POSITION_COLOR_TEX_LIGHTMAP_SHADER)
            .setTextureState(new RenderStateShard.TextureStateShard(ResourceLocation.fromNamespaceAndPath(
                "create_real_trains", "textures/car/e5_powder.png"), true, false))
            .setLightmapState(RenderStateShard.LIGHTMAP)
            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
            .setCullState(RenderStateShard.NO_CULL)
            .setWriteMaskState(RenderStateShard.COLOR_WRITE).createCompositeState(false));

    private static final Vec3 UP = new Vec3(0,1,0);
    private static final WeakHashMap<CarriageContraptionEntity, Long> EMITTED = new WeakHashMap<>();
    private record Drift(long start, Vec3 origin, Vec3 along, Vec3 across, double wind,
                         double strength, int light, double phase) {}
    private static final Drift[] CLOUDS = new Drift[128];
    private static int cursor, active;
    private static java.lang.ref.WeakReference<Level> world = new java.lang.ref.WeakReference<>(null);

    private E5Snow() {}

    static float cover(CarriageContraptionEntity car, int section) {
        return ((OnboardClient.snow(car) >>> (6 * Math.clamp(section, 0, 4))) & 63) / 63f;
    }

    static void draw(CarriageContraptionEntity car, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, Vec3 shift) {
        if (IrisShaders.shadowPass() || car.getCarriage() == null || car.getCarriage().train == null) return;
        Vec3 previous = car.getPrevPositionVec();
        if (previous == null) return;
        Vec3 delta = car.position().subtract(previous);
        Vec3 localZ = car.applyRotation(new Vec3(0,0,1), partialTick);
        double velocity = delta.dot(localZ);
        // A late position correction can briefly outrun the train. Use the most
        // recent cab reading to keep the front spray continuous during that frame.
        double measured = OnboardClient.speed(car) / 20d;
        if (measured > .25 && Math.abs(Math.abs(velocity) - measured) > .8) {
            double direction = switch (OnboardClient.cabLights(car)) {
                case HEAD -> -1;
                case TAIL -> 1;
                case OFF -> Math.signum(velocity);
            };
            velocity = measured * direction;
            delta = localZ.scale(velocity);
        }
        double speed = Math.abs(velocity);
        if (speed < .25 || speed > 6) return;
        var level = car.level();
        Vec3 origin = E235Layout.center(car.getContraption());
        var centre = car.toGlobalVector(origin, partialTick).add(shift);
        var at = BlockPos.containing(centre).above(5);
        if (!level.hasChunkAt(at)) return;
        boolean falling = level.isRaining() && level.canSeeSky(at)
                && level.getBiome(at).value().getPrecipitationAt(at) == Biome.Precipitation.SNOW;
        if (!falling && !groundSnow(level, centre, localZ)) return;

        Vec3 eye = car.toLocalVector(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(shift), partialTick)
            .subtract(origin).scale(1 / E235Layout.COMPACT_SCALE);
        if (eye.lengthSqr() > 190 * 190) return;
        double dir = -Math.signum(velocity);
        double wind = Math.min(1, (speed - .25) / 3.91) * (falling ? 1 : .77);
        var vehicle = car.getCarriage();
        var consist = vehicle.train.carriages;
        boolean forward = (velocity < 0) != E235Layout.isReversed(car.getContraption());
        var anchors = vehicle.getDimensionalIfPresent(level.dimension());
        if (anchors != null && anchors.leadingAnchor() != null && anchors.trailingAnchor() != null)
            forward = delta.dot(anchors.leadingAnchor().subtract(anchors.trailingAnchor())) > 0;
        int index = consist.indexOf(vehicle);
        if (index < 0) return;
        if (!forward) index = consist.size() - 1 - index;
        double density = Math.sqrt(wind) * (.7 + .3 * cover(car, 2)) * Math.min(1, .52 + .105 * index);
        var out = buffers.getBuffer(POWDER);
        var transform = pose.last();
        double time = car.tickCount + partialTick;
        int count = eye.lengthSqr() > 68 * 68 ? 16 : 48;
        for (int i = 0; i < count; i++) {
            double side = (i & 1) == 0 ? 1 : -1;
            if (eye.x * side < 0 && Math.abs(eye.z) < 16) continue;
            double seed = (i * 73 + car.getId() * 47) * .61803398875;
            double t = time * (.021 + .075 * wind) + seed;
            double age = t - Math.floor(t);
            double width = .92 + (2.35 + Math.cos(seed * 39) * .49) * age * wind;
            double x = side * (2.52 + age * (1.3 + 2.25 * wind) + .28 * Math.sin(seed * 56 + age * 6));
            double y = .46 + Math.sin(age * 2.3) * wind * (1.78 + 1.36 * Math.sin(seed * 61));
            double z = ((i & 2) == 0 ? 15.4 : -15.4) + dir * age * (7 + 26 * wind);
            int alpha = (int) (Math.sin(age * Math.PI) * density * (count == 16 ? 230 : 195));
            billboard(transform, out, eye, new Vec3(x,y,z), width, 1.95, alpha, light, (i&4)!=0);
        }
        // The cab's local -Z always points into the wind when leading, at either end.
        if (index == 0 && dir > 0) {
            int n = net.createrealtrain.Shinkansen.number(car.getContraption());
            if (net.createrealtrain.Shinkansen.cab(n))
                bowSpray(transform, out, eye, light, time, wind, cover(car, 0), count, net.createrealtrain.Shinkansen.tip(n) - 24.6);
        }
        // Leave a pair at the *trailing* end only, regardless of frame rate.
        if (wind < .12 || index != consist.size() - 1) return;
        if (world.get() != level) {
            world = new java.lang.ref.WeakReference<>(level);
            java.util.Arrays.fill(CLOUDS, null);
            cursor = active = 0;
            EMITTED.clear();
        }
        long now = level.getGameTime();
        long gap = now - EMITTED.getOrDefault(car, now - 9);
        int interval = Math.max(1, (int)(3.6/speed));
        if (gap < interval) return;
        EMITTED.put(car, now);
        Vec3 point = car.toGlobalVector(origin.add(0,.62,dir*12), partialTick).add(shift);
        Vec3 along = delta.normalize();
        Vec3 across = along.cross(UP).normalize();
        // Fill short gaps between frames, never trail a teleport or a newly loaded train.
        int steps = gap > 8 ? 1 : (int)gap / interval;
        for (int i = steps - 1; i >= 0; i--) {
            long tick = now - i * interval;
            Vec3 base = point.subtract(delta.scale(i * interval));
            for (int sign = -1; sign <= 1; sign += 2) {
                if (CLOUDS[cursor] == null) active++;
                CLOUDS[cursor] = new Drift(tick, base, along, across.scale(sign), wind, density,
                    light, (tick % 997) * 2.41 + sign * 7.33);
                cursor = (cursor + 1) % CLOUDS.length;
            }
        }
    }

    // Tracks usually occupy the centre block. Check the two shoulders, including
    // the layer below the rail, without generating or loading chunks.
    private static boolean groundSnow(Level level, Vec3 origin, Vec3 axis) {
        for (int sign = -1; sign <= 1; sign += 2) {
            BlockPos edge = BlockPos.containing(origin.add(axis.z * sign * 2, 0, -axis.x * sign * 2));
            if (!level.hasChunkAt(edge)) continue;
            for (int down = 0; down <= 1; down++) {
                var state = level.getBlockState(edge.below(down));
                if (state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW)) return true;
            }
        }
        return false;
    }

    /** Low plough fan under the tip and a second, finer roll peeling off each shoulder.
     * t measures age in the moving frame. Drag sends the sheets back to the first bogie. */
    private static void bowSpray(PoseStack.Pose pose, VertexConsumer out, Vec3 eye, int light,
                                 double time, double wind, float cover, int count, double extension) {
        double force = Math.sqrt(wind) * (.76 + .24 * cover);
        int sheets = count == 16 ? 12 : 32;
        for (int i = 0; i < sheets; ++i) {
            double sign = (i & 1) == 0 ? 1 : -1;
            boolean fine = (i & 2) != 0;
            double seed = (i + 1) * .61803398875;
            double noise = Math.sin(21.1 * seed);
            double clock = time * (.043 + (.079 + .017 * noise) * wind) + seed;
            double t = clock - Math.floor(clock);
            double trail = t * (.35 + .65*t);
            double lateral = (fine ? 1.88 : .58) + t * (2.3 + 3.9 * wind + .6 * noise);
            double height = .24 + (fine ? .42 : .22) * t
                    + wind * 4 * t * (1-t) * ((fine ? 1.63 : .81) + .38 * noise);
            double z = (fine ? -23.7 : -25.2) - extension + .35 * noise + trail * (3.3 + (fine ? 16 : 9) * wind);
            double width = (fine ? .63 : .59) + (1.65 + noise * .34) * t * (wind + .2);
            int alpha = (int)(force * Math.sin(t * Math.PI) * (fine ? 208 : 247));
            if (alpha > 1) billboard(pose, out, eye, new Vec3(sign * lateral, height, z),
                    width, fine ? 1.72 : 1.42, alpha, light, (i & 4) == 0);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (active == 0 || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || IrisShaders.shadowPass()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != world.get()) return;
        var buffers = mc.renderBuffers().bufferSource();
        VertexConsumer out = null;
        Vec3 camera = event.getCamera().getPosition();
        double now = mc.level.getGameTime() + (double)event.getPartialTick().getGameTimeDeltaPartialTick(true);
        for (int i = 0; i < CLOUDS.length; i++) {
            Drift p = CLOUDS[i];
            if (p == null) continue;
            double t = (now - p.start) / (42 + p.wind*20);
            if (t > 1 || t < 0) {
                CLOUDS[i] = null;
                active--;
                continue;
            }
            if (p.origin.distanceToSqr(camera) > 145 * 145) continue;
            double expansion = 1 - Math.exp(-4*t);
            double lateral = 1.35 + p.wind * (2.2 * expansion + .78 * Math.sin(p.phase + t * 3.7));
            double rise = p.wind * (2.65 + 1.25 * Math.sin(p.phase * 4.2)) * expansion - t*t;
            Vec3 point = p.origin.subtract(camera).add(p.across.scale(lateral))
                .add(p.along.scale(p.wind * 9 * expansion)).add(0,rise,0);
            double size = 1.9 + expansion * (3.45 + .68 * Math.sin(p.phase));
            int alpha = (int) (235 * p.strength * Math.min(1,t*14) * Math.pow(1-t,1.25));
            if (alpha <= 1) continue;
            if (out == null) out = buffers.getBuffer(POWDER);
            billboard(event.getPoseStack().last(), out, Vec3.ZERO, point, size, 1.67, alpha, p.light, (i&2)==0);
        }
        if (out != null) buffers.endBatch(POWDER);
    }

    private static void billboard(PoseStack.Pose pose, VertexConsumer out, Vec3 eye, Vec3 point,
                                  double radius, double stretch, int a, int light, boolean flip) {
        Vec3 normal = eye.subtract(point).normalize();
        Vec3 axis = normal.cross(UP).normalize();
        Vec3 up = axis.cross(normal).scale(radius);
        Vec3 right = axis.scale(radius * stretch);
        for (int j = 0; j < 4; j++) {
            int u = j == 0 || j == 3 ? 0 : 1, v = j < 2 ? 1 : 0;
            int du = u*2-1, dv = 1-v*2;
            out.addVertex(pose, (float)(point.x + right.x * du + up.x * dv), (float)(point.y + up.y * dv),
                (float)(point.z + right.z * du + up.z * dv)).setColor(225,239,255,a).setUv(flip ? 1-u : u,v).setLight(light);
        }
    }
}
