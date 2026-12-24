package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** A downward-facing cabin diffuser and a separate vertical exterior door-status lens. */
final class PassengerDoorLamp {
    private static final ResourceLocation DIFFUSER=ResourceLocation.withDefaultNamespace("textures/block/snow.png");
    private static final RenderType FRAME=RenderType.entityCutoutNoCull(DIFFUSER);
    // The eyes shader uses vertex colour without directional diffuse lighting, so a
    // downward-facing energized LED remains visible even with the saloon lights off.
    private static final RenderType EMISSION=RenderType.eyes(DIFFUSER);
    static void draw(PoseStack.Pose pose,MultiBufferSource buffers,int light,int side,double center,boolean on) {
        bottom(pose,buffers,FRAME,light,side,(float)center,5.277f,.186f,.075f,0xffaeb1a8);
        bottom(pose,buffers,FRAME,light,side,(float)center,5.274f,.175f,.066f,on ? 0xff231416 : 0xffbfc4bc);
        if(on) {
            bottom(pose,buffers,EMISSION,LightTexture.FULL_BRIGHT,side,(float)center,5.273f,.175f,.066f,0xffff1e26);
            bottom(pose,buffers,EMISSION,LightTexture.FULL_BRIGHT,side,(float)center,5.272f,.151f,.028f,0xff554037);
        }
    }
    private static void bottom(PoseStack.Pose pose,MultiBufferSource buffers,RenderType material,int light,int side,
                               float center,float y,float width,float depth,int color) {
        var out=buffers.getBuffer(material);
        for(int i=0;i<4;i++) {
            float u=i==0 || i==3 ? 0 : 1, v=i<2 ? 0 : 1;
            out.addVertex(pose,side*2.426f+(u-.5f)*depth,y,center+(v-.5f)*width)
                .setColor(color).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose,0,-1,0);
        }
    }
    static void exterior(PoseStack.Pose pose,MultiBufferSource buffers,int light,int side,boolean on) {
        // Thin upright lens photographed beside, to the viewer's right of, the side sign.
        // Three shallow angled faces keep it visible along the train from platform level.
        exteriorLens(pose,buffers,FRAME,light,side,on ? 0xff291619 : 0xffb2b4af);
        if(on) exteriorLens(pose,buffers,EMISSION,LightTexture.FULL_BRIGHT,side,0xffff2329);
    }
    private static void exteriorLens(PoseStack.Pose pose,MultiBufferSource buffers,RenderType material,int light,int side,int color) {
        var out=buffers.getBuffer(material);
        for(int arc=0;arc<3;arc++) {
            for(int corner=0;corner<4;corner++) {
                boolean first=corner==0 || corner==3;
                int end=first==(side>0) ? arc : arc+1;
                double angle=Math.PI*end/3;
                float top=corner<2 ? -1 : 1;
                float x=(float)(side*(2.610+.037*Math.sin(angle)));
                float z=(float)(-side*1.24+.052*Math.cos(angle));
                float y=5.57f+top*(end==0 || end==3 ? .075f : .103f);
                out.addVertex(pose,x,y,z).setColor(color).setUv(.5f,.5f)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                    .setNormal(pose,(float)(side*Math.sin(angle)),0,(float)Math.cos(angle));
            }
        }
    }
    private PassengerDoorLamp() {}
}
