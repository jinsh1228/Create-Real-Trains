package net.createrealtrain.audio.spatial;

import java.util.*;
import java.nio.*;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.client.sounds.*;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.phys.Vec3;

/** One moving-listener sound field per 11-car pass. Never replay a prerecorded pass for every car. */
final class PlatformPass {
    private final Map<UUID,Pass> playing=new HashMap<>();
    // One source per train. Start and playback speed are derived from the approaching cab.
    private record Approach(long tick, double ahead, Vec3 ear) {}
    private final Map<UUID,Approach> approaches = new HashMap<>();
    private final Set<UUID> passed = new HashSet<>();
    private static final class Pass extends AbstractTickableSoundInstance {
        final ApprovedPass track;
        final Vec3 anchor,along;
        final long start;
        long seen;
        boolean alongside;
        PassEnvelope envelope;
        Pass(long tick,Vec3 anchor,Vec3 along,double offset,double right,double pan,double gain) {
            super(net.createrealtrain.E235Sounds.clip("pass_rapid_11"),
                SoundSource.NEUTRAL,SoundInstance.createUnseededRandom());
            this.anchor=anchor;this.along=along;start=seen=tick;
            // PCM rotates the stereo field. Distance gain is updated on the OpenAL source.
            relative=true; attenuation=SoundInstance.Attenuation.NONE;looping=false;
            // Gain belongs to the live OpenAL source, outside the two seconds of prefetch.
            pitch=1;volume=(float)gain;
            track=new ApprovedPass(offset,right,pan,1);
        }
        public void tick(){}
        void volume(double gain) { volume=(float)gain; }
        void rate(double kmh) { pitch=(float)Propagation.passRate(kmh); }
        void end(){stop();Minecraft.getInstance().getSoundManager().stop(this);}
        @Override public WeighedSoundEvents resolve(SoundManager m) {
            sound=new Sound(getLocation(),ConstantFloat.of(1),ConstantFloat.of(1),1,Sound.Type.FILE,true,false,64);
            var list=new WeighedSoundEvents(getLocation(),null);list.addSound(sound);return list;
        }
        @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary b,Sound s,boolean loop) {
            return CompletableFuture.completedFuture(new AudioStream(){
                final AudioFormat format=new AudioFormat(48000,16,2,true,false);
                // Queue two seconds across OpenAL's four buffers so a carriage loading stall
                // cannot exhaust the source in the middle of a pass.
                final ByteBuffer buf=ByteBuffer.allocateDirect(24000 * format.getFrameSize());
                boolean closed;
                public AudioFormat getFormat(){return format;}
                public synchronized ByteBuffer read(int bytes){
                    if(closed)return null;
                    buf.clear();
                    if(track.read(buf,Math.min(bytes,buf.capacity())/format.getFrameSize())==0)return null;
                    return buf.flip();
                }
                public synchronized void close(){closed=true;}
            });
        }
    }
    void clear(){
        for(var p:playing.values())p.end();
        playing.clear();approaches.clear();passed.clear();
    }

    void prune(long tick, Vec3 ear, Set<UUID> trains) {
        playing.entrySet().removeIf(entry -> {
            Pass p = entry.getValue();
            // Distant cars drop out of tracking before the recorded tail finishes. Preserve that
            // tail at the original listening position, even with no visible bogies.
            if (trains.contains(entry.getKey()) && (p.alongside || tick - p.seen <= 8)
                    && (!p.track.fullyRead() || Minecraft.getInstance().getSoundManager().isActive(p))
                    && p.anchor.distanceToSqr(ear) < 72*72 && tick - p.start < 640 && !p.isStopped()) return false;
            p.end();
            return true;
        });
        approaches.entrySet().removeIf(e -> tick - e.getValue().tick > 8);
        passed.removeIf(id -> !playing.containsKey(id) && !approaches.containsKey(id));
    }

    double handle(UUID id,long tick,Vec3 front,Vec3 movement,Vec3 ear,double exterior,
                   double nearest, double speed) {
        var mc=Minecraft.getInstance();
        Pass p=playing.get(id);
        var v=mc.gameRenderer.getMainCamera().getLeftVector();
        Vec3 right=new Vec3(-v.x(),-v.y(),-v.z());
        double kmh = speed * 3.6;
        if (p != null) {
            p.seen = tick;
            // Project the new listener position onto the same rail. Walking along a platform
            // must not sound like walking away from it. A teleport still invalidates the pass.
            Vec3 delta = ear.subtract(p.anchor);
            Vec3 rel = p.along.scale(delta.dot(p.along)).subtract(delta);
            double distance = rel.length();
            if (nearest < 31) p.alongside = true;
            double blend = p.envelope.update(tick, kmh, distance);
            p.rate(p.envelope.speedKmh());
            double gain = Propagation.passLevel(distance) * exterior * Math.sqrt(blend);
            if (gain <= .001) {
                p.end();
                playing.remove(id);
                return 0;
            }
            p.volume(gain);
            p.track.aim(p.along.dot(right),rel.normalize().dot(right),1);
            return blend;
        }
        if (front == null || speed < 1 || exterior <= .005) {
            approaches.remove(id);
            return 0;
        }
        Vec3 axis=movement.normalize();
        double ahead=ear.subtract(front).dot(axis);
        Vec3 anchor=front.add(axis.scale(ahead));
        Vec3 rel=anchor.subtract(ear);
        double d=rel.length();
        if (ahead > 96 || ahead <= 0 || d >= 48) {
            approaches.remove(id);
            return 0;
        }
        var old = approaches.put(id,new Approach(tick, ahead, ear));
        double blend=Propagation.passMix(kmh,d);
        double gain=Propagation.passLevel(d)*exterior*Math.sqrt(blend);
        // Require a real approach. Ignore a mid-train first sighting and a parallel chase.
        if (passed.contains(id) || old == null || old.tick + 1 != tick || gain < .005
                || kmh < 89.5 || ahead > Propagation.PASS_LEAD || ahead < 45
                || old.ahead - ahead < speed / 40 || old.ahead - ahead > speed / 10
                || old.ear.distanceToSqr(ear) > .25) return 0;
        p=new Pass(tick,anchor,axis,Propagation.passOffset(ahead),axis.dot(right),rel.normalize().dot(right),gain);
        p.envelope=new PassEnvelope(tick,ahead,kmh);
        p.rate(kmh);
        playing.put(id,p);
        passed.add(id);
        mc.getSoundManager().play(p);
        return blend;
    }
}
