package net.createrealtrain.audio.spatial;

import com.simibubi.create.content.contraptions.actors.trainControls.ControlsHandler;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;
import net.createrealtrain.E235Formation;
import net.createrealtrain.E235Layout;
import net.createrealtrain.audio.E235Horn;
import net.createrealtrain.audio.HornSignal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.client.sounds.*;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

final class HornAudio {
    private final CabKey normal = new CabKey("normal", GLFW.GLFW_KEY_KP_1);
    private final CabKey emergency = new CabKey("emergency", GLFW.GLFW_KEY_KP_2);
    private final CabKey normalAlt = new CabKey("normal_alt", GLFW.GLFW_KEY_H);
    private final CabKey emergencyAlt = new CabKey("emergency_alt", GLFW.GLFW_KEY_J);

    void register(RegisterKeyMappingsEvent event) {
        event.register(normal);
        event.register(emergency);
        event.register(normalAlt);
        event.register(emergencyAlt);
    }

    private int request(Minecraft mc) {
        long window = mc.getWindow().getWindow();
        // Sample every binding even when the other horn has priority. A stale press must not retrigger.
        boolean first = normal.held(window) | normalAlt.held(window);
        boolean second = emergency.held(window) | emergencyAlt.held(window);
        return second ? 2 : first ? 1 : 0;
    }

    private final Map<UUID, Bell> playing = new HashMap<>();
    private int lastCab = -1, lastStage;
    private long tick;

    void clear() {
        playing.values().forEach(Bell::closeVoice);
        playing.clear();
        CabKey.resetCab();
        lastCab = -1;
        lastStage = 0;
    }

    void update(Minecraft mc, Vec3 ear, Vec3 velocity) {
        tick++;
        int cabId = -1;
        if (mc.screen == null && mc.isWindowActive() && ControlsHandler.getContraption() instanceof CarriageContraptionEntity cab
            && cab.getCarriage() != null && (E235Formation.isE235(cab.getCarriage().train) || net.createrealtrain.Shinkansen.is(cab.getCarriage().train))) cabId = cab.getId();
        if (cabId != lastCab && lastStage != 0) PacketDistributor.sendToServer(new HornSignal(lastCab, 0));
        if (cabId == -1) CabKey.resetCab();
        int stage = cabId == -1 ? 0 : request(mc);
        if (cabId != -1 && (stage != lastStage || (stage != 0 && (tick % 5 == 0 || cabId != lastCab))))
            PacketDistributor.sendToServer(new HornSignal(cabId, stage));
        lastStage = stage;
        lastCab = cabId;
        playing.values().removeIf(b -> {
            if (tick >= b.expires) b.player.set(E235Horn.Mode.OFF);
            if (b.cab.isRemoved() || b.cab.level() != mc.level || tick >= b.expires + 24
                || (tick > b.started + 24 && !mc.getSoundManager().isActive(b))) {
                b.closeVoice();
                return true;
            }
            Vec3 head = head(b.cab);
            Vec3 axis = head.subtract(ear).normalize();
            var prev = b.cab.getPrevPositionVec();
            Vec3 motion = prev == null ? Vec3.ZERO : b.cab.position().subtract(prev).scale(20);
            b.place(head, 1, Propagation.doppler(axis.dot(motion), axis.dot(velocity)), false);
            return false;
        });
    }

    private static Vec3 head(CarriageContraptionEntity car) {
        return car.toGlobalVector(E235Layout.point(car.getContraption(), 0, 4.4, net.createrealtrain.N700S.number(car.getContraption()) > 0 ? -16.3 : net.createrealtrain.E5.number(car.getContraption()) == 0 ? -16.9 : -7.1), 1);
    }

    void receive(HornSignal signal) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getEntity(signal.entity()) instanceof CarriageContraptionEntity cab)
            || cab.getCarriage() == null || !(E235Formation.isE235(cab.getCarriage().train) || net.createrealtrain.Shinkansen.is(cab.getCarriage().train))
            || !E235Layout.isCar(cab.getContraption())) return;
        var id = cab.getCarriage().train.id;
        var b = playing.get(id);
        if (signal.stage() == 0 && (b == null || b.cab != cab)) return;
        boolean first = b == null || b.cab != cab;
        if (first) {
            if (b != null) b.closeVoice();
            b = new Bell(cab, signal.stage());
            playing.put(id, b);
            b.started = tick;
        }
        b.expires = tick + (signal.stage() == 0 ? 0 : 14);
        b.player.set(E235Horn.Mode.values()[signal.stage()]);
        if (first) {
            b.place(head(cab), 1, 1, true);
            mc.getSoundManager().play(b);
        }
    }

    private static final class Bell extends SpatialAudio.Moving {
        final E235Horn player;
        final CarriageContraptionEntity cab;
        long expires;
        Bell(CarriageContraptionEntity cab, int mode) {
            super(mode == 2 ? "horn_emergency" : "horn_normal");
            this.cab = cab;
            player = new E235Horn(net.createrealtrain.E5.number(cab.getContraption()) != 0,
                    net.createrealtrain.N700S.number(cab.getContraption()) != 0);
        }
        @Override public WeighedSoundEvents resolve(SoundManager m) {
            sound=new Sound(getLocation(),ConstantFloat.of(1),ConstantFloat.of(1),1,Sound.Type.FILE,true,false,144);
            var e=new WeighedSoundEvents(getLocation(),null);
            e.addSound(sound);return e;
        }
        @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary b,Sound s,boolean loop) {
            return CompletableFuture.completedFuture(new AudioStream(){
                final AudioFormat format=new AudioFormat(E235Horn.RATE,16,1,true,false);
                final ByteBuffer buf=ByteBuffer.allocateDirect(4096).order(ByteOrder.LITTLE_ENDIAN);
                boolean closed;
                public AudioFormat getFormat(){return format;}
                public synchronized ByteBuffer read(int bytes) {
                    if(closed)return null;
                    buf.clear();player.render(buf,Math.min(2048,bytes/2),.92);
                    return buf.flip();
                }
                public synchronized void close(){closed=true;}
            });
        }
    }
}
