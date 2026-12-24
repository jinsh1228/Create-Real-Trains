package net.createrealtrain.audio.e235;

import java.nio.ByteBuffer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import javax.sound.sampled.AudioFormat;
import net.createtraincontrol.client.sound.VvvfAudio;
import net.createtraincontrol.train.sound.VvvfSynth;
import net.minecraft.client.sounds.AudioStream;

/** The control and gain suppliers only read volatile fields. No world access on the mixer thread. */
public final class E235DriveStream implements AudioStream {
    private static final AudioFormat FORMAT = new AudioFormat(E235DriveSynth.RATE, 16, 1, true, false);
    private final ByteBuffer pcm = ByteBuffer.allocateDirect(2048);
    private final E235DriveSynth voice;
    private final Supplier<VvvfSynth.Control> controls;
    private final DoubleSupplier gain;
    private boolean closed;

    public E235DriveStream(E235DriveSynth voice, Supplier<VvvfSynth.Control> controls, DoubleSupplier gain) {
        this.voice = voice;
        this.controls = controls;
        this.gain = gain;
    }

    @Override public AudioFormat getFormat() { return FORMAT; }

    @Override public synchronized ByteBuffer read(int bytes) {
        if (closed) return null;
        var c = controls.get();
        // Four queued buffers. Keep about 93 ms of motor PCM ahead of the listener,
        // including when the train disappears or its last traction packet goes stale.
        int frames = Math.clamp(bytes / 2, 0, 1024);
        pcm.clear();
        synchronized (voice) {
            voice.render(pcm, frames, c.speedMps(), c.load(), c.powered(), c.braking(), c.supplyRatio(), gain.getAsDouble());
        }
        if (c.braking() && c.powered()) VvvfAudio.BRAKE_FRAMES.addAndGet(frames);
        VvvfAudio.STREAM_FRAMES.addAndGet(frames);
        VvvfAudio.STREAM_READS.incrementAndGet();
        return pcm.flip();
    }

    @Override public synchronized void close() { closed = true; }
}
