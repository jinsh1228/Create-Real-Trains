package net.createrealtrain.integration;

import java.util.HashMap;
import java.util.Map;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

@EventBusSubscriber(modid = "create_real_trains", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class OnboardClient {
    private static final Map<Integer, Car> CARS = new HashMap<>();
    private static ClientLevel world;

    private OnboardClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        AtosScreen.register();
        OnboardSystems.onState = OnboardClient::update;
        OnboardSystems.onAd = ad -> {
            Car car = receive(ad.vehicle());
            if (car != null) {
                car.video = ad.url();
            }
        };
        NeoForge.EVENT_BUS.addListener(OnboardClient::tick);
    }

    @SubscribeEvent
    public static void reload(net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager -> {
            var id=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("create_real_trains","train_vision/platforms.json");
            try (var input=manager.openAsReader(id)) {
                PlatformGuide.load(input);
            } catch (java.io.IOException | RuntimeException e) {
                PlatformGuide.clear();
                org.slf4j.LoggerFactory.getLogger("TrainVision").warn("Cannot load platform plans {}",id,e);
            }
            TrainVision.clear();
        });
    }

    static final class Car {
        final CarriageContraptionEntity entity;
        OnboardSystems.State state;
        String video = "";
        long lastState;
        double baggageAcceleration;

        Car(CarriageContraptionEntity entity) {
            this.entity = entity;
            lastState = entity.level().getGameTime();
        }
    }

    static Car car(CarriageContraptionEntity entity) {
        if (entity == null) return null;
        var car = CARS.get(entity.getId());
        return car != null && car.entity == entity ? car : null;
    }

    public static net.createrealtrain.E235Auxiliary.Supply supply(CarriageContraptionEntity entity) {
        var car=car(entity);
        return car==null || car.state==null ? net.createrealtrain.E235Auxiliary.Supply.NORMAL : car.state.info().supply();
    }

    public static int finish(CarriageContraptionEntity entity) {
        var c=car(entity);
        return c==null || c.state==null ? 0 : c.state.info().finish();
    }

    /** Five six-bit depths, in local Z order from -16 (least significant) to +16. */
    public static int snow(CarriageContraptionEntity entity) {
        var c = car(entity);
        return c == null || c.state == null ? 0 : c.state.snow();
    }

    /** Metres per second from the last telemetry frame, or -1 while still tracking. */
    public static float speed(CarriageContraptionEntity entity) {
        var car = car(entity);
        return car == null || car.state == null ? -1 : car.state.speed();
    }

    public static double baggageAcceleration(CarriageContraptionEntity entity) {
        var car = car(entity);
        return car == null || entity.level().getGameTime() - car.lastState > 8 ? 0 : car.baggageAcceleration;
    }

    public static float collectorHeight(CarriageContraptionEntity entity) {
        var car = car(entity);
        return car == null || car.state == null ? 6.98f : car.state.collectorHeight();
    }

    public static CabLights cabLights(CarriageContraptionEntity entity) {
        var car = car(entity);
        return car == null || car.state == null ? CabLights.OFF : car.state.cabLights();
    }

    private static Car receive(int id) {
        var level = Minecraft.getInstance().level;
        changeWorld(level);
        if (level == null || !(level.getEntity(id) instanceof CarriageContraptionEntity entity)) return null;
        var car = CARS.get(id);
        if (car == null || car.entity != entity) {
            car = new Car(entity);
            CARS.put(id, car);
        }
        return car;
    }

    private static void update(OnboardSystems.State state) {
        var car = receive(state.vehicle());
        if (car == null) return;
        long now = car.entity.level().getGameTime();
        if (car.state != null && net.createrealtrain.E5.number(car.entity.getCarriage()) != 0) {
            car.baggageAcceleration = net.createrealtrain.client.BaggageMotion.acceleration(
                    car.state.velocity(), state.velocity(), now - car.lastState);
        }
        car.lastState = now;
        car.state = state;
    }

    private static void changeWorld(ClientLevel level) {
        if (world == level) return;
        CARS.clear();
        TrainVision.clear();
        world = level;
    }

    private static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        changeWorld(mc.level);
        if (world == null || mc.player == null || mc.isPaused()) return;
        long tick = world.getGameTime();
        CARS.values().removeIf(car -> !car.entity.isAlive() || tick - car.lastState >= 40);
    }
}
