package net.createrealtrain.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.neoforged.fml.ModList;

/** Optional Iris shader-pack detection without requiring CMS or a compile-time Iris dependency. */
public final class IrisShaders {
    private static volatile boolean initialized;
    private static Object instance;
    private static MethodHandle packInUse;
    private static MethodHandle shadowPass;

    private IrisShaders() {}

    private static void init() {
        if (initialized) return;
        synchronized (IrisShaders.class) {
            if (initialized) return;
            try {
                var mods = ModList.get();
                if (mods != null && mods.isLoaded("iris")) {
                    Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                    MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                    MethodHandle getInstance = lookup.findStatic(apiClass, "getInstance", MethodType.methodType(apiClass));
                    Object api = getInstance.invoke();
                    if (api != null) {
                        MethodHandle inUse = lookup.findVirtual(apiClass, "isShaderPackInUse", MethodType.methodType(boolean.class));
                        MethodHandle inShadow = lookup.findVirtual(apiClass, "isRenderingShadowPass", MethodType.methodType(boolean.class));
                        instance = api;
                        packInUse = inUse;
                        shadowPass = inShadow;
                    }
                }
            } catch (Throwable ignored) {
                instance = null;
                packInUse = null;
                shadowPass = null;
            } finally {
                initialized = true;
            }
        }
    }

    public static boolean packInUse() {
        init();
        if (instance == null || packInUse == null) return false;
        try {
            return (boolean) packInUse.invoke(instance);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean shadowPass() {
        init();
        if (instance == null || shadowPass == null) return false;
        try {
            return (boolean) shadowPass.invoke(instance);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
