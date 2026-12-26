package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.createrealtrain.CatenaryContact;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Snow stays in the pantograph head frame, including when the spare is folded.
 * A raised head has polished tracks where the staggered contact wire passes. */
final class CollectorSnow {
    private static final RenderType SNOW=RenderType.entityCutoutNoCull(
        ResourceLocation.withDefaultNamespace("textures/block/snow.png"));
    private static final int SIDES=8;
    private static final float[] SIN=new float[SIDES+1], COS=new float[SIDES+1];
    static {
        for (int i=0;i<=SIDES;i++) {
            SIN[i]=(float)Math.sin(i*Math.PI*2/SIDES);
            COS[i]=(float)Math.cos(i*Math.PI*2/SIDES);
        }
    }
    private CollectorSnow() {}

    static void draw(PoseStack.Pose pose, MultiBufferSource buffers, int light, double height,
                     int packed, boolean reversed, int seed) {
        float inner=(packed >>> (reversed?6:18)) & 63;
        float outer=(packed >>> (reversed?0:24)) & 63;
        float depth=(inner*.625f+outer*.375f)/63f;
        if (depth<.045f) return;
        boolean raised=height>CatenaryContact.DOWN+.045;
        var out=buffers.getBuffer(SNOW);
        float y=(float)height, head=(float)CatenaryContact.HEAD;
        float mass=(float)Math.sqrt(depth);
        for (int side=-1;side<=1;side+=2) {
            for (int rail=-1;rail<=1;rail+=2) {
                float z=head+rail*(float)CatenaryContact.STRIP;
                float phase=(seed%127)+side*4.76f+rail*1.38f;
                // The cap tapers along the curved horn, with a thin dark tip remaining.
                float start=raised ? .42f+.035f*(float)Math.sin(phase) : 0;
                float prev=0;
                for (int i=0;i<=12;i++) {
                    float x=start+(1.12f-start)*i/12;
                    float radius=(.032f+mass*.048f)*(.91f+.10f*(float)Math.cos(phase+i*2.5f));
                    if (i==0 && raised || i==12) radius=.009f;
                    if (i>0) {
                        float a=start+(1.12f-start)*(i-1)/12;
                        tube(out,pose,light,side*a,y-drop(a),z,prev,side*x,y-drop(x),z,radius);
                    }
                    prev=radius;
                }
                // Clumps grow under the supports, offset on the two shoes. Do not fill the gap.
                if (depth>.14f) {
                    float x=side*(.35f+.025f*(float)Math.cos(phase));
                    float length=(.10f+.17f*depth)*(.94f+.2f*(float)Math.sin(phase));
                    float r=.092f*mass, kink=.029f*(float)Math.sin(phase);
                    tube(out,pose,light,x,y-.046f,z,r*.78f,x+kink,y-.06f-length*.56f,z,r);
                    tube(out,pose,light,x+kink,y-.06f-length*.56f,z,r,
                        x+side*.043f,y-.06f-length,z+rail*.017f,.014f);
                }
                if (depth>.41f) {
                    float x=side*(.75f+.085f*(float)Math.sin(phase));
                    tube(out,pose,light,x,y-.035f,z,mass*.052f,x-side*.033f,
                        y-.105f-depth*.094f,z+rail*.024f,.009f);
                }
            }
            tube(out,pose,light,side*.20f,y-.124f,head,.038f*mass,side*.356f,y-.068f,head,.069f*mass);
        }
    }

    private static float drop(float x) {
        return .009f+.13f*Math.max(0,x-.824f)+.52f*Math.max(0,x-1.01f);
    }

    private static void tube(VertexConsumer out,PoseStack.Pose pose,int light,float x,float y,float z,float a,
                             float u,float v,float w,float b) {
        float dx=u-x, dy=v-y, inverse=(float)(1/Math.sqrt(dx*dx+dy*dy));
        float nx=-dy*inverse, ny=dx*inverse;
        for (int i=0;i<SIDES;i++) {
            point(out,pose,light,x,y,z,a,nx,ny,i);
            point(out,pose,light,u,v,w,b,nx,ny,i);
            point(out,pose,light,u,v,w,b,nx,ny,i+1);
            point(out,pose,light,x,y,z,a,nx,ny,i+1);
        }
    }

    private static void point(VertexConsumer out,PoseStack.Pose pose,int light,float x,float y,float z,
                              float radius,float nx,float ny,int index) {
        float a=nx*COS[index], b=ny*COS[index], c=SIN[index];
        int shade=(int)(232+17*b);
        out.addVertex(pose,x+a*radius,y+b*radius,z+c*radius).setColor(0xff000000|shade<<16|(shade+5)<<8|255)
            .setUv(.5f,.5f).setLight(light).setOverlay(OverlayTexture.NO_OVERLAY).setNormal(pose,a,b,c);
    }
}
