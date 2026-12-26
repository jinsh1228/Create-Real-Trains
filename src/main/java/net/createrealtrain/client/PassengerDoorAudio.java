package net.createrealtrain.client;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.WeakHashMap;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235DoorCycle;
import net.createrealtrain.E5;
import net.createrealtrain.N700S;
import net.createrealtrain.Shinkansen;
import net.minecraft.sounds.SoundEvent;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E235Interaction;
import net.createrealtrain.E235Sounds;
import net.createrealtrain.Seibu2071;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

@EventBusSubscriber(modid="create_real_trains",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class PassengerDoorAudio {
    private static final Map<CarriageContraptionEntity,Voice[]> PLAYING=new WeakHashMap<>();
    // Key by the door on the car. Two adjacent cab leaves must not silence one another.
    private static final Map<CarriageContraptionEntity, Map<Vec3, Voice>> LOCAL = new WeakHashMap<>();

    // N700S door movements use one mechanical effect per direction. One source per
    // consist and command keeps identical samples in adjacent cars from summing in phase.
    record Stroke(UUID train, long at, boolean opening) {}
    record Door(int car, int index) {}
    private static final Map<Stroke, TrainVoice> J_VOICES = new LinkedHashMap<>();

    static final class Sources {
        private final Map<Door, Supplier<Vec3>> positions = new LinkedHashMap<>();

        void put(Door door, Supplier<Vec3> position) { positions.put(door, position); }
        void remove(Door door) { positions.remove(door); }
        boolean empty() { return positions.isEmpty(); }

        Vec3 nearest(Vec3 listener) {
            Vec3 best = null;
            double distance = Double.POSITIVE_INFINITY;
            var it = positions.values().iterator();
            while (it.hasNext()) {
                Vec3 position = it.next().get();
                if (position == null) {
                    it.remove();
                    continue;
                }
                double d = listener.distanceToSqr(position);
                if (d < distance) {
                    best = position;
                    distance = d;
                }
            }
            return best;
        }
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        E235DoorCycle.client=PassengerDoorAudio::transition;
        NeoForge.EVENT_BUS.addListener(PassengerDoorAudio::flush);
    }
    private static void transition(E235DoorCycle.Snapshot event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getEntity(event.entity()) instanceof CarriageContraptionEntity car)
                || !E235Layout.isCar(car.getContraption())) return;
        int old = E235Interaction.passengerMask(car);
        E235Interaction.applyPassengerSurfaces(car, event);
        int updates = (event.commanded() | (old ^ event.open())) & 255;
        if (updates == 0) return;
        boolean j = N700S.number(car.getContraption()) != 0;
        int maxAge = j ? E235DoorCycle.N700S_LOCK_TICKS : E235DoorCycle.LOCK_TICKS;
        int age = (int)Math.clamp(mc.level.getGameTime() - event.at(), 0L, (long)maxAge);
        if (event.commanded() != 0 && age < 8 && E5.number(car.getContraption()) != 0)
            E5DoorAnnouncement.command(car, event);
        var voices = j ? null : PLAYING.computeIfAbsent(car, ignored -> new Voice[8]);
        var manager = mc.getSoundManager();
        for (int bits = updates; bits != 0; bits &= bits - 1) {
            int id = Integer.numberOfTrailingZeros(bits);
            boolean open = (event.open() & (1 << id)) != 0;
            boolean command = (event.commanded() & (1 << id)) != 0;
            CarRenderer.passengerTransition(car, id, open, age, command);
            if (j) {
                var door = new Door(car.getId(), id);
                // A reversal withdraws only this leaf. Other cars in the stroke may still be moving.
                for (var group : J_VOICES.values()) group.sources.remove(door);
                if (command && age < (open ? E235DoorCycle.N700S_OPEN_TICKS : maxAge)) join(car, door, event.at(), open);
                continue;
            }
            if (voices[id] != null) {
                manager.stop(voices[id]);
                voices[id] = null;
            }
            if (!command || age >= E235DoorCycle.LOCK_TICKS) continue;
            var voice = new Voice(car, id, open);
            // Never allocate a voice for the opposite end of a 286 m train.
            if (!voice.audible(mc.gameRenderer.getMainCamera().getPosition())) continue;
            voices[id] = voice;
            manager.play(voice);
        }
    }

    private static void join(CarriageContraptionEntity car, Door door, long at, boolean open) {
        Vec3 local = Voice.passengerSource(car, door.index());
        var listener = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (listener.distanceToSqr(car.toGlobalVector(local, 1)) > 32 * 32) return;
        var member = car.getCarriage();
        UUID train = member == null || member.train == null ? car.getUUID() : member.train.id;
        var key = new Stroke(train, at, open);
        var group = J_VOICES.computeIfAbsent(key, ignored -> new TrainVoice(sound(car, open)));
        var ref = new WeakReference<>(car);
        group.sources.put(door, () -> {
            var vehicle = ref.get();
            return vehicle != null && vehicle.isAlive() && vehicle.level() == Minecraft.getInstance().level
                ? vehicle.toGlobalVector(local, 1) : null;
        });
    }

    /** Wait for the other carriage packets in this tick. Late arrivals join a running
     * source at its current playback position rather than restarting the chime. */
    private static void flush(ClientTickEvent.Post event) {
        if (J_VOICES.isEmpty()) return;
        var mc = Minecraft.getInstance();
        var manager = mc.getSoundManager();
        var it = J_VOICES.values().iterator();
        while (it.hasNext()) {
            var voice = it.next();
            if (mc.level == null || voice.sources.empty() || voice.isStopped()) {
                if (voice.played) manager.stop(voice);
                it.remove();
            } else if (!voice.played) {
                voice.tick();
                if (voice.isStopped()) it.remove();
                else {
                    voice.played = true;
                    manager.play(voice);
                }
            } else if (!manager.isActive(voice)) it.remove();
        }
    }

    private static final class TrainVoice extends AbstractTickableSoundInstance {
        final Sources sources = new Sources();
        boolean played;

        TrainVoice(SoundEvent sound) {
            super(sound, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            volume = .85f;
        }

        @Override public void tick() {
            var position = sources.nearest(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
            if (position == null) {
                stop();
                return;
            }
            x = position.x; y = position.y; z = position.z;
        }
    }

    public static void interior(CarriageContraptionEntity car, Vec3 local, boolean open) {
        localDoor(car, local, (N700S.number(car.getContraption()) != 0
            ? (open ? E235Sounds.N700S_INTERIOR_OPEN : E235Sounds.N700S_INTERIOR_CLOSE)
            : (open ? E235Sounds.E5_INTERIOR_OPEN : E235Sounds.E5_INTERIOR_CLOSE)).get(), .49f);
    }

    public static void crew(CarriageContraptionEntity car, Vec3 local, boolean open) {
        localDoor(car, local, (N700S.number(car.getContraption()) != 0
            ? (open ? E235Sounds.N700S_CREW_OPEN : E235Sounds.N700S_CREW_CLOSE)
            : (open ? E235Sounds.E5_CREW_OPEN : E235Sounds.E5_CREW_CLOSE)).get(), .60f);
    }

    private static void localDoor(CarriageContraptionEntity car, Vec3 local, SoundEvent sound, float gain) {
        var mc = Minecraft.getInstance();
        if (mc.level != car.level() || !car.isAlive() || Shinkansen.number(car.getContraption()) == 0) return;
        var voice = new Voice(car, local, sound, gain);
        if (!voice.audible(mc.gameRenderer.getMainCamera().getPosition())) return;
        var doors = LOCAL.computeIfAbsent(car, ignored -> new java.util.HashMap<>());
        var previous = doors.get(local);
        var manager = mc.getSoundManager();
        if (previous != null) {
            if (previous.getLocation().equals(voice.getLocation())
                    && (previous.started == voice.started || manager.isActive(previous))) return;
            manager.stop(previous);
        }
        doors.put(local, voice);
        manager.play(voice);
    }

    private static final class Voice extends AbstractTickableSoundInstance {
        final WeakReference<CarriageContraptionEntity> car;
        final Vec3 source;
        final long started;
        Voice(CarriageContraptionEntity vehicle,int door,boolean open) {
            this(vehicle, passengerSource(vehicle, door), sound(vehicle, open), .85f);
        }
        private static Vec3 passengerSource(CarriageContraptionEntity vehicle, int door) {
            double side = Shinkansen.number(vehicle.getContraption()) != 0 ? 2.93 : 2.45;
            return E235Layout.point(vehicle.getContraption(), door < 4 ? -side : side, 4.8,
                E235Layout.passengerDoorZ(vehicle.getContraption(), door));
        }
        Voice(CarriageContraptionEntity vehicle, Vec3 local, SoundEvent event, float gain) {
            super(event, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            car = new WeakReference<>(vehicle);
            source = local;
            started = vehicle.level().getGameTime();
            volume = gain;
            tick();
        }
        boolean audible(Vec3 listener) {
            // The clips attenuate to zero at 16 blocks. Allow the listener to approach during playback.
            return listener.distanceToSqr(x,y,z) <= 32 * 32;
        }
        @Override public void tick() {
            var entity=car.get();
            if(entity==null || !entity.isAlive()) {stop();return;}
            var at=entity.toGlobalVector(source,1);
            x=at.x; y=at.y; z=at.z;
        }
    }
    private static net.minecraft.sounds.SoundEvent sound(CarriageContraptionEntity car,boolean open) {
        if (N700S.number(car.getContraption()) != 0)
            return (open ? E235Sounds.N700S_OPEN : E235Sounds.N700S_CLOSE).get();
        if (net.createrealtrain.E5.number(car.getContraption()) != 0) {
            return (open ? E235Sounds.E5_OPEN : E235Sounds.E5_CLOSE).get();
        }
        if (Seibu2071.number(car.getContraption())!=0) return (open ? E235Sounds.SEIBU_OPEN : E235Sounds.SEIBU_CLOSE).get();
        return (open ? E235Sounds.CAR_OPEN : E235Sounds.CAR_CLOSE).get();
    }
    private PassengerDoorAudio() {}
}
