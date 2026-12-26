package net.createtraincontrol.client.sound;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import javax.sound.sampled.AudioFormat;
import com.simibubi.create.CreateClient;
import net.createrealtrain.audio.e5.E5CabinMix;
import net.createrealtrain.client.E5Listener;
import net.createtraincontrol.registry.CTTrains;
import net.createtraincontrol.train.sound.DriveSoundState;
import net.createtraincontrol.train.sound.TrainSoundConfig;
import net.createtraincontrol.train.sound.TrainSoundPacket;
import net.createtraincontrol.train.sound.VvvfProfile;
import net.createtraincontrol.train.sound.VvvfSynth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;

public final class VvvfAudio {
    private static final Map<UUID, Voice> VOICES = new HashMap<>();
    public static final AtomicLong STREAM_READS = new AtomicLong();
    public static final AtomicLong STREAM_FRAMES = new AtomicLong();
    public static final AtomicLong BRAKE_FRAMES = new AtomicLong();
    public static final AtomicLong PACKET_GAP_BRIDGES = new AtomicLong();
    private static net.minecraft.client.multiplayer.ClientLevel session;
    private static boolean sessionEnabled;
    private record Candidate(UUID id, String type, Vec3 position, double speed, double distance, DriveSoundState state, E5CabinMix cabin) { }

    private VvvfAudio() { }

    public static boolean enabled() {
        var level = Minecraft.getInstance().level;
        // Read each time, so turning the sound on or off in the config takes effect while the game runs.
        boolean on = level != null && TrainSoundConfig.ENABLED.get() && net.createtraincontrol.train.TrainTraction.enabled();
        if (session != level || on != sessionEnabled) {
            clear();
            session = level;
            sessionEnabled = on;
        }
        return sessionEnabled;
    }

    public static void tick(ClientTickEvent.Post event) {
        net.createtraincontrol.train.TrainTraction.pruneClient();
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !enabled() || TrainSoundConfig.VOLUME.get() == 0) {
            clear();
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        TrainSoundPacket.prune();
        var candidates = new HashMap<UUID, Candidate>();
        double range = TrainSoundConfig.RANGE.get();
        // Drive state includes the inverter family even when the train is coasting.
        for (UUID id : TrainSoundPacket.trackedTrains()) {
            var train = CreateClient.RAILWAYS.trains.get(id);
            double speed = TrainSoundPacket.speedMps(id);
            if (train == null || train.derailed || !TrainSoundPacket.fresh(id) || (speed < .002)) {
                continue;
            }
            boolean e5 = net.createrealtrain.Shinkansen.is(train);
            var listener = e5 ? mc.gameRenderer.getMainCamera().getPosition() : mc.player.position();
            var room = e5 ? E5Listener.cabin(id) : null;
            if (room != null) {
                candidates.put(id, new Candidate(id, TrainSoundPacket.profile(id, "igbt"), Vec3.ZERO,
                        speed, 0, TrainSoundPacket.client(id), room));
                continue;
            }
            for (var carriage : train.carriages) {
                var car = carriage.getDimensionalIfPresent(mc.level.dimension());
                Vec3 position = car == null ? null : car.leadingAnchor();
                if (position == null) {
                    continue;
                }
                if (e5 && car.trailingAnchor() != null) {
                    // Project onto the near side of each car. A point at the leading axle alone
                    // jumps by 32 m as the next vehicle comes past a stationary listener.
                    var axis = car.trailingAnchor().subtract(position);
                    double length = axis.length();
                    if (length > .1) {
                        var unit = axis.scale(1 / length);
                        double along = listener.subtract(position).dot(unit);
                        position = position.add(unit.scale(Math.clamp(along, -4, length + 4)));
                    }
                }
                double distance = position.distanceToSqr(listener);
                if (!Double.isFinite(distance) || distance > range * range
                    || candidates.containsKey(id) && candidates.get(id).distance() <= distance) {
                    continue;
                }
                candidates.put(id, new Candidate(id, TrainSoundPacket.profile(id, "igbt"), position,
                    speed, distance, TrainSoundPacket.client(id), null));
            }
        }
        var nearest = new ArrayList<>(candidates.values());
        nearest.sort(Comparator.comparingDouble(Candidate::distance).thenComparing(Candidate::id));
        var selected = new java.util.HashSet<UUID>();
        for (int i = 0; i < Math.min(TrainSoundConfig.VOICES.get(), nearest.size()); i++) {
            var candidate = nearest.get(i);
            selected.add(candidate.id());
            Voice voice = VOICES.get(candidate.id());
            if (voice != null && (!voice.type.equals(candidate.type()) || (voice.room != null) != (candidate.cabin() != null)
                    || voice.shinkansen !=
                    net.createrealtrain.Shinkansen.is(CreateClient.RAILWAYS.trains.get(candidate.id())))) {
                voice.finish();
                VOICES.remove(candidate.id());
                voice = null;
            }
            if (voice == null && VOICES.size() < TrainSoundConfig.VOICES.get()) {
                voice = new Voice(candidate.id(), candidate.type(), candidate.cabin());
                voice.update(candidate);
                VOICES.put(candidate.id(), voice);
                mc.getSoundManager().play(voice);
            }
            if (voice != null) {
                voice.update(candidate);
            }
        }
        var iterator = VOICES.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var voice = entry.getValue();
            if (!selected.contains(entry.getKey())) {
                var train = CreateClient.RAILWAYS.trains.get(entry.getKey());
                var state = TrainSoundPacket.client(entry.getKey());
                // Bridge only a short loss while our independent server traction state is still fresh.
                boolean bridge = !candidates.containsKey(entry.getKey()) && train != null
                    && !train.derailed && voice.missingTicks < 20
                    && (state.mode() == DriveSoundState.TRACTION || state.mode() == DriveSoundState.BRAKE)
                    && state.supply() > 0 && (voice.room != null ? E5Listener.cabin(entry.getKey()) != null
                    : mc.player.distanceToSqr(voice.getX(), voice.getY(), voice.getZ()) <= range * range);
                if (bridge) {
                    voice.missingTicks++;
                    voice.control = VvvfSynth.Control.from(TrainSoundPacket.speedMps(entry.getKey()), state);
                    PACKET_GAP_BRIDGES.incrementAndGet();
                } else {
                    voice.control = VvvfSynth.SILENT;
                    voice.expiry--;
                }
            }
            if (voice.expiry <= 0 || voice.isStopped()) {
                voice.finish();
                iterator.remove();
            } else if (mc.getSoundManager().isActive(voice)) {
                voice.retryDelay = 40;
                voice.retryAt = ++voice.age + 20;
            } else if (++voice.age >= voice.retryAt) {
                mc.getSoundManager().play(voice);
                voice.retryAt = voice.age + voice.retryDelay;
                voice.retryDelay = Math.min(200, voice.retryDelay * 2);
            }
        }
    }

    /** Suppress the shared carriage loop only while this E5 actually has a dedicated voice. */
    public static boolean e5Active(UUID id) {
        Voice voice = VOICES.get(id);
        return voice != null && voice.shinkansen && !voice.isStopped() && voice.control.speedMps() > .02;
    }

    public static int voices() {
        return VOICES.size();
    }

    static double frequency(UUID train) {
        var voice = VOICES.get(train);
        if (voice == null) {
            return 0;
        }
        if (voice.siemensV23 != null) {
            synchronized (voice.siemensV23) {
                return voice.siemensV23.frequency();
            }
        }
        if (voice.sharedAdvanced != null) {
            synchronized (voice.sharedAdvanced) {
                return voice.sharedAdvanced.frequency();
            }
        }
        if (voice.sharedSynth == null) {
            return 0;
        }
        synchronized (voice.sharedSynth) {
            return voice.sharedSynth.frequency();
        }
    }

    public static void clear() {
        VOICES.values().forEach(Voice::finish);
        VOICES.clear();
    }

    public static void disconnect() {
        clear();
        session = null;
        sessionEnabled = false;
    }

    /** Distance in blocks within which the motor sound is not faded beyond Minecraft's attenuation. */
    static final double FALLOFF_NEAR = 8;

    static final class Voice extends AbstractTickableSoundInstance {
        final String type;
        final VvvfProfile profile;
        final long seed;
        final VvvfSynth sharedSynth;
        final ConventionalPwmSynth sharedAdvanced;
        final SicV7Audio sicV7;
        final net.createtraincontrol.train.sound.ResistanceControlSynth resistance;
        final SiemensGtoV23Audio siemensV23;
        final net.createtraincontrol.train.sound.TractionMotorSynth motor;
        final UUID e235Id;
        final boolean shinkansen, n700s;
        volatile double cabin;
        volatile E5CabinMix room;
        private double lastRange = Double.NaN;
        private final net.createrealtrain.audio.e5.E5PassBy encounter;
        final net.createrealtrain.audio.e235.E235DriveSynth e235Synth;
        volatile double e235Mix;
        volatile double motorVolume;
        volatile VvvfSynth.Control control = VvvfSynth.SILENT;
        int expiry = 12;
        int missingTicks;
        int age;
        int retryAt = 20;
        int retryDelay = 40;

        Voice(UUID train, String type) {
            this(train, type, null);
        }

        Voice(UUID train, String type, E5CabinMix cabinMix) {
            super(CTTrains.VVVF_AUDIO.get(), SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
            this.type = type;
            room = cabinMix;
            if (room != null) {
                relative = true;
                attenuation = SoundInstance.Attenuation.NONE;
            }
            seed = train.getMostSignificantBits() ^ train.getLeastSignificantBits();
            profile = VvvfProfiles.get(type);
            boolean resistor = type.equals(net.createtraincontrol.train.sound.VvvfVariants.RESISTANCE);
            resistance = resistor ? new net.createtraincontrol.train.sound.ResistanceControlSynth(seed) : null;
            sicV7 = net.createtraincontrol.train.sound.VvvfVariants.generation(type).equals("sic")
                ? new SicV7Audio(seed) : null;
            siemensV23 = !resistor && type.equals(net.createtraincontrol.train.sound.VvvfVariants.SIEMENS_GTO_1000) && TrainSoundConfig.PWM_MOTOR.get()
                ? new SiemensGtoV23Audio() : null;
            motor = resistor || sicV7 != null || siemensV23 != null ? null : new net.createtraincontrol.train.sound.TractionMotorSynth();
            sharedAdvanced = !resistor && siemensV23 == null && !net.createtraincontrol.train.sound.VvvfVariants.generation(type).equals("sic") && TrainSoundConfig.PWM_MOTOR.get()
                ? new ConventionalPwmSynth(profile, seed, profile.pwmLevels() == 3) : null;
            sharedSynth = resistor || sharedAdvanced != null || siemensV23 != null ? null : new VvvfSynth(profile, seed);
            looping = true;
            volume = TrainSoundConfig.VOLUME.get().floatValue();
            pitch = 1;
            var e235Train = CreateClient.RAILWAYS.trains.get(train);
            shinkansen = net.createrealtrain.Shinkansen.is(e235Train);
            n700s = net.createrealtrain.N700S.is(e235Train);
            encounter = shinkansen ? new net.createrealtrain.audio.e5.E5PassBy() : null;
            if (net.createrealtrain.E235Formation.isE235(e235Train)
                    && e235Train.carriages.stream().anyMatch(net.createrealtrain.E235Formation::isE235Motor)) {
                e235Id = train;
                e235Synth = new net.createrealtrain.audio.e235.E235DriveSynth(train.hashCode());
            } else {
                e235Id = null;
                e235Synth = null;
            }
        }

        void update(Candidate candidate) {
            if (shinkansen) {
                room = candidate.cabin();
                cabin = room == null ? 0 : 1;
                double range = Math.sqrt(candidate.distance());
                double radial = Double.isNaN(lastRange) ? 0 : Math.clamp((range - lastRange) * 20, -90, 90);
                double targetPitch = cabin > 0 ? 1 : 343 / (343 + radial);
                pitch += (float) ((targetPitch - pitch) * .38);
                encounter.track(range, candidate.speed(), cabin > 0);
                lastRange = range;
            }
            motorVolume = TrainSoundConfig.MOTOR_VOLUME.get() * ExteriorRunningSound.driveGain(candidate.id());
            x = candidate.position().x;
            y = candidate.position().y;
            z = candidate.position().z;
            // Fades with distance as the running noise does (CarriageRailSoundMixin): full within 8 blocks, then as 1/sqrt(d),
            // on top of Minecraft's own linear attenuation.
            float falloff = (float) Math.sqrt(Math.min(1, FALLOFF_NEAR / Math.max(1e-3, Math.sqrt(candidate.distance()))));
            float baseVol = TrainSoundConfig.VOLUME.get().floatValue();
            if (shinkansen) {
                baseVol = Math.min(1f, baseVol * (cabin > 0 ? 1.72f : 1.46f));
            } else if (e235Synth != null) {
                baseVol = Math.min(1f, baseVol * (net.createrealtrain.audio.spatial.SpatialAudio.inside(e235Id) ? 1.65f : 1.45f));
                e235Mix = net.createrealtrain.audio.spatial.SpatialAudio.driveGain(e235Id);
            }
            volume = baseVol * falloff;
            var state = candidate.state();
            control = VvvfSynth.Control.from(candidate.speed(), state);
            expiry = 12;
            missingTicks = 0;
        }

        void finish() {
            control = VvvfSynth.SILENT;
            stop();
            Minecraft.getInstance().getSoundManager().stop(this);
        }

        @Override
        public void tick() {
            if (e235Synth != null) {
                e235Mix = net.createrealtrain.audio.spatial.SpatialAudio.driveGain(e235Id);
            }
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public WeighedSoundEvents resolve(SoundManager manager) {
            sound = new Sound(getLocation(), ConstantFloat.of(1), ConstantFloat.of(1), 1, Sound.Type.FILE,
                true, false, TrainSoundConfig.RANGE.get());
            var event = new WeighedSoundEvents(getLocation(), "subtitle.create_real_trains.vvvf");
            event.addSound(sound);
            return event;
        }

        @Override
        public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean looping) {
            if (n700s) {
                return CompletableFuture.completedFuture(new net.createrealtrain.audio.n700s.N700SDriveStream(
                    () -> control, () -> motorVolume / .35, () -> cabin, encounter, room == null ? null : () -> room));
            }
            if (shinkansen) {
                return CompletableFuture.completedFuture(new net.createrealtrain.audio.e5.E5DriveStream(
                    () -> control, () -> motorVolume / .35, () -> cabin, encounter, room == null ? null : () -> room));
            }
            if (e235Synth != null) {
                return CompletableFuture.completedFuture(new net.createrealtrain.audio.e235.E235DriveStream(e235Synth,
                    () -> control, () -> e235Mix * motorVolume / .35));
            }
            return CompletableFuture.completedFuture(new Stream(this));
        }
    }

    /** Minecraft uploads each returned buffer before asking for the next one. */
    private static final class Stream implements AudioStream {
        private static final int FRAMES = 2048;
        private static final AudioFormat FORMAT = new AudioFormat(VvvfSynth.SAMPLE_RATE, 16, 1, true, false);
        private final ByteBuffer pcm = ByteBuffer.allocateDirect(FRAMES * 2).order(ByteOrder.LITTLE_ENDIAN);
        private final Voice voice;
        private final VvvfSynth synth;
        private final ConventionalPwmSynth advanced;
        private final SicV7Audio sicV7;
        private boolean closed;

        Stream(Voice voice) {
            this.voice = voice;
            advanced = voice.sharedAdvanced;
            synth = voice.sharedSynth;
            sicV7 = voice.sicV7;
        }

        @Override
        public AudioFormat getFormat() {
            return FORMAT;
        }

        @Override
        public synchronized ByteBuffer read(int requestedBytes) {
            if (closed) {
                return null;
            }
            int frames = Math.min(FRAMES, Math.max(0, requestedBytes / 2));
            pcm.clear();
            var control = voice.control;
            if (voice.resistance != null) {
                synchronized (voice.resistance) {
                    voice.resistance.render(pcm, frames, control, voice.motorVolume / .35);
                }
                pcm.flip();
                STREAM_READS.incrementAndGet();
                STREAM_FRAMES.addAndGet(frames);
                return pcm;
            }
            if (voice.siemensV23 != null) {
                synchronized (voice.siemensV23) {
                    voice.siemensV23.render(pcm, frames, control, voice.motorVolume / .35);
                }
            } else if (advanced != null) {
                synchronized (advanced) {
                    advanced.render(pcm, frames, control);
                }
            } else {
                synchronized (synth) {
                    synth.render(pcm, frames, control);
                }
            }
            if (sicV7 != null) {
                synchronized (sicV7) {
                    sicV7.mix(pcm, frames, control, voice.motorVolume / .35);
                }
            } else if (voice.motor != null) {
                synchronized (voice.motor) {
                    voice.motor.mix(pcm, frames, control, voice.motorVolume);
                }
            }
            if (control.braking() && control.powered()) {
                BRAKE_FRAMES.addAndGet(frames);
            }
            pcm.flip();
            STREAM_READS.incrementAndGet();
            STREAM_FRAMES.addAndGet(frames);
            return pcm;
        }

        @Override
        public synchronized void close() {
            closed = true;
        }
    }
}
