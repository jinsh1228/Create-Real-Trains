package net.createrealtrain.integration;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.createrealtrain.E235Formation;
import net.createrealtrain.E235Variant;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235Auxiliary;
import net.createrealtrain.E5;
import net.createrealtrain.E5Coupling;
import net.createrealtrain.N700S;
import net.createrealtrain.Shinkansen;
import net.createtraincontrol.client.mascon.MasconClient;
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
    // Create keeps the train ID alive while car entities leave and re-enter tracking range.
    // E5 liveries can differ between coupled units, so only E235 uses a consist-wide fallback.
    private static final Map<UUID, Integer> E235_FINISH = new WeakHashMap<>();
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
        var c = car(entity);
        if (c != null && c.state != null) return c.state.info().finish();
        var carriage = entity == null ? null : entity.getCarriage();
        if (carriage == null || !E235Formation.isE235(carriage.train)) return 0;
        var train = carriage.train;
        var previous = E235_FINISH.get(train.id);
        return previous != null ? previous : E235Variant.finish(train);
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
        if (car.state != null && net.createrealtrain.Shinkansen.number(car.entity.getCarriage()) != 0) {
            car.baggageAcceleration = net.createrealtrain.client.BaggageMotion.acceleration(
                    car.state.velocity(), state.velocity(), now - car.lastState);
        }
        car.lastState = now;
        car.state = state;
        var carriage = car.entity.getCarriage();
        if (carriage != null && E235Formation.isE235(carriage.train)) {
            E235_FINISH.put(carriage.train.id, state.info().finish());
        }
        // Other cabs are also tracked. Only the local rider's car may advance the bell state.
        var player = Minecraft.getInstance().player;
        var cab = state.cab();
        if (cab != null && player != null && player.getVehicle() == car.entity && car.entity.getContraption() != null) {
            int key = Shinkansen.number(car.entity.getContraption());
            if (!Shinkansen.cab(key)) return;
            boolean enabled = cab.has(CabReading.ACTIVE) && cab.has(CabReading.ATO) && cab.has(CabReading.GUARD)
                && !cab.has(CabReading.CUT) && !cab.has(CabReading.DERAILED)
                && state.info().supply() != E235Auxiliary.Supply.DARK;
            int maximum = E5.MAX_KMH;
            if (Shinkansen.n700(key)) {
                maximum = cab.has(CabReading.SANYO) ? N700S.SANYO_KMH : N700S.TOKAIDO_KMH;
                if (cab.has(CabReading.LOW_SPEED)) {
                    var member = car.entity.getCarriage();
                    maximum = member != null && member.train != null && member.train.carriages.size() > E5Coupling.J_UNIT
                        ? E5Coupling.J_RESCUE_KMH : N700S.BATTERY_KMH;
                }
            }
            MasconClient.automaticAtc(car.entity, key, enabled, cab.has(CabReading.STOP),
                cab.has(CabReading.BRAKING), cab.pattern(), maximum);
        }
    }

    private static void changeWorld(ClientLevel level) {
        if (world == level) return;
        CARS.clear();
        E235_FINISH.clear();
        TrainVision.clear();
        world = level;
    }

    private static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        changeWorld(mc.level);
        if (world == null || mc.player == null || mc.isPaused()) return;
        // Five server ticks can exceed forty client ticks during generation. A late packet
        // must not repaint a visible car, blank its LCD, or reset its lights and pantograph.
        CARS.values().removeIf(car -> !car.entity.isAlive() || world.getEntity(car.entity.getId()) != car.entity);
    }
}
