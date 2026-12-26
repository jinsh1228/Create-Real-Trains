package net.createrealtrain.audio;

import java.io.*;
import java.nio.*;

/** Sample-accurate 44.1 kHz horn with loop, mid-cycle note-off and second-stage priority. */
public final class E235Horn {
    public static final int RATE = 44100;
    public enum Mode {OFF, NORMAL, EMERGENCY}
    private static final short[][][] SAMPLES = load("horn.bin");
    private static final class Shinkansen {
        static final short[][][] SAMPLES = load("e5/horn.bin");
    }
    private static final class JSeries {
        static final short[][][] SAMPLES = load("n700s/horn.bin");
    }
    private final short[][][] bank;

    public E235Horn() { this(false); }

    public E235Horn(boolean e5) {
        this(e5, false);
    }

    public E235Horn(boolean e5, boolean n700s) {
        bank = n700s ? JSeries.SAMPLES : e5 ? Shinkansen.SAMPLES : SAMPLES;
    }

    private static short[][][] load(String resource) {
        short[][][] samples = new short[2][3][];
        try(var in=new DataInputStream(new BufferedInputStream(
                java.util.Objects.requireNonNull(E235Horn.class.getResourceAsStream(resource))))) {
            for(short[][] horn:samples)
                for(int j=0;j<3;j++) {
                    short[] x=new short[in.readInt()];
                    for(int k=0;k<x.length;k++)x[k]=in.readShort();
                    horn[j]=x;
                }
        } catch(IOException e) {throw new ExceptionInInitializerError(e);}
        return samples;
    }
    private static final class Tone {
        final short[][] bank;
        int pos,tail,age;
        boolean released;
        Tone(short[][] bank,boolean secondStage) {
            this.bank=bank;
            pos=secondStage?Math.round(.146f*RATE):0;
        }
        boolean done(){return released && tail>=bank[2].length;}
        double next() {
            if(done())return 0;
            int start=bank[0].length;
            double body=pos<start?bank[0][pos]:bank[1][pos-start];
            pos++;
            if(pos==start+bank[1].length)pos=start;
            double rise=Math.min(1,age++/352.);
            if(!released)return body*rise;
            double mix=Math.min(1,tail/1100.);
            double end=bank[2][tail++];
            return rise*((1-mix)*body+mix*end);
        }
    }
    private Mode mode=Mode.OFF;
    private Tone live,old;
    private int cross;
    /** Change when the input changes, or call every tick. Repeated presses of the same mode do not restart the sample. */
    public synchronized void set(Mode target) {
        if(target==null || target==mode)return;
        if(target==Mode.OFF) {
            if(live!=null)live.released=true;
        } else {
            old=live;
            live=new Tone(bank[target==Mode.NORMAL?0:1],mode==Mode.NORMAL && target==Mode.EMERGENCY);
            cross=0;
        }
        mode=target;
    }
    public synchronized boolean active(){return live!=null || old!=null;}
    /** Produces a dedicated positional voice. Do not route this into every carriage. */
    public synchronized void render(ByteBuffer pcm,int frames,double gain) {
        pcm.order(ByteOrder.LITTLE_ENDIAN);
        double g=Double.isFinite(gain)?Math.clamp(gain,0.,1.):0;
        for(int i=0;i<frames;i++) {
            double x=live==null?0:live.next();
            if(old!=null){
                double p=++cross/620.;
                x=x*p+old.next()*(1-p);
                if(cross>=620)old=null;
            }
            if(live!=null && live.done())live=null;
            pcm.putShort((short)Math.round(x*g));
        }
    }
}
