package net.createrealtrain.client;

import java.util.Arrays;
import java.util.Random;

/** A small conservative height field per impact. One litre per square block is one mm of film. */
final class BloodFlow {
    static final int SIZE=56, CELLS=SIZE*SIZE;
    static final float VISIBLE=.15f;
    final float step;
    final float[] film=new float[CELLS];
    final byte[] surface=new byte[CELLS];
    private final float[] change=new float[CELLS];
    private final byte[] permeability=new byte[CELLS];

    static float litres(float width,float height) {
        // Artistic scale in game units. Bound both simulation and rendering for huge modded entities.
        float volume=2*width*width*height/(.6f*.6f*1.8f);
        return Float.isFinite(volume)?Math.clamp(volume,.16f,48f):2;
    }

    BloodFlow(float litres,long seed) {
        step=.066f*(float)Math.pow(litres*.5,.34);
        // Correlated patches of roughness and narrow channels catch the edge of a spill.
        var random=new Random(seed^0x50d1462eL);
        for (int i=0;i<CELLS;i++) permeability[i]=(byte)random.nextInt(-44,57);
        for (int p=0;p<104;p++) {
            int x=random.nextInt(SIZE),z=random.nextInt(SIZE);
            double angle=random.nextDouble()*Math.PI, c=Math.cos(angle),s=Math.sin(angle);
            double width=1+random.nextDouble()*3, length=width+random.nextDouble()*6;
            double change=random.nextBoolean() ? 128 : -185;
            int span=(int)Math.ceil(length);
            for (int u=Math.max(0,x-span);u<=Math.min(SIZE-1,x+span);u++)
                for (int v=Math.max(0,z-span);v<=Math.min(SIZE-1,z+span);v++) {
                    double a=((u-x)*c+(v-z)*s)/length,b=((v-z)*c-(u-x)*s)/width;
                    double influence=1-a*a-b*b;
                    if (influence>0) {
                        int i=v*SIZE+u;
                        permeability[i]=(byte)Math.clamp((int)(permeability[i]+influence*change),-127,127);
                    }
                }
        }
    }

    void splash(float litres,float dx,float dz,float speed,long seed) {
        var random=new Random(seed);
        float total=litres/(step*step);
        // Uneven, tapering trails follow the impact rather than a uniform spray of identical drops.
        int center=SIZE/2*SIZE+SIZE/2;
        if (surface[center]==0) {
            float nearest=Float.MAX_VALUE;
            for (int i=0;i<CELLS;i++) if (surface[i]!=0) {
                float x=i%SIZE-SIZE*.5f,z=i/SIZE-SIZE*.5f;
                if (x*x+z*z<nearest) { nearest=x*x+z*z; center=i; }
            }
        }
        if (surface[center]==0) return;
        int jets=5+random.nextInt(5);
        for (int jet=0;jet<jets;jet++) {
            float angle=jet==0?random.nextFloat()*.66f-.33f:(float)(random.nextGaussian()*1.33);
            float vx=(float)Math.cos(angle),vz=(float)Math.sin(angle);
            float reach=(jet==0?20:random.nextFloat()*15+3)*(.32f+.65f*speed);
            int count=4+random.nextInt(6);
            float drift=0, bend=random.nextFloat()*2-1;
            for (int i=0;i<count;i++) {
                float t=(i+random.nextFloat())/count;
                drift+=random.nextFloat()*1.42f-.71f+bend*t*.68f;
                float along=reach*t*vx-drift*vz,across=reach*t*vz+drift*vx;
                int x=Math.clamp(Math.round(SIZE*.5f+dx*along-dz*across),1,SIZE-2);
                int z=Math.clamp(Math.round(SIZE*.5f+dz*along+dx*across),1,SIZE-2);
                if (surface[z*SIZE+x]==0) break;
                float mass=(.22f+random.nextFloat())*(1.24f-t)*(jet==0?1.75f:1);
                film[z*SIZE+x]+=mass;
            }
        }
        film[center]+=2+random.nextFloat()*4;
        float sum=0;
        for (float v:film) sum+=v;
        for (int i=0;i<CELLS;i++) film[i]*=total/sum;
    }

    // Each pair is updated once and the flux is applied after the sweep, avoiding directional bias.
    void advance(int tick) {
        if (tick<0 || tick>=64) return;
        int passes=tick<6?4:tick<30?3:2;
        float rate=.166f*(1-tick/100f);
        for (int pass=0;pass<passes;pass++) {
            Arrays.fill(change,0);
            for (int i=0;i<CELLS;i++) {
                if (surface[i]==0) continue;
                boolean next=i%SIZE!=SIZE-1;
                if (next) exchange(i,i+1,rate);
                if (i>=CELLS-SIZE) continue;
                exchange(i,i+SIZE,rate);
                // Eight-way motion with no corner leakage through narrow obstacles.
                if (next && surface[i+1]!=0 && surface[i+SIZE]!=0 && surface[i+SIZE+1]!=0) {
                    exchange(i,i+SIZE+1,rate*.42f);
                    exchange(i+1,i+SIZE,rate*.42f);
                }
            }
            for (int i=0;i<CELLS;i++) film[i]+=change[i];
        }
    }

    private void exchange(int i,int j,float rate) {
        if (surface[j]==0 || film[i]+film[j]<.035f) return;
        float slope=film[i]-film[j];
        // A drop may run down from a rail to a sleeper. Never draw liquid up the other way.
        if (surface[i]>surface[j]) slope=film[i]*.30f;
        else if (surface[i]<surface[j]) slope=-film[j]*.30f;
        float mobility=.19f+.81f*((128+Math.min(permeability[i],permeability[j]))/255f);
        if (Math.min(film[i],film[j])<VISIBLE && Math.abs(slope)<.028f+(1-mobility)*.16f) return;
        float transfer=slope*rate*mobility;
        change[i]-=transfer;
        change[j]+=transfer;
    }
}
