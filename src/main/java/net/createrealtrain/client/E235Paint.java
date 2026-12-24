package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.createrealtrain.E235Variant;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Exterior paint masks for the two shipped atlas layouts. Never tint signs, glazing or seats. */
final class E235Paint {
    static final byte FRONT=1, CHIN=2, HEADER=3, LEAF=4, WALL=5;
    static final int CREAM=0xfff3dfab;
    final float whiteU,whiteV;
    final byte[] mask;
    private E235Paint(boolean legacy,byte[] mask) {
        this.mask=mask;
        // Centre of an opaque white texel in each atlas. Body paint is vertex coloured.
        whiteU=legacy ? 449.5f/1024 : 939.5f/2048;
        whiteV=legacy ? 8.5f/1024 : 522.5f/2048;
    }

    static E235Paint build(boolean legacy,int layer,boolean door,float[] pts) {
        if (layer!=0 && layer!=4) return null;
        byte[] faces=null;
        for (int p=0;p<pts.length;p+=20) {
            int size=legacy?1024:2048;
            int u=(int)(pts[p+3]*size),v=(int)(pts[p+4]*size);
            byte kind=0;
            if (layer==4 && Math.abs(pts[p])>2.45f) kind=WALL;
            else if (layer==0) {
                int x=legacy?343:1021, y=legacy?429:946;
                if (u>=x && u<x+10 && v>=y && v<y+4) kind=door?LEAF:FRONT;
                x=legacy?455:1262; y=legacy?251:768;
                if (u>=x && u<x+160 && v>=y && v<y+80) kind=HEADER;
                y=legacy?1:515;
                if (u>=1 && u<385 && v>=y && v<y+128) kind=CHIN;
            }
            if (kind!=0) {
                if (faces==null) faces=new byte[pts.length/20];
                faces[p/20]=kind;
            }
        }
        return faces==null?null:new E235Paint(legacy,faces);
    }

    static int base(byte mask,int rgb,boolean rapid) {
        if (rapid) {
            if (mask==LEAF || mask==HEADER) return 0xffc1c9cf;
            if (mask==CHIN) return CREAM;
        }
        return 0xff000000|rgb;
    }

    // Clip each stripe against the actual panel, including sloped skirting and moving leaves.
    // The original draw call supplies the same matrix as its window/door frame.
    void bands(VertexConsumer out,PoseStack.Pose pose,int light,float[] v,int p,int rgb) {
        int j=p;
        for(int i=p+5;i<p+20;i+=5) if(v[i+1]<v[j+1])j=i;
        int top=j==p?p+15:j-5;
        if (v[top+1]==v[j+1]) top=j==p+15?p:j+5;
        float low=v[j+1],high=v[top+1];
        if (high-low<.001f) return;
        float slope=(v[top]-v[j])/(high-low);
        float lo=Math.min(v[p+2],v[p+12]),hi=Math.max(v[p+2],v[p+12]);
        if (hi-lo<.001f) return;
        int side=v[j]>0?1:-1;
        float start=v[j]+side*.0025f;
        for(int stripe=0;stripe<4;stripe++) {
            float a=Math.max(low,switch(stripe){case 0->2.39f;case 1->2.72f;case 2->5.47f;default->5.63f;});
            float b=Math.min(high,switch(stripe){case 0->2.72f;case 1->2.89f;case 2->5.63f;default->5.82f;});
            if(b<=a)continue;
            int tint=(stripe==1 || stripe==2)?CREAM:0xff000000|rgb;
            float xa=start+(a-low)*slope,xb=start+(b-low)*slope;
            float near=side>0?hi:lo,far=side>0?lo:hi;
            vertex(out,pose,xa,a,near,tint,light,side);
            vertex(out,pose,xa,a,far,tint,light,side);
            vertex(out,pose,xb,b,far,tint,light,side);
            vertex(out,pose,xb,b,near,tint,light,side);
        }
    }

    private void vertex(VertexConsumer out,PoseStack.Pose pose,float x,float y,float z,int tint,int light,int side) {
        out.addVertex(pose,x,y,z).setColor(tint).setUv(whiteU,whiteV).setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(light).setNormal(pose,side,0,0);
    }
}
