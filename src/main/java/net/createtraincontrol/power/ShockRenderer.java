package net.createtraincontrol.power;

import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.createrealtrain.client.IrisShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.joml.Matrix4f;

/** World-space monochrome cutaway, visible to onlookers only. */
@EventBusSubscriber(modid="create_real_trains", value=Dist.CLIENT)
public final class ShockRenderer {
    private static final RenderType INK=RenderType.create("crt_contact_silhouette",DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.QUADS,8192,RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.POSITION_COLOR_SHADER).setCullState(RenderStateShard.NO_CULL)
            .createCompositeState(false));
    private record Image(ContactHazard.Shock shock,long birth) {}
    private static final Map<Integer,Image> active=new LinkedHashMap<>();
    private static final int WHITE=0xfff9fbff, BLACK=0xff090a10;
    private ShockRenderer() {}

    static void play(ContactHazard.Shock shock) {
        var level=Minecraft.getInstance().level;
        if (level==null) return;
        if (active.size()>=32) active.remove(active.keySet().iterator().next());
        active.put(shock.id(),new Image(shock,level.getGameTime()));
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { active.clear(); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        var level=Minecraft.getInstance().level;
        if (level==null) active.clear();
        else if (!active.isEmpty()) active.values().removeIf(i->level.getGameTime()-i.birth>=19 || level.getGameTime()<i.birth);
    }

    @SubscribeEvent public static void hide(RenderLivingEvent.Pre<?,?> e) {
        if (e.getEntity().isDeadOrDying() && active.containsKey(e.getEntity().getId())) e.setCanceled(true);
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent e) {
        if (active.isEmpty() || e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES || IrisShaders.shadowPass()) return;
        var mc=Minecraft.getInstance();
        if (mc.level==null) return;
        var buffers=mc.renderBuffers().bufferSource();
        var out=buffers.getBuffer(INK);
        var camera=e.getCamera();
        var pose=e.getPoseStack();
        for (Image image:active.values()) {
            var s=image.shock;
            if (mc.player!=null && s.id()==mc.player.getId() && mc.options.getCameraType().isFirstPerson()) continue;
            Vec3 center=s.feet().subtract(camera.getPosition());
            double age=mc.level.getGameTime()-image.birth+e.getPartialTick().getGameTimeDeltaPartialTick(false);
            double height=Math.clamp(s.height(),.4f,4f);
            if (center.add(0,height*.5,0).lengthSqr()<.32 || center.lengthSqr()>80*80) continue;
            double width=Math.clamp(s.width()*3.0,height*.72,height*1.38);
            double bend=Math.clamp((age-13)/6,0,1);
            double tremor=Math.sin(age*3.6+s.seed()*.013)*.032*(1-bend);
            pose.pushPose();
            pose.translate(center.x,center.y+height*(.5-.36*bend),center.z);
            pose.mulPose(camera.rotation());
            pose.mulPose(com.mojang.math.Axis.ZP.rotation((float)(tremor*2.1+1.48*bend)));
            pose.scale((float)(width/32),(float)(height/32),.01f);
            var pen=new Pen(out,pose.last().pose());
            boolean invert=age>=4 && age<8;
            int ink=invert?WHITE:BLACK, bone=invert?BLACK:WHITE;
            pen.figure(ink,bone,(float)(tremor*29),age<13);
            pose.popPose();
        }
        buffers.endBatch(INK);
    }

    private static final class Pen {
        final VertexConsumer out;
        final Matrix4f matrix;
        float z;
        Pen(VertexConsumer out,Matrix4f matrix) { this.out=out; this.matrix=matrix; }
        void point(float x,float y,int color) { out.addVertex(matrix,x,y,z).setColor(color); }
        void line(float x,float y,float u,float v,float width,int color) {
            double length=Math.hypot(u-x,v-y);
            if (length<.01) return;
            float dx=(float)((v-y)*width/(2*length)),dy=(float)((x-u)*width/(2*length));
            point(x+dx,y+dy,color); point(u+dx,v+dy,color);
            point(u-dx,v-dy,color); point(x-dx,y-dy,color);
            z+=.04f;
        }
        void box(float x,float y,float w,float h,int c) { line(x-w/2,y,x+w/2,y,h,c); }

        void figure(int ink,int bone,float j,boolean live) {
            // Blocky articulated outline, then the ribs, vertebrae, skull and paired long bones.
            for (int layer=0;layer<3;layer++) {
                int color=layer==0?bone:layer==1?ink:bone;
                float w=layer==0?4.6f:layer==1?3.6f:1.05f;
                if (layer!=2) {
                    box(0,11,5+w,5+w,color);
                    box(0,1.4f,5+w,9+w,color);
                } else {
                    box(0,11.6f,6.5f,5.2f,bone);
                    box(0,8.7f,4.8f,2,bone);
                    box(0,1.5f,1.1f,12,bone);
                    box(0,-3.4f,5.7f,1.5f,bone);
                    for(int r=0;r<4;r++) box(0,4-r*1.7f,6-r*.42f,.75f,bone);
                    for(int side:new int[]{-1,1}) {
                        box(1.67f*side,11.6f,1.52f,1.8f,ink);
                        box(side*.95f,8.15f,.45f,1.1f,ink);
                    }
                    box(0,10,.8f,.95f,ink);
                }
                for(int d:new int[]{-1,1}) {
                    float elbow=1+j*d, knee=-9+j*d;
                    line(3*d,5,7*d,elbow,w,color);
                    line(7*d,elbow,10*d,7-j*d,w,color);
                    box(7*d,elbow,w,w,color);
                    box(10*d,7-j*d,w,w,color);
                    line(1.7f*d,-3.4f,4*d,knee,w,color);
                    line(4*d,knee,3*d,-14.5f,w,color);
                    box(4*d,knee,w,w,color);
                    box(3.6f*d,-14.5f,w+1,w*.75f,color);
                }
            }
            if (!live) return;
            for(int d:new int[]{-1,1}) {
                float x=(12.4f+j)*d;
                line(x,5,x+2*d,1,.65f,WHITE);
                line(x+2*d,1,x-d,1.9f,.65f,WHITE);
                line(x-d,1.9f,x+1.1f*d,-4-j,.65f,WHITE);
            }
        }
    }
}
