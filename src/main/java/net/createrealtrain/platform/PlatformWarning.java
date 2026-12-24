package net.createrealtrain.platform;

import net.createrealtrain.E235Sounds;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;

/** One preloaded OpenAL loop per listener, independent of rendering stalls and sensor packet timing. */
@EventBusSubscriber(modid="create_real_trains", value=Dist.CLIENT)
public final class PlatformWarning {
    private static Level heard;
    private static Voice voice;

    static void hear(GateBank bank) {
        var player=Minecraft.getInstance().player;
        if (player==null || heard==bank.getLevel()) return;
        for (int i=0;i<4;i++) {
            if (bank.detected(i) && bank.center(i).add(0,bank.height()*.85,0).distanceToSqr(player.position())
                    <= PlatformChimes.RANGE * PlatformChimes.RANGE) {
                heard=bank.getLevel();
                return;
            }
        }
    }

    @SubscribeEvent public static void started(PlaySoundSourceEvent event) {
        if (event.getSound() instanceof Voice v) v.start=Util.getMillis();
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        var manager=mc.getSoundManager();
        if (mc.isPaused()) return;
        boolean active=heard!=null && heard==mc.level && mc.player!=null;
        heard=null;
        if (voice!=null && (voice.level!=mc.level || voice.isStopped() || !manager.isActive(voice))) {
            manager.stop(voice);
            voice=null;
        }
        if (active) {
            if (voice==null) {
                voice=new Voice(mc.level);
                manager.play(voice);
            }
            voice.end=0;
            if (voice.subtitle--<=0) {
                mc.player.displayClientMessage(Component.translatable("subtitles.create_real_trains.platform_stand_back"),true);
                voice.subtitle=22;
            }
        } else if (voice!=null) voice.finishPhrase();
    }

    private static final class Voice extends AbstractTickableSoundInstance {
        final Level level;
        volatile long start;
        long end;
        int subtitle;

        Voice(Level level) {
            super(E235Sounds.PLATFORM_WARNING_LOOP.get(),SoundSource.BLOCKS,SoundInstance.createUnseededRandom());
            this.level=level;
            relative=true;
            attenuation=SoundInstance.Attenuation.NONE;
            looping=true;
            volume=.95f;
        }

        void finishPhrase() {
            // Finish the word already in progress. Stop in the reverb before the next onset.
            long now=Util.getMillis();
            if (start==0) { stop(); return; }
            if (end==0) {
                long phase=Math.floorMod(now-start,2300L);
                end=now+Math.max(0,(phase<1100 ? 1010 : 2110)-phase);
            }
            if (now>=end) stop();
        }

        @Override public void tick() {
            if (level!=Minecraft.getInstance().level) stop();
        }
    }

    private PlatformWarning() {}
}
