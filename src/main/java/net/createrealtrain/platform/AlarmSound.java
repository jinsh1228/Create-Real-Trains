package net.createrealtrain.platform;

import java.util.WeakHashMap;
import net.createrealtrain.E235Sounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

/** Client-only. One positional loop for each loaded, sounding signal, independent of lamp state. */
final class AlarmSound extends AbstractTickableSoundInstance {
    private static final WeakHashMap<AlarmUnit, java.lang.ref.WeakReference<AlarmSound>> voices = new WeakHashMap<>();
    private final AlarmUnit unit;
    private AlarmSound(AlarmUnit unit) {
        super(E235Sounds.PLATFORM_SOS_LOOP.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.unit = unit;
        var at = unit.getBlockPos().getCenter();
        x = at.x; y = at.y; z = at.z;
        volume = .72f;
        looping = true;
        attenuation = SoundInstance.Attenuation.LINEAR;
    }
    static void tick(AlarmUnit unit) {
        var mc = Minecraft.getInstance();
        var manager = mc.getSoundManager();
        if (!unit.getBlockState().getValue(AlarmBlock.ACTIVE)) {
            unit.retrySound = 0;
            var ref = voices.remove(unit);
            var previous = ref == null ? null : ref.get();
            if (previous != null) previous.stop();
            return;
        }
        if (unit.retrySound-- > 0) return;
        unit.retrySound = 12;
        if (mc.player == null || !unit.getBlockPos().closerToCenterThan(mc.player.position(), 40)) return;
        var ref = voices.get(unit);
        var voice = ref == null ? null : ref.get();
        if (voice != null && manager.isActive(voice)) return;
        voice = new AlarmSound(unit);
        voices.put(unit,new java.lang.ref.WeakReference<>(voice));
        manager.play(voice);
    }
    @Override public void tick() {
        if (unit.isRemoved() || unit.getLevel() != Minecraft.getInstance().level
            || !unit.getBlockState().getValue(AlarmBlock.ACTIVE)) stop();
    }
}
