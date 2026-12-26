package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.createrealtrain.integration.CabLights;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** The head and tail LED arrays share the upper black panel. Lens light is additive
 * so it is independent of the daylight shading applied to the painted metal. */
final class CabLampGlow {
    private static final RenderType EMISSION=RenderType.eyes(ResourceLocation.withDefaultNamespace("textures/block/snow.png"));
    private static final int SEGMENTS=16;
    private static final float[] COS=new float[SEGMENTS+1], SIN=new float[SEGMENTS+1];
    static {
        for (int i=0;i<=SEGMENTS;i++) {
            COS[i]=(float)Math.cos(i*Math.PI*2/SEGMENTS);
            SIN[i]=(float)Math.sin(i*Math.PI*2/SEGMENTS);
        }
    }
    private CabLampGlow() {}

    static void drawE5(PoseStack.Pose pose, MultiBufferSource buffers, Vec3 eye, CabLights lights, float snowfall) {
        if (lights == CabLights.OFF || eye.z >= -11.75) return;
        boolean head = lights == CabLights.HEAD;
        var out = buffers.getBuffer(EMISSION);
        for (int side = -1; side <= 1; side += 2) {
            // Each projector has its own luminous aperture on the sloping visor.
            for (int i = 0; i < (head ? 2 : 1); i++) {
                float cx = side * (head ? (i == 0 ? .185f : .521f) : .839f);
                float cy = 5.430f - cx*cx*.138f;
                float cz = -11.817f - cx*cx*.068f;
                float r = head ? .122f : .081f;
                int color = head ? 0xfff4faff : 0xfff40718;
                for (int j=0; j<SEGMENTS; ++j) {
                    float y0 = SIN[j]*r*.765f, y1 = SIN[j+1]*r*.765f;
                    vertex(out, pose, cx, cy, cz, color);
                    vertex(out, pose, cx+r*COS[j+1], cy+y1, cz+.844f*y1, color);
                    vertex(out, pose, cx+r*COS[j], cy+y0, cz+.844f*y0, color);
                    vertex(out, pose, cx, cy, cz, color);
                }
                glow(out,pose,cx,cy,cz-.028f,r*1.45f,r*1.35f,head,head ? .75f : .85f);
            }
            float x = side * (head ? .355f : .839f);
            float y = 5.414f - x*x*.138f;
            float z = -11.832f - x*x*.068f;
            double distance = eye.distanceTo(new Vec3(x,y,z));
            float facing = (float)Math.clamp((z - eye.z)/Math.max(.1,distance)*1.8,0,1);
            float spread = (float)Math.clamp(distance/75,.08,1);
            glow(out,pose,x,y,z,(head ? .36f : .125f) + spread*.15f,.175f + spread*.1f,
                    head,facing*(.32f + spread*.58f));
            if (head && snowfall>0) {
                float scatter=facing*snowfall;
                glow(out,pose,x,y,z-.006f,.36f,.24f,true,scatter*.83f);
                glow(out,pose,x,y,z-.008f,.78f,.56f,true,scatter*.26f);
            }
        }
    }

    static void draw(PoseStack.Pose pose,MultiBufferSource buffers,Vec3 eye,CabLights lights,float snowfall) {
        if (lights==CabLights.OFF || eye.z>=-17.25) return;
        boolean white=lights==CabLights.HEAD;
        var out=buffers.getBuffer(EMISSION);
        for (int sign=-1;sign<=1;sign+=2) {
            float x=sign*(white?1.66f:1.381f), y=white?5.826f:5.81f, z=white?-17.269f:-17.258f;
            if (white) {
                for (int i=-1;i<=1;i++) for (int j=-1;j<=1;j++)
                    lens(out,pose,x+i*.065f,y+j*.065f,z,.023f,.026f,0xfff4faff);
            } else {
                lens(out,pose,x,y,z,.085f,.206f,0xffef0410);
                lens(out,pose,x,y,z,.038f,.188f,0xff601710);
            }
            // Preserve the separate diodes close up, then cover subpixel gaps at platform distance.
            double range=eye.distanceTo(new Vec3(x,y,z));
            float far=(float)Math.clamp((range-5)/52,0,1);
            float facing=(float)Math.clamp((z-eye.z)/Math.max(.1,range)*2,0,1);
            float width=(white?.26f:.19f)+far*.16f;
            float height=(white?.26f:.32f)+far*.14f;
            float gain=facing*(.3f+far*.7f);
            glow(out,pose,x,y,z-.004f,width,height,white,gain);
            if (white && snowfall>0) {
                float scatter=facing*snowfall;
                glow(out,pose,x,y,z-.006f,.31f,.31f,true,scatter*.85f);
                glow(out,pose,x,y,z-.008f,.69f,.64f,true,scatter*.24f);
            }
        }
    }

    private static void lens(VertexConsumer out,PoseStack.Pose pose,float x,float y,float z,float w,float h,int color) {
        vertex(out,pose,x-w,y-h,z,color);
        vertex(out,pose,x-w,y+h,z,color);
        vertex(out,pose,x+w,y+h,z,color);
        vertex(out,pose,x+w,y-h,z,color);
    }

    private static void glow(VertexConsumer out,PoseStack.Pose pose,float x,float y,float z,
                             float w,float h,boolean white,float gain) {
        float inner=0;
        int center=color(white,gain);
        for (int ring=1;ring<=3;ring++) {
            float outer=ring==1?.35f:ring==2?1:1.85f;
            int edge=color(white,gain*(ring==1?.52f:ring==2?.095f:0));
            for (int i=0;i<SEGMENTS;i++) {
                vertex(out,pose,x+w*inner*COS[i],y+h*inner*SIN[i],z,center);
                vertex(out,pose,x+w*inner*COS[i+1],y+h*inner*SIN[i+1],z,center);
                vertex(out,pose,x+w*outer*COS[i+1],y+h*outer*SIN[i+1],z,edge);
                vertex(out,pose,x+w*outer*COS[i],y+h*outer*SIN[i],z,edge);
            }
            center=edge;
            inner=outer;
        }
    }

    private static int color(boolean white,float gain) {
        return 0xff000000 | (int)((white?221:246)*gain)<<16 | (int)((white?235:11)*gain)<<8
            | (int)((white?255:19)*gain);
    }

    private static void vertex(VertexConsumer out,PoseStack.Pose pose,float x,float y,float z,int color) {
        out.addVertex(pose,x,y,z).setColor(color).setUv(.5f,.5f).setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(LightTexture.FULL_BRIGHT).setNormal(pose,0,0,-1);
    }
}
