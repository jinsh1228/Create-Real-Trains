package net.createrealtrain.audio.spatial;

import java.nio.*;
import java.io.*;

/** The reference track is lossless. L/R are preserved at right=1 and exchanged at right=-1. */
public final class ApprovedPass {
    private static final short[] WAVE;
    static {
        try(var source=ApprovedPass.class.getResourceAsStream("pass_rapid_11.wav")) {
            if(source==null)throw new FileNotFoundException("pass_rapid_11.wav");
            var b=ByteBuffer.wrap(source.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
            if(b.getInt(0)!=0x46464952 || b.getShort(20)!=1 || b.getShort(22)!=2 ||
                b.getInt(24)!=48000 || b.getShort(34)!=16 || b.getInt(36)!=0x61746164)
                throw new IOException("Expected 48 kHz stereo PCM16");
            WAVE=new short[b.getInt(40)/2];b.position(44);b.asShortBuffer().get(WAVE);
        }catch(IOException ex){throw new ExceptionInInitializerError(ex);}
    }
    private volatile int pos;
    private double orientation,pan,gain;
    private volatile double nextOrientation,nextPan,nextGain;
    public ApprovedPass(double start,double right,double side,double level) {
        aim(right,side,level);orientation=nextOrientation;pan=nextPan;
        pos=(int)(48000*Math.clamp(start,0,10));
        gain=start>.09?0:nextGain;
    }
    public void aim(double right,double side,double level) {
        nextOrientation=Math.clamp(right,-1,1);nextPan=Math.clamp(side,-1,1);
        nextGain=Math.clamp(level,0,1);
    }
    public boolean fullyRead() { return pos == WAVE.length / 2 + PassLength.EXTRA; }
    public int read(ByteBuffer dst,int frames) {
        int cursor=pos;
        int count=Math.min(frames,WAVE.length/2+PassLength.EXTRA-cursor);
        dst.order(ByteOrder.LITTLE_ENDIAN);
        double angle=nextOrientation,side=nextPan,g=nextGain;
        for(int i=0;i<count;i++,cursor++) {
            orientation+=(angle-orientation)*.00075;pan+=(side-pan)*.00075;gain+=(g-gain)*.00052;
            double l=PassLength.sample(WAVE,cursor,0),r=PassLength.sample(WAVE,cursor,1);
            double mid=(l+r)*.5,dif=(l-r)*.5*orientation;
            double shift=pan*(1-Math.abs(orientation));
            dst.putShort((short)Math.round((mid+dif)*gain*(1-Math.max(0,shift)*.80)));
            dst.putShort((short)Math.round((mid-dif)*gain*(1+Math.min(0,shift)*.80)));
        }
        pos=cursor;
        return count;
    }
}
