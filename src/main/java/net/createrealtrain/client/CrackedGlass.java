package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Random;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Radial fractures and broken concentric segments in the laminated windscreen, behind the wipers. */
final class CrackedGlass {
    private record Line(float x,float y,float u,float v,float width,int color) {}
    private final ArrayList<Line> lines=new ArrayList<>();
    private static final RenderType GLASS=RenderType.entityCutoutNoCull(
        ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png"));

    CrackedGlass(float x,float y,float force,long seed) {
        Random r=new Random(seed);
        x=Math.clamp(x,-2.02f,2.02f);
        y=Math.clamp(y+.76f+r.nextFloat()*.31f,3.93f+r.nextFloat()*.23f,5.2f);
        int rays=6+(int)(force*8);
        float angle=r.nextFloat();
        float[] lastX=new float[4],lastY=new float[4];
        for (int i=0;i<rays;i++) {
            double a=angle+(i+r.nextDouble()*.48)*2*Math.PI/rays;
            float reach=(.30f+1.48f*r.nextFloat())*force;
            float u=x,v=y;
            for (int j=0;j<7;j++) {
                float dist=reach*(j+1)*(j+1)/49;
                double wobble=a+.14*(r.nextFloat()-.5);
                float nx=x+dist*(float)Math.cos(wobble), ny=y+dist*(float)Math.sin(wobble);
                float width=.003f+.0012f*(7-j);
                line(u,v,nx,ny,width,j<2?0xffecf5fb:0xffb4cad8);
                if (j<4) {
                    if (i>0 && r.nextFloat()<.82f-j*.1f)
                        line(nx,ny,lastX[j],lastY[j],width*.65f,0xff98b1c1);
                    lastX[j]=nx; lastY[j]=ny;
                }
                if (j>1 && r.nextBoolean()) {
                    double b=a+(r.nextBoolean()?.52:-.62);
                    float len=.03f+force*r.nextFloat()*.16f;
                    line(nx,ny,nx+len*(float)Math.cos(b),ny+len*(float)Math.sin(b),.0035f,0xff94abba);
                }
                u=nx; v=ny;
            }
        }
    }

    private void line(float x,float y,float u,float v,float width,int color) {
        if (Math.abs(x)>2.17f || y<3.73f || y>5.43f) return;
        float dx=u-x,dy=v-y,t=1;
        if (Math.abs(u)>2.17f) t=(Math.copySign(2.17f,u)-x)/dx;
        if (v<3.73f || v>5.43f) t=Math.min(t,(Math.clamp(v,3.73f,5.43f)-y)/dy);
        float length=(float)Math.sqrt(dx*dx+dy*dy);
        if (t*length<.002f) return;
        lines.add(new Line(x,y,x+dx*t,y+dy*t,width/length/t,color));
    }

    void draw(PoseStack.Pose pose,MultiBufferSource buffers,int light) {
        var out=buffers.getBuffer(GLASS);
        int edge=LightTexture.pack(Math.max(7,LightTexture.block(light)),LightTexture.sky(light));
        for (var line:lines) {
            float x=(line.v-line.y)*line.width, y=(line.x-line.u)*line.width;
            for (int side=0;side<2;side++) {
                float a=side==0?-1.25f:-.23f,b=side==0?-.22f:.85f;
                int color=side==0?0xff182633:line.color;
                for (int k=0;k<4;k++) {
                    float f=(k==0 || k==3?a:b)*(k<2?1f:.65f);
                    out.addVertex(pose,(k<2?line.x:line.u)+f*x,(k<2?line.y:line.v)+f*y,-17.242f)
                        .setColor(color).setUv(.5f,.5f).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(side==0?light:edge).setNormal(pose,0,0,-1);
                }
            }
        }
    }
}
