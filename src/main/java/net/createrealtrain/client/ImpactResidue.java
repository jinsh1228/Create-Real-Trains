package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Flat, irregular drops on the face hit by the swept ray. No world blocks are changed. */
final class ImpactResidue {
    private ImpactResidue() {}

    static boolean red(int tint) {
        int r=tint>>16&255, g=tint>>8&255, b=tint&255;
        return r>g*2 && r>b*2 && r<220;
    }

    static void spot(PoseStack.Pose pose,VertexConsumer out,ImpactPiece piece,int light) {
        float r=piece.radius;
        int color=piece.tint;
        if (red(color)) {
            int seed=Float.floatToIntBits(piece.axis.z)^Float.floatToIntBits(r);
            float size=PieceBleed.growth(piece)*r;
            float width=size*(1.65f+WetMarks.noise(seed)*1.05f);
            float length=size*(2.35f+WetMarks.noise(seed+21)*2.12f);
            WetMarks.patch(pose,out,light,seed,false,false,0,0,0,width,length,color,1);
            if (r>.036f) {
                WetMarks.patch(pose,out,light,seed+285,false,false,.12f*width,.001f,.09f*length,
                    width*.58f,length*.47f,0xff50030a,1);
                int flecks=(int)(3.7f*WetMarks.noise(seed+20));
                for (int i=0;i<flecks;i++) {
                    float w=r*(.18f+WetMarks.noise(seed+11*i+4)*.45f);
                    float x=(WetMarks.noise(seed+28*i+9)-.5f)*7*r;
                    float z=(i%2==0?1:-1)*(1+WetMarks.noise(seed+5*i+16)) * length;
                    WetMarks.patch(pose,out,light,seed+i,false,false,x,.0004f,z,w,w*1.34f,color,1);
                }
            }
            return;
        }
        rect(pose,out,light,color,-2.8f*r,-2*r,2.6f*r,1.7f*r,0);
        rect(pose,out,light,color,-1.9f*r,-2.6f*r,.94f*r,2.4f*r,.0003f);
        rect(pose,out,light,color,2.3f*r,-.83f*r,4.6f*r,.7f*r,.0005f);
    }

    private static void rect(PoseStack.Pose pose,VertexConsumer out,int light,int tint,
                             float x0,float z0,float x1,float z1,float y) {
        for (int i=0;i<4;i++)
            out.addVertex(pose,i<2?x0:x1,y,i==0||i==3?z0:z1).setColor(tint).setUv(.5f,.5f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,0,1,0);
    }

    static void cut(PoseStack.Pose pose,VertexConsumer out,ImpactMesh.Face face,int light) {
        var n=face.normal();
        var v=face.corners();
        for (int layer=0;layer<3;layer++) {
            float inset=layer==0?.075f:layer==1?.21f:.38f;
            float lift=.001f*(layer+1);
            int color=layer==0?0xffa1151a:layer==1?0xff590710:0xffdaae84;
            for (int i=0;i<4;i++) {
                var a=v[i].p();
                var b=v[(i+2)%4].p();
                out.addVertex(pose,(float)(a.x+(b.x-a.x)*inset+n.x*lift),
                    (float)(a.y+(b.y-a.y)*inset+n.y*lift),(float)(a.z+(b.z-a.z)*inset+n.z*lift))
                    .setColor(color).setUv(.5f,.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                    .setNormal(pose,(float)n.x,(float)n.y,(float)n.z);
            }
        }
    }
}
