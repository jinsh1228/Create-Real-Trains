package net.createrealtrain.diy;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import java.util.HashMap;
import java.util.Map;
import net.createrealtrain.E235Sounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

@EventBusSubscriber(modid="create_real_trains", value=Dist.CLIENT, bus=EventBusSubscriber.Bus.MOD)
public final class PassengerDoorSound {
    private record Source(int entityId, BlockPos anchor) {}
    private static final Map<Source, Voice> voices = new HashMap<>();

    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        PassengerDoorCue.client = PassengerDoorSound::play;
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut logout) -> voices.clear());
    }

    private static void play(PassengerDoorCue cue) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (cue.entityId() >= 0) {
            if (!(mc.level.getEntity(cue.entityId()) instanceof AbstractContraptionEntity vehicle)) return;
            var part = vehicle.getContraption().getBlocks().get(cue.anchor());
            if (part != null) {
                var data = part.nbt() == null ? new CompoundTag() : part.nbt();
                var motion = data.getCompound(PassengerDoorController.MOTION);
                motion.putLong("At",cue.started());
                motion.putFloat("From",cue.from());
                data.put(PassengerDoorController.MOTION,motion);
                if (part.nbt() == null) vehicle.getContraption().getBlocks().put(cue.anchor(),new StructureBlockInfo(part.pos(),part.state(),data));
            }
        }
        var manager = mc.getSoundManager();
        voices.values().removeIf(v -> v.world != mc.level || !manager.isActive(v));
        var source = new Source(cue.entityId(), cue.anchor());
        var previous = voices.remove(source);
        if (previous != null) manager.stop(previous);
        var voice = new Voice(mc.level, cue);
        voices.put(source, voice);
        manager.play(voice);
    }

    private static final class Voice extends AbstractTickableSoundInstance {
        final ClientLevel world;
        final AbstractContraptionEntity vehicle;
        final Vec3 local;
        Voice(ClientLevel world, PassengerDoorCue cue) {
            super((cue.platform() ? (cue.opening() ? E235Sounds.PLATFORM_OPEN : E235Sounds.PLATFORM_CLOSE)
                : (cue.opening() ? E235Sounds.CAR_OPEN : E235Sounds.CAR_CLOSE)).get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.world = world;
            vehicle = world.getEntity(cue.entityId()) instanceof AbstractContraptionEntity car ? car : null;
            var part = vehicle == null ? null : vehicle.getContraption().getBlocks().get(cue.anchor());
            var state = part == null ? world.getBlockState(cue.anchor()) : part.state();
            local = state.getBlock() instanceof PassengerDoorBlock door ?
                Vec3.atBottomCenterOf(cue.anchor()).relative(state.getValue(PassengerDoorBlock.FACING).getClockWise(),
                    (door.width()-1)/2d).add(0, cue.platform() ? 1.2 : 2.32, 0) : Vec3.atCenterOf(cue.anchor());
            volume = .85f;
            tick();
        }
        @Override public void tick() {
            if (Minecraft.getInstance().level != world || vehicle != null && !vehicle.isAlive()) { stop(); return; }
            var p = vehicle == null ? local : vehicle.toGlobalVector(local, 1);
            x = p.x; y = p.y; z = p.z;
        }
    }
    private PassengerDoorSound() {}
}
