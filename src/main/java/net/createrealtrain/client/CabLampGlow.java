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

    // One flush side indicator per car side. Keep in sync with e5_stock.py.
    static float e5LensZ(int car) {
        return switch (car) {
            case 1 -> 5.6f;
            case 3, 7 -> -16f;
            case 5 -> -13f;
            case 9 -> -12.8f;
            case 10 -> 14.06f;
            default -> -16.435f;
        };
    }

    static void doorE5(PoseStack.Pose pose, MultiBufferSource buffers, int side, float z, boolean outside) {
        var out = buffers.getBuffer(EMISSION);
        // The warning bar is outboard of the white downlight. Its reflection falls
        // on the fixed door header even as the plug leaf slides away (e5_door_fittings.py).
        for (int pass=0; pass<(outside ? 1 : 3); pass++) {
            float x = side * (outside ? 3.029f : pass==0 ? 2.719f : 2.816f);
            float cy = outside ? 4.91f : pass==0 ? 5.193f : 5.157f;
            float w = outside ? .31f : pass==0 ? .266f : pass==1 ? .49f : .198f;
            float h = outside ? .147f : pass==0 ? .073f : pass==1 ? .082f : .042f;
            int tint = outside ? 0xffae1911 : pass==0 ? 0xffdd1408 : pass==1 ? 0xff710604 : 0xff7c2416;
            for (int i=0; i<SEGMENTS; i++) {
                int a = outside == (side > 0) ? i : i+1;
                int b = i+i+1-a;
                vertex(out,pose,x,cy,z,tint);
                vertex(out,pose,x,cy+h*COS[a],z+w*SIN[a],0xff000000);
                vertex(out,pose,x,cy+h*COS[b],z+w*SIN[b],0xff000000);
                vertex(out,pose,x,cy,z,tint);
            }
        }
        if (!outside) {
            // Soft red spill flush with the underside of the pelmet, clear of the downlight.
            float x=side*2.721f;
            for (int i=0; i<SEGMENTS; i++) {
                int a = side>0 ? i : i+1;
                int b = i+i+1-a;
                vertex(out,pose,x,5.219f,z,0xffb4110a);
                vertex(out,pose,x+side*.151f*COS[a],5.219f,z+.445f*SIN[a],0xff000000);
                vertex(out,pose,x+side*.151f*COS[b],5.219f,z+.445f*SIN[b],0xff000000);
                vertex(out,pose,x,5.219f,z,0xffb4110a);
            }
        }
    }

    /** Side-facing red lenticular lens, with a much shorter throw on the inner door header. */
    static void doorN700S(PoseStack.Pose pose, MultiBufferSource buffers, int side, float z,
                       float half, boolean warning, Vec3 eye) {
        boolean outside = eye.x * side > 3.01;
        if (!outside && (!warning || Math.abs(eye.x) > 3 || Math.abs(eye.z-z) > 18)) return;
        var out = buffers.getBuffer(EMISSION);
        float x = side * (outside ? 3.108f : 2.796f);
        float cy = outside ? 5.11f : 5.245f;
        float cz = outside ? z-half-.117f : z;
        float w = outside ? .19f : .37f;
        float h = outside ? .25f : .122f;
        for (int i=0; i<SEGMENTS; i++) {
            int a = outside == (side > 0) ? i : i+1;
            int b = i+i+1-a;
            vertex(out,pose,x,cy,cz,0xffae1911);
            vertex(out,pose,x,cy+h*COS[a],cz+w*SIN[a],0xff000000);
            vertex(out,pose,x,cy+h*COS[b],cz+w*SIN[b],0xff000000);
            vertex(out,pose,x,cy,cz,0xffae1911);
        }
    }

    /** Draw the bloom towards the eye on the same ray as its emitter. A vertical disc
     * directly on the sloping nose is half-buried and appears above the actual LED. */
    private static void lens(VertexConsumer out, PoseStack.Pose pose, Vec3 eye,
                             float x,float y,float z,float w,float h,boolean white,float gain) {
        double scale = Math.min(.28, 1.05 / Math.max(1,eye.distanceTo(new Vec3(x,y,z))));
        glow(out,pose,(float)(x+(eye.x-x)*scale),(float)(y+(eye.y-y)*scale),
            (float)(z+(eye.z-z)*scale),w*(float)(1-scale),h*(float)(1-scale),white,gain);
    }

    static void drawN700S(PoseStack.Pose pose, MultiBufferSource buffers, Vec3 eye, CabLights lights,
                          float snowfall, float darkness, NoseDamage dents) {
        if (lights == CabLights.OFF || eye.z >= -23.1) return;
        boolean head = lights == CabLights.HEAD;
        var out = buffers.getBuffer(EMISSION);
        for (int side : new int[]{-1,1}) {
            float x = side * (head ? 1.948f : 1.900f);
            float y = head ? 2.801f : 2.6994f, z = head ? -23.858f : -24.202f;
            // Keep the light in its lens when the surrounding panel is pushed in.
            float mx = 0, my = 0, mz = 0;
            if (dents != null) {
                var move = dents.shift(x,y,z);
                mx = move.x; my = move.y; mz = move.z;
                x += mx; y += my; z += mz;
            }
            double d = eye.distanceTo(new Vec3(x, y, z));
            float facing = (float)Math.clamp((z - eye.z) / Math.max(.1,d) * 1.45,0,1);
            float spread = (float)Math.clamp(d / 72,.06,1);
            float intensity = facing*(.19f+.81f*darkness);
            if (head) {
                lens(out,pose,eye,side*1.818f+mx,2.7971f+my,-23.904f+mz,.085f,.080f,true,.90f*intensity);
                lens(out,pose,eye,side*2.078f+mx,2.8048f+my,-23.812f+mz,.085f,.080f,true,.90f*intensity);
            }
            lens(out,pose,eye,x,y,z,(head ? .29f : .13f) + spread*.14f,.14f + spread*.09f,
                    head, intensity * (.36f + spread*.52f));
            if (head && darkness+snowfall > .01) {
                lens(out,pose,eye,x,y,z,.50f,.40f,true,(snowfall*.28f+darkness*.65f)*facing);
                lens(out,pose,eye,x,y,z,.88f,.72f,true,(snowfall*.32f+darkness*.25f)*facing);
            }
        }
    }

    static void drawE5(PoseStack.Pose pose, MultiBufferSource buffers, Vec3 eye, CabLights lights, float snowfall, float darkness) {
        if (lights == CabLights.OFF || eye.z >= -11.75) return;
        boolean head = lights == CabLights.HEAD;
        var out = buffers.getBuffer(EMISSION);
        for (int side = -1; side <= 1; side += 2) {
            float x = side * (head ? .353f : .839f);
            float y = head ? 5.4085f : 5.333f;
            float z = head ? -11.816f : -11.854f;
            double distance = eye.distanceTo(new Vec3(x,y,z));
            float facing = (float)Math.clamp((z-eye.z)/Math.max(.1,distance)*1.8,0,1);
            float gain = facing*(.37f+.63f*darkness);
            // The visible LED sits on the inclined visor. Keep only the halo
            // in front of the visor, on the sight line to its physical centre.
            for (int i = 0; i < (head ? 2 : 1); i++) {
                float cx = side * (head ? (i == 0 ? .185f : .521f) : .839f);
                float cy = 5.430f - cx*cx*.138f;
                float cz = -11.817f - cx*cx*.068f;
                float r = head ? .122f : .081f;
                lens(out,pose,eye,cx,cy,cz+.011f,r*1.07f,r,head,head ? .78f*gain : .83f*facing);
            }
            float spread = (float)Math.clamp(distance/75,.08,1);
            lens(out,pose,eye,x,y,z,(head ? .36f : .125f) + spread*.15f,.175f + spread*.1f,
                    head,(head ? gain : facing)*(.32f + spread*.58f));
            if (head && snowfall+darkness>0) {
                lens(out,pose,eye,x,y,z,.41f,.29f,true,facing*(snowfall*.63f+darkness*.32f));
                lens(out,pose,eye,x,y,z,.78f,.56f,true,facing*(snowfall*.26f+darkness*.18f));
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
