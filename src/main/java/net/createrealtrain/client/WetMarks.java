package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Stable per-mark irregular outlines. No fresh random samples or allocations at render time. */
final class WetMarks {
    private WetMarks() {}

    static float noise(int key) {
        key=(key^(key>>>16))*0x7feb352d;
        key=(key^(key>>>15))*0x846ca68b;
        return ((key^(key>>>16))>>>8)*0x1.0p-24f;
    }

    static void patch(PoseStack.Pose pose,VertexConsumer out,int light,int seed,boolean rotate,boolean rail,
                      float x,float y,float z,float width,float length,int tint,float wet) {
        int slices=width<.042f?3:5+(seed&1);
        float center=Math.copySign(.966f,x);
        float left=x,right=x,back=z-length;
        int prev=0xff57040b;
        for (int j=0;j<=slices;j++) {
            float t=j/(float)slices;
            int key=seed+j*97;
            float front=z+length*(2*t-1);
            float breadth=width*(.08f+3.68f*t*(1-t));
            float drift=width*(noise(key+23)-.5f)*.64f;
            float a=x+drift-breadth*(.58f+noise(key+2)*.73f);
            float b=x+drift+breadth*(.58f+noise(key+3)*.73f);
            int shade=j==0 || j==slices ? 0xff54040a : noise(key+52)<.11f?0xffab1b24:tint;
            if (rail) {
                a=Math.clamp(a,center-.115f,center+.115f);
                b=Math.clamp(b,center-.115f,center+.115f);
                // Run only where the liquid actually reached the edge of this rail.
                if (j>0 && j<slices && wet>.18f && noise(key+44)<.68f) {
                    int side=b-center>=.107f ? 1 : center-a>=.107f ? -1 : 0;
                    if (side!=0) {
                        float w=.006f+noise(key+11)*.017f;
                        float drop=(.06f+.14f*noise(key+18))*Math.clamp((wet-.18f)*1.36f,0,1);
                        float tip=front+w*(noise(key+7)-.5f);
                        float edge=center+side*.108f;
                        point(pose,out,light,rotate,edge,y,front-w,tint,side);
                        point(pose,out,light,rotate,edge,y-drop,tip-.42f*w,0xff48040b,side);
                        point(pose,out,light,rotate,edge,y-drop,tip+.42f*w,0xff48040b,side);
                        point(pose,out,light,rotate,edge,y,front+w,tint,side);
                    }
                }
            }
            if (j>0) {
                point(pose,out,light,rotate,left,y,back,prev,0);
                point(pose,out,light,rotate,a,y,front,shade,0);
                point(pose,out,light,rotate,b,y,front,tint,0);
                point(pose,out,light,rotate,right,y,back,tint,0);
            }
            left=a;
            right=b;
            back=front;
            prev=shade;
        }
    }

    private static void point(PoseStack.Pose pose,VertexConsumer out,int light,boolean rotate,
                              float x,float y,float z,int color,int side) {
        out.addVertex(pose,rotate?z:x,y,rotate?x:z).setColor(color).setUv(.5f,.5f)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
            .setNormal(pose,rotate?0:side,side==0?1:0,rotate?side:0);
    }
}
