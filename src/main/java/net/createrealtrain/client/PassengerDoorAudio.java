package net.createrealtrain.client;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235DoorCycle;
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

@EventBusSubscriber(modid="create_real_trains",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class PassengerDoorAudio {
    private static final Map<CarriageContraptionEntity,Voice[]> PLAYING=new WeakHashMap<>();

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        E235DoorCycle.client=PassengerDoorAudio::transition;
    }
    private static void transition(E235DoorCycle.Snapshot event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getEntity(event.entity()) instanceof CarriageContraptionEntity car)
                || !E235Layout.isCar(car.getContraption())) return;
        int old = E235Interaction.passengerMask(car);
        E235Interaction.applyPassengerSurfaces(car, event);
        int updates = (event.commanded() | (old ^ event.open())) & 255;
        if (updates == 0) return;
        int age = (int)Math.clamp(mc.level.getGameTime() - event.at(), 0L, (long)E235DoorCycle.LOCK_TICKS);
        var voices = PLAYING.computeIfAbsent(car, ignored -> new Voice[8]);
        var manager = mc.getSoundManager();
        for (int bits = updates; bits != 0; bits &= bits - 1) {
            int id = Integer.numberOfTrailingZeros(bits);
            boolean open = (event.open() & (1 << id)) != 0;
            boolean command = (event.commanded() & (1 << id)) != 0;
            CarRenderer.passengerTransition(car, id, open, age, command);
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
    private static final class Voice extends AbstractTickableSoundInstance {
        final WeakReference<CarriageContraptionEntity> car;
        final Vec3 source;
        Voice(CarriageContraptionEntity vehicle,int door,boolean open) {
            super(sound(vehicle,open),SoundSource.BLOCKS,SoundInstance.createUnseededRandom());
            car=new WeakReference<>(vehicle);
            double side = net.createrealtrain.E5.number(vehicle.getContraption()) != 0 ? 2.93 : 2.45;
            source=E235Layout.point(vehicle.getContraption(),door<4 ? -side : side,4.8,
                E235Layout.passengerDoorZ(vehicle.getContraption(),door));
            volume=.85f;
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
        if (net.createrealtrain.E5.number(car.getContraption()) != 0) {
            return (open ? E235Sounds.E5_OPEN : E235Sounds.E5_CLOSE).get();
        }
        if (Seibu2071.number(car.getContraption())!=0) return (open ? E235Sounds.SEIBU_OPEN : E235Sounds.SEIBU_CLOSE).get();
        return (open ? E235Sounds.CAR_OPEN : E235Sounds.CAR_CLOSE).get();
    }
    private PassengerDoorAudio() {}
}
