package net.createrealtrain.integration;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Records actual static-buffer channels from the integrated client's sound executor. */
@EventBusSubscriber(modid = "createrealtrain", value = Dist.CLIENT)
public final class SoundQa {
    private static final Logger LOG = LoggerFactory.getLogger("E235-QA");
    private static final ConcurrentHashMap<String, List<SoundInstance>> PLAYED = new ConcurrentHashMap<>();

    @SubscribeEvent public static void worldSound(PlayLevelSoundEvent.AtPosition event) {
        if (!Boolean.getBoolean("createrealtrain.vehicleQa") || event.getSound() == null) return;
        var id = event.getSound().value().getLocation();
        if (id.getNamespace().equals("createrealtrain"))
            LOG.info("E235 QA level sound {} client={} at={}",id,event.getLevel().isClientSide,event.getPosition());
    }

    @SubscribeEvent public static void requested(PlaySoundEvent event) {
        if (!Boolean.getBoolean("createrealtrain.vehicleQa")) return;
        var original = event.getOriginalSound();
        if (original.getLocation().getNamespace().equals("createrealtrain")) {
            var next = event.getSound();
            LOG.info("E235 QA sound engine request {} result={} source={} at=({}, {}, {})",
                original.getLocation(),next==null ? null : next.getLocation(),original.getSource(),
                original.getX(),original.getY(),original.getZ());
        }
    }

    @SubscribeEvent public static void playing(PlaySoundSourceEvent event) {
        if (!Boolean.getBoolean("createrealtrain.vehicleQa")) return;
        var sound = event.getSound();
        var id = sound.getLocation();
        if (!id.getNamespace().equals("createrealtrain")) return;
        LOG.info("E235 QA channel event={} sample={} source={}",id,sound.getSound().getLocation(),sound.getSource());
        if (sound.getSource() != SoundSource.BLOCKS) return;
        if (!id.equals(sound.getSound().getLocation())) return;
        PLAYED.computeIfAbsent(id.getPath(), unused -> new CopyOnWriteArrayList<>()).add(sound);
        LOG.info("E235 QA OpenAL static source {} ({}, {}, {})", id, sound.getX(), sound.getY(), sound.getZ());
    }

    static int count(String id) { return PLAYED.getOrDefault(id, List.of()).size(); }

    static boolean ready(String id,int minimum,int phaseTicks) {
        if (count(id) >= minimum) return true;
        if (phaseTicks >= 500) throw new IllegalStateException("Timed out waiting for decoded OpenAL " + id + " #" + minimum);
        return false;
    }

    static SoundInstance latest(String id) {
        var sounds = PLAYED.get(id);
        if (sounds == null || sounds.isEmpty()) throw new IllegalStateException("Missing decoded OpenAL source: " + id);
        return sounds.getLast();
    }

    static void requireStopped(Minecraft mc, SoundInstance sound) {
        if (mc.getSoundManager().isActive(sound)) {
            throw new IllegalStateException("Reversal left the old sound playing: " + sound.getLocation());
        }
    }

    /** Read the rendered, centered lens itself from the framebuffer (NativeImage uses ABGR). */
    record Lens(int redPixels,int centerR,int centerG,int centerB,int brightestR,int brightestG,int brightestB) {}

    static Lens lens(Minecraft mc) {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            int x = image.getWidth()/2, y = image.getHeight()/2;
            int dx = Math.max(6, image.getWidth()/18), dy = Math.max(4, image.getHeight()/24);
            int red = 0, best = -256, brightest = 0;
            for (int row=y-dy; row<=y+dy; row++) for (int col=x-dx; col<=x+dx; col++) {
                int abgr = image.getPixelRGBA(col,row);
                int r = abgr & 255, g = (abgr >> 8) & 255, b = (abgr >> 16) & 255;
                if (r > 170 && r > g*1.65 && r > b*1.65) red++;
                int strength = r - Math.max(g,b);
                if (strength > best) { best = strength; brightest = abgr; }
            }
            int center = image.getPixelRGBA(x,y);
            return new Lens(red,center & 255,(center>>8)&255,(center>>16)&255,
                brightest & 255,(brightest>>8)&255,(brightest>>16)&255);
        }
    }

    static int redLensPixels(Minecraft mc) { return lens(mc).redPixels(); }

    private SoundQa() {}
}
