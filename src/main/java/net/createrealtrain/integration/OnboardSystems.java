package net.createrealtrain.integration;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import net.createrealtrain.E235Layout;
import java.util.UUID;
import java.util.function.Consumer;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import net.createtraincontrol.lcd.train.ScheduleSigns;
import net.createtraincontrol.lcd.train.StationNames;
import net.createtraincontrol.train.dispatch.DispatchPlans;
import net.createtraincontrol.train.dispatch.RailServices;
import net.createrealtrain.E235Stock;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class OnboardSystems {
    private static final Map<UUID, Telemetry> ACTIVE = new HashMap<>();
    private static final Map<Train, TrainVisionCycle> DISPLAYS = new java.util.WeakHashMap<>();
    static Consumer<State> onState = packet -> {};

    static Consumer<Ad> onAd = packet -> { };

    record Ad(int vehicle, String url) implements CustomPacketPayload {
        static final Type<Ad> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("create_real_trains", "ad_clip"));
        static final StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Ad> CODEC = StreamCodec.of((buf, ad) -> {
            buf.writeVarInt(ad.vehicle);
            buf.writeUtf(ad.url, 2048);
        }, buf -> new Ad(buf.readVarInt(), buf.readUtf(2048)));

        @Override
        public Type<Ad> type() {
            return TYPE;
        }
    }

    private OnboardSystems() {}

    public static void register(IEventBus bus) {
        bus.addListener(OnboardSystems::packets);
        NeoForge.EVENT_BUS.addListener(E235PaLibrary::starting);
        NeoForge.EVENT_BUS.addListener(E5PaLibrary::starting);
        NeoForge.EVENT_BUS.addListener(OnboardAnnouncements::commands);
        NeoForge.EVENT_BUS.addListener(E5Announcements::commands);
        NeoForge.EVENT_BUS.addListener(AtosLibrary::starting);
        NeoForge.EVENT_BUS.addListener(AtosCommands::register);
        NeoForge.EVENT_BUS.addListener(StationVoices::start);
        NeoForge.EVENT_BUS.addListener(AtosPlatform::start);
        NeoForge.EVENT_BUS.addListener(OnboardSystems::tick);
        NeoForge.EVENT_BUS.addListener(OnboardSystems::stopped);
    }

    record State(int vehicle, float velocity, DestinationNames.Route route,
                 float collectorHeight, List<PosterAds.Card> posters,
                 int flowerMonth, long flowerSince, CabLights cabLights, PassengerInfo info, CabReading cab, int snow)
            implements CustomPacketPayload {
        // The E5 also uses the sign bit of the existing speed reading for load inertia.
        // Sound, cab instruments and running effects still read the magnitude.
        public float speed() { return Math.abs(velocity); }

        static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("create_real_trains", "onboard"));

        static final StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of((buf, s) -> {
            buf.writeVarInt(s.vehicle); buf.writeFloat(s.velocity);
            s.route.write(buf);
            buf.writeFloat(s.collectorHeight);
            for (var poster : s.posters) { buf.writeUtf(poster.text(),PosterAds.TEXT_LIMIT); buf.writeVarInt(poster.map()+1); }
            buf.writeByte(s.flowerMonth);
            if (s.flowerMonth != 0) buf.writeVarLong(s.flowerSince);
            buf.writeEnum(s.cabLights);
            s.info.write(buf);
            CabReading.write(buf,s.cab);
            buf.writeVarInt(s.snow);
        }, buf -> {
            int vehicle=buf.readVarInt();
            float speed=buf.readFloat();
            var route=DestinationNames.Route.read(buf);
            float height=buf.readFloat();
            var posters = new java.util.ArrayList<PosterAds.Card>(PosterAds.SLOTS);
            for (int i=0;i<PosterAds.SLOTS;i++) posters.add(new PosterAds.Card(buf.readUtf(PosterAds.TEXT_LIMIT),buf.readVarInt()-1));
            int month = buf.readUnsignedByte();
            long since = month == 0 ? 0L : buf.readVarLong();
            return new State(vehicle,speed,route,height,posters,month,since,buf.readEnum(CabLights.class),PassengerInfo.read(buf),
                CabReading.read(buf),buf.readVarInt() & RoofSnow.MASK);
        });
        @Override public Type<State> type() { return TYPE; }
    }

    private static void packets(RegisterPayloadHandlersEvent event) {
        event.registrar("14").playToClient(Ad.TYPE, Ad.CODEC, (p, ctx) -> onAd.accept(p));
        event.registrar("15").playToClient(State.TYPE, State.CODEC, (p, ctx) -> onState.accept(p));
    }

    private static final class Telemetry {
        String video = "";
        long nextAdSync;
        final RoofSnow snow = new RoofSnow();
        int flowerMonth;
        long flowerSince;
        final Map<UUID,java.util.Set<Integer>> knownMaps = new HashMap<>();
    }

    private static void stopped(ServerStoppedEvent event) {
        StationVoices.stop();
        E5Announcements.clear();
        ACTIVE.clear();
        DISPLAYS.clear();
    }

    static String nextStationKey(Train train, net.minecraft.server.MinecraftServer server) {
        if (train.navigation.destination!=null && !DispatchPlans.technicalStop(train,train.runtime.currentEntry))
            return train.navigation.destination.name;
        var schedule=train.runtime.getSchedule();
        if (schedule==null || train.runtime.completed) return "";
        var current=DispatchPlans.atTechnicalStop(train)?null:train.getCurrentStation();
        int count=schedule.entries.size();
        for (int k=0;k<count;k++) {
            int index=train.runtime.currentEntry+k;
            if (!schedule.cyclic && index>=count) break;
            if (!(schedule.entries.get(Math.floorMod(index,count)).instruction instanceof DestinationInstruction stop)
                    || DispatchPlans.technicalStop(train,Math.floorMod(index,count))) continue;
            String key=stop.getFilter();
            if (key.contains("*") || key.contains("?")) {
                var station=net.createtraincontrol.lcd.train.StationDoors.get(server).uniqueStation(train.graph,stop);
                if (station==null) return "";
                key=station.name;
            }
            if (current==null || !current.name.equals(key)) return key;
        }
        return "";
    }

    static DestinationNames.Route route(Train train, StationNames names, boolean seibu, String next) {
        var current=DispatchPlans.atTechnicalStop(train)?null:train.getCurrentStation();
        var schedule=train.runtime.getSchedule();
        String terminal=next;
        if (schedule != null && !schedule.cyclic) {
            for (var entry : schedule.entries.reversed()) {
                if (!(entry.instruction instanceof DestinationInstruction stop)) continue;
                var filter = stop.getFilter();
                if (filter.isBlank() || filter.indexOf('*') >= 0 || filter.indexOf('?') >= 0) continue;
                terminal = filter;
                break;
            }
        }
        if (schedule != null && train.runtime.currentTitle != null && !train.runtime.currentTitle.isBlank())
            terminal = train.runtime.currentTitle;
        if (!DestinationNames.isService(terminal)) {
            var direction = ScheduleSigns.of(train.runtime).directionStations();
            if (!direction.isEmpty()) terminal = String.join("・",direction) + "方面";
        }
        if (terminal.isBlank() && current != null) terminal = current.name;
        if (terminal.isBlank() && seibu) terminal = "池袋";
        return new DestinationNames.Route(DestinationNames.station(names,current == null ? "" : current.name),
            DestinationNames.station(names,next),DestinationNames.destination(names,terminal));
    }

    // One block per tick is 72 km/h on the in-game speed display.
    private static final double FLOWER_SPEED = 5.0 / 72;
    private static final java.time.ZoneId TOKYO = java.time.ZoneId.of("Asia/Tokyo");

    static boolean floweringEnd(double signedBlocksPerTick, CabLights lights) {
        return lights == CabLights.TAIL && Math.abs(signedBlocksPerTick) >= FLOWER_SPEED;
    }

    private static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 5 != 0 || !event.getServer().tickRateManager().runsNormally()) return;
        StationVoices.tick(event.getServer());
        var seen = new HashSet<UUID>();
        int month = java.time.LocalDate.now(TOKYO).getMonthValue();
        for (var train : Create.RAILWAYS.trains.values()) {
            if (!net.createrealtrain.E235Formation.isStock(train)) continue;
            boolean backwards = CabLights.backwards(train);
            boolean seibu=net.createrealtrain.Seibu2071.is(train);
            var next=nextStationKey(train,event.getServer());
            var route=route(train,StationNames.get(event.getServer()),seibu,next);
            var info=PassengerInfo.of(train,event.getServer(),route,backwards,next,
                DISPLAYS.computeIfAbsent(train,key -> new TrainVisionCycle()));
            var sign=RailServices.sign(train.id);
            if (!seibu && sign!=null && !sign.destination().isBlank() && !DestinationNames.isService(route.terminal().ja())
                    && ScheduleSigns.of(train.runtime).directionStations().isEmpty()) {
                route=new DestinationNames.Route(route.current(),route.next(),
                    DestinationNames.destination(StationNames.get(event.getServer()),sign.destination()));
            } else if (!seibu && !info.loop() && !info.stops().isEmpty() && info.stops().size()<PassengerInfo.MAX_STOPS
                    && train.runtime.getSchedule()!=null && (train.runtime.currentTitle==null || train.runtime.currentTitle.isBlank())
                    && ScheduleSigns.of(train.runtime).directionStations().isEmpty()) {
                route=new DestinationNames.Route(route.current(),route.next(),info.stops().getLast().name());
            }
            if (net.createrealtrain.E5.is(train)) E5Announcements.tick(event.getServer(), train, route, info, next);
            else if (!seibu) OnboardAnnouncements.tick(event.getServer(),train,route,info,next);
            var unitInfo = info;
            for (var carriage : train.carriages) {
                if (net.createrealtrain.E5.number(carriage) == 1)
                    unitInfo = info.withFinish(net.createrealtrain.E5Stripe.finish(carriage));
                for (var dim : carriage.getPresentDimensions()) {
                    var car = carriage.getDimensional(dim).entity.get();
                    if (car == null || car.getContraption() == null || !(car.level() instanceof ServerLevel level)) continue;
                    var body = E235Layout.bodyInfo(car.getContraption());

                    if (body == null || !body.state().is(E235Stock.BODY.get())) continue;
                    UUID id = car.getUUID();
                    seen.add(id);
                    var reading = ACTIVE.computeIfAbsent(id, key -> new Telemetry());
                    double speed = train.derailed ? 0 : Math.abs(train.speed) * 20;
                    var posters = PosterAds.read(car);
                    PosterAds.share(level,car,posters,reading.knownMaps);
                    boolean reversedCab = E235Layout.isReversed(car.getContraption());
                    var cabLights = CabLights.forCab(E235Layout.isCoach(car.getContraption()), reversedCab,
                        carriage == train.carriages.getFirst(), carriage == train.carriages.getLast(), backwards);
                    int flowers = !seibu && (info.finish()&net.createrealtrain.E235Variant.RAPID)==0
                        && !train.derailed && floweringEnd(train.speed,cabLights) ? month : 0;
                    if (flowers != reading.flowerMonth) {
                        reading.flowerSince = level.getGameTime();
                        reading.flowerMonth = flowers;
                    }
                    float velocity = (float) (net.createrealtrain.Shinkansen.number(carriage) != 0 && train.speed < 0 ? -speed : speed);
                    var packet = new State(car.getId(), velocity, route,
                        net.createrealtrain.E235Power.collectorHeight(car),posters,flowers,reading.flowerSince,cabLights,unitInfo,
                        seibu || E235Layout.isCoach(car.getContraption()) ? null : CabReading.sample(train,car,cabLights),
                        reading.snow.update(level, car, speed));
                    PacketDistributor.sendToPlayersTrackingEntity(car, packet);
                    // A late viewer joins the same world-clock frame without per-tick URL traffic.
                    String url = info.ad() == 0 || info.ad() == MediaLink.VIDEO
                        ? MediaLink.address(MediaLink.displaySource(train, body.nbt())) : "";
                    if (url.length() > 2048) {
                        url = "";
                    }
                    if (!url.equals(reading.video) || !url.isEmpty() && level.getGameTime() >= reading.nextAdSync) {
                        PacketDistributor.sendToPlayersTrackingEntity(car, new Ad(car.getId(), url));
                        reading.video = url;
                        reading.nextAdSync = level.getGameTime() + 40;
                    }
                }
            }
        }
        ACTIVE.keySet().removeIf(id -> !seen.contains(id));
    }
}
