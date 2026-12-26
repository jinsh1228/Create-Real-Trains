package net.createrealtrain.client;

import com.mojang.logging.LogUtils;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.lwjgl.system.NativeResource;

/**
 * Optional, additive Veil lighting. Collect between entities and particles, before
 * Veil composites the main scene. No game state depends on the light handles.
 */
@EventBusSubscriber(modid = "create_real_trains", value = Dist.CLIENT)
public final class VeilLighting {
    private static final Pool WINDOWS = new Pool(14);
    private static final Pool POINTS = new Pool(8);
    private static Api api;
    private static boolean disabled;
    private static Object owner;
    private static Vec3 camera;

    private VeilLighting() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void begin(RenderLevelStageEvent event) {
        if (disabled || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        if (api == null && (!ModList.get().isLoaded("veil") || Boolean.getBoolean("create_real_trains.disableVeil"))) {
            disabled = true;
            return;
        }
        if (IrisShaders.packInUse() || Minecraft.getInstance().level == null) {
            release();
            return;
        }
        if (IrisShaders.shadowPass()) return;
        try {
            if (api == null) api = new Api();
            if ((boolean) api.perspective.invoke()) return;
            camera = event.getCamera().getPosition();
            WINDOWS.count = POINTS.count = 0;
        } catch (Throwable error) {
            disable(error);
        }
    }

    /** Submit once per frame in world coordinates, e.g. from an active signal's block renderer. */
    public static void point(Vec3 position, int rgb, float radius, float brightness) {
        if (camera != null) POINTS.offer(position, null, rgb, radius, brightness);
    }

    static void window(Vec3 origin, Vec3 direction, int rgb, float range, float strength) {
        if (camera != null) WINDOWS.offer(origin, direction, rgb, range, .62f * strength);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void finish(RenderLevelStageEvent event) {
        if (camera == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        try {
            if ((boolean) api.perspective.invoke() || IrisShaders.shadowPass()) return;
            camera = null;
            if (WINDOWS.count + POINTS.count == 0) {
                release();
                return;
            }
            Object renderer = api.renderer.invoke();
            Object lights = renderer == null ? null : api.lights.invoke(renderer);
            if (lights != owner) {
                WINDOWS.detachAll();
                POINTS.detachAll();
                owner = lights;
            }
            if (owner != null) {
                WINDOWS.upload();
                POINTS.upload();
            }
        } catch (Throwable error) {
            disable(error);
        }
    }

    static void release() {
        camera = null;
        owner = null;
        WINDOWS.count = POINTS.count = 0;
        WINDOWS.trim(0);
        POINTS.trim(0);
    }

    private static void disable(Throwable error) {
        if (error instanceof VirtualMachineError fatal) throw fatal;
        disabled = true;
        release();
        LogUtils.getLogger().warn("Veil lighting unavailable. Keeping native train lights.", error);
    }

    /** Keep the nearest contributors even if another train or platform renders first. */
    private static final class Pool {
        final Slot[] slots;
        int count;

        Pool(int capacity) {
            slots = new Slot[capacity];
            for (int i = 0; i < capacity; i++) slots[i] = new Slot();
        }

        void offer(Vec3 position, Vec3 direction, int rgb, float reach, float brightness) {
            if (!(reach > 0 && brightness > .005f && Float.isFinite(reach) && Float.isFinite(brightness))) return;
            double distance = camera.distanceToSqr(position);
            if (!(distance < 32 * 32)) return;
            int index = count;
            if (count == slots.length) {
                index = 0;
                for (int i = 1; i < count; i++) {
                    if (slots[i].distance > slots[index].distance) index = i;
                }
                if (slots[index].distance <= distance) return;
            } else {
                count++;
            }
            Slot s = slots[index];
            s.distance = distance;
            s.position = position;
            s.direction = direction;
            s.rgb = rgb & 0xffffff;
            s.reach = Math.min(8, reach);
            s.brightness = Math.min(2, brightness) * (float) Math.min(1, (1024 - distance) / 448);
        }

        void upload() throws Throwable {
            trim(count);
            for (int i = 0; i < count; i++) slots[i].upload();
        }

        void detachAll() {
            for (Slot slot : slots) slot.detach();
        }

        void trim(int first) {
            for (int i = first; i < slots.length; i++) {
                Slot slot = slots[i];
                slot.detach();
                slot.position = slot.direction = null;
            }
        }
    }

    private static final class Slot {
        Vec3 position, direction;
        double distance;
        int rgb;
        float brightness, reach;
        Object data;
        NativeResource handle;

        void upload() throws Throwable {
            if (handle != null && !(boolean) api.valid.invoke(handle)) detach();
            if (data == null) {
                if (direction == null) {
                    data = api.point.invoke();
                } else {
                    data = api.area.invoke();
                    api.size.invoke(data, .82d, .48d);
                    api.angle.invoke(data, 1.12f);
                }
            }
            if (direction == null) {
                api.position.invoke(data, position.x, position.y, position.z);
                api.radius.invoke(data, reach);
            } else {
                ((Vector3d) api.origin.invoke(data)).set(position.x, position.y, position.z);
                // Veil transforms the scene to the emitter's local +Z frame.
                ((Quaternionf) api.orientation.invoke(data)).identity().lookAlong(
                    (float) -direction.x, (float) -direction.y, (float) -direction.z, 0, 1, 0);
                api.distance.invoke(data, reach);
            }
            api.color.invoke(data, rgb);
            api.brightness.invoke(data, brightness);
            if (handle == null) handle = (NativeResource) api.add.invoke(owner, data);
        }

        void detach() {
            if (handle != null) {
                try {
                    handle.free();
                } catch (RuntimeException | LinkageError ignored) {
                    // A reload may have already disposed Veil's renderer.
                }
                handle = null;
            }
            data = null;
        }
    }

    /** Resolve only public Veil 4.x entry points, once, without linking Veil into the mod. */
    private static final class Api {
        final MethodHandle renderer, perspective, lights, add, valid;
        final MethodHandle color, brightness, area, size, angle, origin, orientation, distance;
        final MethodHandle point, position, radius;

        Api() throws ReflectiveOperationException {
            var lookup = MethodHandles.publicLookup();
            Class<?> root = type("VeilRenderer");
            Class<?> manager = type("light.renderer.LightRenderer");
            Class<?> handle = type("light.renderer.LightRenderHandle");
            Class<?> light = type("light.data.LightData");
            Class<?> panel = type("light.data.AreaLightData");
            Class<?> bulb = type("light.data.PointLightData");
            renderer = lookup.findStatic(type("VeilRenderSystem"), "renderer", MethodType.methodType(root));
            perspective = lookup.findStatic(type("VeilLevelPerspectiveRenderer"), "isRenderingPerspective",
                MethodType.methodType(boolean.class));
            lights = lookup.findVirtual(root, "getLightRenderer", MethodType.methodType(manager));
            add = lookup.findVirtual(manager, "addLight", MethodType.methodType(handle, light));
            valid = lookup.findVirtual(handle, "isValid", MethodType.methodType(boolean.class));
            color = lookup.findVirtual(light, "setColor", MethodType.methodType(light, int.class));
            brightness = lookup.findVirtual(light, "setBrightness", MethodType.methodType(light, float.class));

            area = lookup.findConstructor(panel, MethodType.methodType(void.class));
            origin = lookup.findVirtual(panel, "getPositionMutable", MethodType.methodType(Vector3d.class));
            orientation = lookup.findVirtual(panel, "getOrientationMutable", MethodType.methodType(Quaternionf.class));
            size = lookup.findVirtual(panel, "setSize", MethodType.methodType(panel, double.class, double.class));
            angle = lookup.findVirtual(panel, "setAngle", MethodType.methodType(panel, float.class));
            distance = lookup.findVirtual(panel, "setDistance", MethodType.methodType(panel, float.class));

            point = lookup.findConstructor(bulb, MethodType.methodType(void.class));
            position = lookup.findVirtual(bulb, "setPosition",
                MethodType.methodType(bulb, double.class, double.class, double.class));
            radius = lookup.findVirtual(bulb, "setRadius", MethodType.methodType(bulb, float.class));
        }

        private static Class<?> type(String name) throws ClassNotFoundException {
            return Class.forName("foundry.veil.api.client.render." + name, false, VeilLighting.class.getClassLoader());
        }
    }
}
