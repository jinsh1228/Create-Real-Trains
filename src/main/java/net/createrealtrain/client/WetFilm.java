package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Trace the wet/dry contour between samples, clipping each rail or sleeper height separately. */
final class WetFilm {
    private static final int N=BloodFlow.SIZE;
    private static final int[] OFFSET={0,N,N+1,1};
    private static final float[] DEPTH={0,BloodFlow.VISIBLE,.25f,.6f,1.25f,2.3f};
    private final BloodFlow flow;
    private final int[] colors;
    private final PoseStack.Pose pose;
    private final VertexConsumer out;
    private final int light;
    private final float[] x=new float[6],z=new float[6],height=new float[6];
    private final int[] tint=new int[6];

    WetFilm(BloodFlow flow,int[] colors,PoseStack.Pose pose,VertexConsumer out,int light) {
        this.flow=flow;
        this.colors=colors;
        this.pose=pose;
        this.out=out;
        this.light=light;
    }

    static int shade(BloodFlow flow,int k,int[] palette) {
        float mm=flow.film[k];
        if (mm<BloodFlow.VISIBLE) return 0;
        int i=mm<.25f?1:mm<.6f?2:mm<1.25f?3:mm<2.3f?4:5;
        int tint=palette[i];
        if (i<5) tint=blend(tint,palette[i+1],(mm-DEPTH[i])/(DEPTH[i+1]-DEPTH[i]));
        if (k>=N && k%N>0 && mm>.32f && mm<1.9f) {
            float slope=Math.min(mm-flow.film[k-N],2.7f*(mm-flow.film[k-1]));
            if (slope>.12f) tint=blend(tint,palette[6],Math.min(.92f,(slope-.12f)*2.4f));
        }
        return tint;
    }

    private static int blend(int a,int b,float t) {
        int f=(int)(t*256);
        int rb=((a&0xff00ff)*(256-f)+(b&0xff00ff)*f)>>>8;
        int g=((a&0xff00)*(256-f)+(b&0xff00)*f)>>>8;
        return 0xff000000|(rb&0xff00ff)|(g&0xff00);
    }

    void draw(int used) {
        for (int i=0;i<Math.min(used,colors.length-N-1);i++) {
            if ((colors[i]|colors[i+1]|colors[i+N]|colors[i+N+1])==0 || i%N==N-1) continue;
            face(i);
        }
    }

    private void face(int base) {
        int remaining=0;
        for (int k=0;k<4;k++) if (colors[base+OFFSET[k]]!=0) remaining|=1<<k;
        while (remaining!=0) {
            int surface=flow.surface[base+OFFSET[Integer.numberOfTrailingZeros(remaining)]];
            int mask=0;
            for (int k=0;k<4;k++)
                if (flow.surface[base+OFFSET[k]]==surface) mask|=remaining&(1<<k);
            remaining^=mask;
            if (mask==5 || mask==10) {
                // Opposite wet corners meet only when their common centre is also wet.
                float sum=0;
                for (int d:OFFSET) if (flow.surface[base+d]==surface) sum+=flow.film[base+d];
                if (sum<4*BloodFlow.VISIBLE) {
                    int one=Integer.lowestOneBit(mask);
                    polygon(base,surface,one);
                    mask^=one;
                }
            }
            polygon(base,surface,mask);
        }
    }

    private void polygon(int base,int surface,int mask) {
        float y=(surface-1)/96f+.010f;
        int n=0;
        for (int k=0;k<4;k++) {
            int a=base+OFFSET[k],b=base+OFFSET[(k+1)&3];
            boolean wet=(mask&(1<<k))!=0;
            if (wet) {
                x[n]=(a%N+.5f)*flow.step;
                z[n]=(a/N+.5f)*flow.step;
                height[n]=y+.001f*Math.min(5,flow.film[a]);
                tint[n++]=colors[a];
            }
            if (wet==((mask&(1<<((k+1)&3)))!=0)) continue;
            float t=flow.surface[a]==flow.surface[b]
                ? (BloodFlow.VISIBLE-flow.film[a])/(flow.film[b]-flow.film[a]) : .5f;
            x[n]=(a%N+.5f+t*(b%N-a%N))*flow.step;
            z[n]=(a/N+.5f+t*(b/N-a/N))*flow.step;
            height[n]=y;
            tint[n++]=0xff61040b;
        }
        // The material consumes quads. Pad a final triangle with its last vertex.
        for (int k=1;k+1<n;k+=2) {
            point(0);
            point(k);
            point(k+1);
            point(Math.min(n-1,k+2));
        }
    }

    private void point(int i) {
        out.addVertex(pose,x[i],height[i],z[i]).setColor(tint[i]).setUv(.5f,.5f)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,0,1,0);
    }
}
