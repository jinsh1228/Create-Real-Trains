package net.createrealtrain;

import com.simibubi.create.content.trains.entity.Train;
import java.util.HashSet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class E235Sounds {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, "create_real_trains");
    public static final DeferredHolder<SoundEvent, SoundEvent> E_GATE_CLOSE = register("e5_gate_close");
    public static final DeferredHolder<SoundEvent, SoundEvent> E_GATE_OPEN = register("e5_gate_open");
    public static final DeferredHolder<SoundEvent, SoundEvent> J_GATE_CLOSE = register("n700s_gate_close");
    public static final DeferredHolder<SoundEvent, SoundEvent> J_GATE_OPEN = register("n700s_gate_open");
    public static final DeferredHolder<SoundEvent, SoundEvent> PLATFORM_OPEN = register("platform_open");
    public static final DeferredHolder<SoundEvent, SoundEvent> PLATFORM_SOS_LOOP = register("platform_sos_loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> PLATFORM_SOS_END = register("platform_sos_end");
    public static final DeferredHolder<SoundEvent, SoundEvent> PLATFORM_CLOSE = register("platform_close");
    public static final DeferredHolder<SoundEvent, SoundEvent> PLATFORM_OPEN_WIDE = register("platform_open_wide");
    public static final DeferredHolder<SoundEvent, SoundEvent> PLATFORM_CLOSE_WIDE = register("platform_close_wide");
    public static final DeferredHolder<SoundEvent, SoundEvent> E5_OPEN = register("e5_open");
    public static final DeferredHolder<SoundEvent, SoundEvent> E5_CLOSE = register("e5_close");
    public static final DeferredHolder<SoundEvent, SoundEvent> E5_INTERIOR_OPEN = register("e5_interior_open");
    public static final DeferredHolder<SoundEvent, SoundEvent> E5_INTERIOR_CLOSE = register("e5_interior_close");
    public static final DeferredHolder<SoundEvent, SoundEvent> E5_CREW_OPEN = register("e5_crew_open");
    public static final DeferredHolder<SoundEvent, SoundEvent> E5_CREW_CLOSE = register("e5_crew_close");
    public static final DeferredHolder<SoundEvent, SoundEvent> E5_RELEASE = register("e5_release");
    public static final DeferredHolder<SoundEvent, SoundEvent> E5_COUPLE = register("e5_couple");
    public static final DeferredHolder<SoundEvent, SoundEvent> E5_POWER_RESTORE = register("e5_power_restore");
    public static final DeferredHolder<SoundEvent, SoundEvent> N700S_APPROACH = register("n700s_approach");
    public static final DeferredHolder<SoundEvent, SoundEvent> N700S_ATC = register("n700s_atc");
    public static final DeferredHolder<SoundEvent, SoundEvent> E5_ATC = register("e5_atc");
    public static final DeferredHolder<SoundEvent, SoundEvent> N700S_COUPLE = register("n700s_couple");
    public static final DeferredHolder<SoundEvent, SoundEvent> N700S_UNCOUPLE = register("n700s_uncouple");
    public static final DeferredHolder<SoundEvent, SoundEvent> N700S_OPEN = register("n700s_open");
    public static final DeferredHolder<SoundEvent, SoundEvent> N700S_CLOSE = register("n700s_close");
    public static final DeferredHolder<SoundEvent, SoundEvent> N700S_INTERIOR_OPEN = register("n700s_interior_open");
    public static final DeferredHolder<SoundEvent, SoundEvent> N700S_INTERIOR_CLOSE = register("n700s_interior_close");
    public static final DeferredHolder<SoundEvent, SoundEvent> N700S_CREW_OPEN = register("n700s_crew_open");
    public static final DeferredHolder<SoundEvent, SoundEvent> N700S_CREW_CLOSE = register("n700s_crew_close");
    public static final DeferredHolder<SoundEvent, SoundEvent> N700S_RELEASE = register("n700s_release");
    public static final DeferredHolder<SoundEvent, SoundEvent> N700S_POWER_RESTORE = register("n700s_power_restore");
    public static final DeferredHolder<SoundEvent, SoundEvent> CAR_OPEN = register("car_door_open");
    public static final DeferredHolder<SoundEvent, SoundEvent> CAR_CLOSE = register("car_door_close");
    public static final DeferredHolder<SoundEvent, SoundEvent> SEIBU_OPEN = register("seibu_door_open");
    public static final DeferredHolder<SoundEvent, SoundEvent> SEIBU_CLOSE = register("seibu_door_close");

    public static final DeferredHolder<SoundEvent, SoundEvent> E235_BRAKE_RELEASE = register("e235_brake_release");
    public static final DeferredHolder<SoundEvent, SoundEvent> PLATFORM_STAND_BACK = register("platform_stand_back");
    public static final DeferredHolder<SoundEvent, SoundEvent> PLATFORM_WARNING_LOOP = register("platform_stand_back_loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> INFO_UPDATE = register("e235_info_update");
    public static final DeferredHolder<SoundEvent, SoundEvent> E235_EMERGENCY = register("e235_emergency");
    public static final DeferredHolder<SoundEvent,SoundEvent> DEPARTURE_JA = register("e235_departure_ja");
    static { register("e235_departure_metan"); } // Retain /playsound for previews.
    // Static clips also remain addressable individually for sound checks and staged scenes.
    private static final java.util.Map<String, DeferredHolder<SoundEvent, SoundEvent>> CLIPS = new java.util.HashMap<>();
    static {
        for (String id : new String[] {
            "horn_normal", "horn_normal_start", "horn_normal_loop", "horn_normal_end",
            "horn_emergency", "horn_emergency_start", "horn_emergency_loop", "horn_emergency_end",
            "horn_air", "brake_release_long", "brake_apply", "stop",
            "brake_rub", "aux_idle", "compressor_start", "compressor_loop",
            "compressor_end", "pantograph_up", "pantograph_down", "rolling_low",
            "rolling_city", "motor_city", "rolling_fast", "motor_fast",
            "wind", "nose", "bogie", "joint", "joint_balanced",
            "pass_rapid", "pass_yamanote", "pass_0_fast", "departure",
            "arrival", "drive_v3", "drive_dry", "pass_rapid_11",
            "joint_shibuya_1", "joint_shibuya_2", "joint_shibuya_3", "joint_shinjuku_1",
            "joint_shinjuku_2", "joint_shinjuku_3", "joint_tokyo_1", "joint_tokyo_2",
            "joint_tokyo_3", "pass_11_joint_hard", "pass_11_joint_deep", "pass_11_joint_ring",
            "pass_11_joint_city"
        }) CLIPS.put(id, register("e235." + id));
    }

    public static SoundEvent clip(String id) { return CLIPS.get(id).get(); }
    private E235Sounds() {}

    private static DeferredHolder<SoundEvent, SoundEvent> register(String id) {
        return SOUNDS.register(id, SoundEvent::createVariableRangeEvent);
    }

    public static void register(IEventBus bus) {
        SOUNDS.register(bus);
        bus.addListener(net.createrealtrain.audio.e5.E5RestoreSignal::register);
    }

    public static void playInside(Train train, DeferredHolder<SoundEvent,SoundEvent> sound, float volume) {
        var heard=new HashSet<ServerPlayer>();
        for (var carriage:train.carriages) carriage.forEachPresentEntity(car -> {
            var body=car.getContraption();
            if (body==null) return;
            var cabin=new AABB(E235Layout.point(body,-2.67,1.62,-18.20),E235Layout.point(body,2.67,6.30,18.20));
            for (var player:car.level().players()) {
                if (player instanceof ServerPlayer server && (player.getVehicle()==car ||
                        cabin.contains(car.toLocalVector(player.getEyePosition(),1))) && heard.add(server))
                    // Target only this passenger, but follow their entity through the entire sound.
                    server.connection.send(new ClientboundSoundEntityPacket(sound,
                        SoundSource.NEUTRAL,server,volume,1,server.getRandom().nextLong()));
            }
        });
    }
}
