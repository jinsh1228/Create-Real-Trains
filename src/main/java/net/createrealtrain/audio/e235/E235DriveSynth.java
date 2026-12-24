package net.createrealtrain.audio.e235;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * E235-0 motor-car voice for Create Real Train. One instance per active train sound.
 * No file playback, train physics or registration. All state belongs to the audio thread.
 */
public final class E235DriveSynth {
    public enum Mode { TRACTION, REGEN, COAST }
    public static final int RATE=44100;
    public static final double MAX_KMH=120.0;
    public static final double KMH_PER_SHAFT_HZ=1.375;
    private static final int SIZE=16384, MASK=SIZE-1;
    private static final double[] SIN=new double[SIZE+1];
    private static final int ROWS,LINES,BANDS,WIDTH;
    private static final double[] ORDER,F1,F2,GAIN;
    private static final float[][] DATA;
    static {
        for(int j=0;j<=SIZE;j++)SIN[j]=Math.sin(2*Math.PI*j/SIZE);
        try(var res=E235DriveSynth.class.getResourceAsStream("e235-drive.bin")) {
            if(res==null)throw new IOException("E235 acoustic bank missing");
            var b=ByteBuffer.wrap(res.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
            if(b.getInt()!=235120 || b.getInt()!=3)throw new IOException("Unsupported E235 bank");
            ROWS=b.getInt(); LINES=b.getInt(); BANDS=b.getInt(); WIDTH=LINES*2+BANDS;
            if(ROWS!=705 || LINES!=38 || BANDS!=34)throw new IOException("Wrong bank dimensions");
            ORDER=new double[LINES];
            for(int j=0;j<LINES;j++)ORDER[j]=b.getFloat();
            F1=new double[BANDS]; F2=new double[BANDS]; GAIN=new double[BANDS];
            double lo=b.getFloat();
            for(int j=0;j<BANDS;j++){
                double hi=b.getFloat(),r=Math.exp(-Math.PI*(hi-lo)*.71/RATE);
                F1[j]=2*r*Math.cos(Math.PI*(hi+lo)/RATE);F2[j]=-r*r;
                GAIN[j]=Math.sqrt((1+F2[j])/(1-F2[j])*((1-F2[j])*(1-F2[j])-F1[j]*F1[j]));
                lo=hi;
            }
            DATA=new float[3][ROWS*WIDTH];
            for(float[] table:DATA)for(int i=0;i<table.length;i++)table[i]=b.getFloat();
            if(b.hasRemaining())throw new IOException("Trailing bytes");
        }catch(IOException ex){throw new ExceptionInInitializerError(ex);}
    }
    private final double[] phase=new double[LINES],near=new double[LINES],far=new double[LINES],
            hz=new double[LINES],step=new double[LINES],a=new double[LINES+BANDS],
            da=new double[LINES+BANDS],u=new double[BANDS],w=new double[BANDS];
    private int seed;
    private double shaft,level,throb,flutter,coarse,grain;
    private boolean start=true;
    public E235DriveSynth(int identity) {
        seed=identity|1;
        for(int j=0;j<LINES;j++){
            phase[j]=(rnd()+.5)*SIZE;
            near[j]=(rnd()+.5)*SIZE;
            far[j]=(rnd()+.5)*SIZE;
        }
    }
    private double rnd(){
        int s=seed;s^=s<<13;s^=s>>>17;s^=s<<5;seed=s;
        return s*(1/4294967296.);
    }
    private static double sin(double p){
        int i=(int)p;
        return SIN[i]+(SIN[i+1]-SIN[i])*(p-i);
    }
    private static double wrap(double x){return x>=SIZE?x-SIZE:x;}
    private static double sat(double v){return Double.isFinite(v)?Math.clamp(v,0.,1.):0;}
    private static double lookup(float[] p,int i,double f){return p[i]+f*((double)p[i+WIDTH]-p[i]);}
    /** CTCS-shaped inputs. Meters per second. The returned PCM replaces the previous drive voice. */
    public void render(ByteBuffer dst,int frames,double speedMps,double load,boolean powered,
                       boolean braking,double supplyRatio,double gain){
        Mode mode=!powered || !(supplyRatio>0) ? Mode.COAST : braking?Mode.REGEN:Mode.TRACTION;
        renderKmh(dst,frames,Math.abs(speedMps)*3.6,mode,load,supplyRatio,gain);
    }
    /** 44.1 kHz, signed mono PCM16 LE. Writes frames*2 bytes at position. Caller clears/flips. */
    public void renderKmh(ByteBuffer dst,int frames,double kmh,Mode mode,double load,double supply,double gain){
        if(frames<0 || frames>dst.remaining()/2)throw new IllegalArgumentException("PCM capacity");
        dst.order(ByteOrder.LITTLE_ENDIAN);
        double target=sat(Math.abs(kmh)/MAX_KMH)*MAX_KMH/KMH_PER_SHAFT_HZ;
        final double requested=sat(gain/2)*2;
        boolean silent = requested == 0 || target == 0;
        double power=mode==Mode.COAST?0:sat(supply)*(.28+.72*sat(load));
        float[] active=DATA[mode.ordinal()], coast=DATA[2];
        while(frames>0){
            // Release the previous tone without pitching it down through a fictitious
            // braking run. Clear the filter tails before the next audible movement.
            if (silent && level < .0001) {
                if (!start) {
                    java.util.Arrays.fill(a, 0);
                    java.util.Arrays.fill(u, 0);
                    java.util.Arrays.fill(w, 0);
                    start = true;
                }
                level = 0;
                while (frames-- > 0) dst.putShort((short)0);
                return;
            }
            int n=Math.min(128,frames);
            if(start)shaft=target;
            if (!silent) shaft+=(target-shaft)*(1-Math.exp(-n/(RATE*.041)));
            double index=Math.min(ROWS-1.00001,shaft*8),frac=index-(int)index;
            int row=(int)index*WIDTH;
            double smooth=(1-Math.exp(-n/(RATE*.027)))/n;
            double motion=sat(shaft/1.15);
            // Two correlated bandwidths of rotor wander prevent stationary test-tone beating.
            double slow=1-Math.exp(-n/(RATE*.081)),fast=1-Math.exp(-n/(RATE*.013));
            throb+=-slow*throb+rnd()*Math.sqrt(12*slow*(2-slow));
            flutter+=-fast*flutter+rnd()*Math.sqrt(12*fast*(2-fast));
            coarse+=-slow*coarse+rnd()*Math.sqrt(12*slow*(2-slow));
            grain+=-fast*grain+rnd()*Math.sqrt(12*fast*(2-fast));
            double top=sat((shaft-32)/31.);
            double dlevel=silent ? -level*(1-Math.exp(-n/(RATE*.002)))/n : (requested-level)*smooth;
            for(int i=0;i<a.length;i++) {
                int j=row+LINES+i;
                double free=lookup(coast,j,frac);
                double amp=motion*(free+(lookup(active,j,frac)-free)*power);
                if(i<LINES){
                    double f=shaft*ORDER[i]+lookup(active,row+i,frac)*power;
                    f*=1+(.00062+.00083*top)*throb+.00061*flutter;
                    amp*=Math.clamp(1+(.041+.055*top)*coarse+.042*grain,.60,1.37);
                    double next=Math.max(0,f)*SIZE/RATE;
                    if(start)hz[i]=next;
                    step[i]=(next-hz[i])/n;
                    amp*=1.37*sat((18400-f)/3300.);
                }
                da[i]=(amp-a[i])*smooth;
            }
            for(int s=0;s<n;s++) {
                double x=0;
                for(int i=0;i<LINES;i++){
                    double amp=a[i]+=da[i],q=hz[i]+=step[i];
                    phase[i]=wrap(phase[i]+q);
                    near[i]=wrap(near[i]+q*(i%2==0?.99783:1.00217));
                    far[i]=wrap(far[i]+q*(i%2==0?1.00342:.99658));
                    if(amp>1e-9)x+=amp*(.906*sin(phase[i])+.332*sin(near[i])+.264*sin(far[i]));
                }
                for(int i=0;i<BANDS;i++) {
                    double y=F1[i]*u[i]+F2[i]*w[i]+GAIN[i]*rnd()*3.4641016151377544;
                    w[i]=u[i];u[i]=y;
                    x+=y*(a[LINES+i]+=da[LINES+i]);
                }
                level+=dlevel;
                dst.putShort((short)Math.round(30800*Math.tanh(5.55*x*level)));
            }
            frames-=n;start=false;
        }
    }
}
