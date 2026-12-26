package net.createrealtrain.audio.e5;

import com.simibubi.create.CreateClient;
import com.simibubi.create.content.trains.entity.Train;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E235Sounds;
import net.createrealtrain.E5;
import net.createrealtrain.Shinkansen;
import net.createrealtrain.audio.spatial.SpatialAudio;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** One non-looping clip per train. The source follows the nearest car without restarting at gangways. */
public final class E5RestoreAudio {
    private final Map<UUID,Voice> voices = new HashMap<>();

    public void receive(E5RestoreSignal signal) {
        if (signal.start()) voices.computeIfAbsent(signal.train(), id -> new Voice(net.createrealtrain.N700S.is(CreateClient.RAILWAYS.trains.get(id))));
        else {
            var voice = voices.get(signal.train());
            if (voice != null) voice.fading = true;
        }
    }

    public void clear() {
        voices.values().forEach(Voice::close);
        voices.clear();
    }

    public void update(Minecraft mc, Vec3 ear, boolean enabled) {
        if (voices.isEmpty()) return;
        if (!enabled) {
            clear();
            return;
        }
        voices.entrySet().removeIf(entry -> {
            var voice = entry.getValue();
            var train = CreateClient.RAILWAYS.trains.get(entry.getKey());
            if (voice.update(mc, train, ear)) return false;
            voice.close();
            return true;
        });
    }

    private static final class Voice extends AbstractTickableSoundInstance {
        private int age, fadeTick;
        private boolean fading;
        private float beforeFade;

        Voice(boolean j) {
            super((j ? E235Sounds.N700S_POWER_RESTORE : E235Sounds.E5_POWER_RESTORE).get(), SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
            looping = false;
            relative = false;
            // The spatial mixer applies the distance curve once, including the quieter outside level.
            attenuation = SoundInstance.Attenuation.NONE;
        }

        @Override public void tick() {}

        boolean update(Minecraft mc, Train train, Vec3 ear) {
            if (isStopped() || age >= 300 || age > 24 && !mc.getSoundManager().isActive(this)) return false;
            if (!fading) {
                if (!Shinkansen.is(train) || train.derailed || !place(mc, train, ear)) fading = true;
            }
            if (fading) {
                if (age == 0 || fadeTick >= E5PowerCycle.FADE_TICKS) return false;
                if (fadeTick == 0) beforeFade = volume;
                volume = beforeFade * E5PowerCycle.fade(++fadeTick);
            }
            if (age++ == 0) mc.getSoundManager().play(this);
            return true;
        }

        private boolean place(Minecraft mc, Train train, Vec3 ear) {
            boolean inside = SpatialAudio.inside(train.id);
            double best = E5PowerCycle.RANGE * E5PowerCycle.RANGE;
            Vec3 source = null;
            if (!inside) for (var carriage : train.carriages) {
                var car = carriage.anyAvailableEntity();
                if (car == null || car.level() != mc.level || car.isRemoved() || car.getContraption() == null
                        || car.position().distanceToSqr(ear) > 56 * 56) continue;
                var body = car.getContraption();
                var origin = E235Layout.center(body);
                double scale = E235Layout.COMPACT_SCALE;
                var eye = car.toLocalVector(ear, 1).subtract(origin).scale(1 / scale);
                double front = Shinkansen.motor(Shinkansen.number(carriage)) ? -21.8 : net.createrealtrain.N700S.number(carriage) != 0 ? -17.35 : -9.72;
                // Include standing passengers in the end vestibules of the longer E5 cars.
                if (Math.abs(eye.x) < 2.87 && eye.y > 1.62 && eye.y < 6
                        && eye.z >= front && eye.z <= 21.8) {
                    inside = true;
                    break;
                }
                double along = Math.clamp(eye.z, front, 21.8);
                var at = car.toGlobalVector(origin.add(0, 1.4 * scale, along * scale), 1);
                double d2 = ear.distanceToSqr(at);
                if (d2 < best) {
                    best = d2;
                    source = at;
                }
            }
            if (inside) source = ear;
            if (source == null) return false;
            float gain = E5PowerCycle.gain(inside, Math.sqrt(best));
            if (age == 0 && gain < .001f) return false;
            volume = age == 0 ? gain : volume + .35f * (gain - volume);
            x = source.x;
            y = source.y;
            z = source.z;
            return true;
        }

        void close() {
            stop();
            if (age != 0) Minecraft.getInstance().getSoundManager().stop(this);
        }
    }
}
