package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Pre-tessellate the upward-facing metal once, including the ledge beneath the moving wipers.
 * The snow surface intersects its support at patch edges. It never wraps the entire car. */
final class SnowCover {
    private static final RenderType SNOW = RenderType.entitySolid(
        ResourceLocation.withDefaultNamespace("textures/block/snow.png"));
    private static final Map<CarMesh.Model, Sheet[]> SHEETS = new WeakHashMap<>();
    private static final Map<CarMesh.Model, Sheet[]> DISTANT = new WeakHashMap<>();
    private record Corner(float x,float y,float z,float field,float capacity,int tint) {}
    private record Sheet(Corner a, Corner b, Corner c, Corner d, float nx,float ny,float nz,
                         boolean base, boolean mirrored, boolean detail) {}
    private SnowCover() {}

    static void draw(PoseStack.Pose pose, MultiBufferSource buffers, int light, CarMesh.Model model,
                     int packed, boolean installed, boolean spare, double distance2, int seed) {
        if (packed == 0 || distance2 > 150*150) return;
        var geometry=distance2<34*34 ? SHEETS.computeIfAbsent(model,m -> surfaces(m,true))
            : DISTANT.computeIfAbsent(model,m -> surfaces(m,false));
        var out = buffers.getBuffer(SNOW);
        for (Sheet s : geometry) {
            if ((s.base && !installed) || (s.mirrored && !spare) || (s.detail && distance2>52*52)) continue;
            float a=depth(s.a,packed,seed), b=depth(s.b,packed,seed);
            float c=depth(s.c,packed,seed), d=depth(s.d,packed,seed);
            if (Math.max(Math.max(a,b),Math.max(c,d))<=0) continue;
            emit(pose,out,light,s,s.a,a);
            emit(pose,out,light,s,s.b,b);
            emit(pose,out,light,s,s.c,c);
            emit(pose,out,light,s,s.d,d);
        }
    }

    private static float depth(Corner p,int packed,int seed) {
        float station=Math.clamp(2+p.z*.125f,0,4);
        int i=Math.min(3,(int)station);
        int left=packed>>>(6*i)&63, right=packed>>>(6*i+6)&63;
        float snow=(left+(right-left)*(station-i))/63f;
        // A small repeatable difference between cars keeps a long formation from tiling.
        int k=seed^(int)(p.z*3.8f)*0x1f123bb5^(int)(p.x*4)*0x5f356495;
        float wind=(k>>>24)/255f-.5f;
        return Math.max(-.028f, p.capacity*(snow*(1.08f+.24f*wind)-p.field));
    }

    private static void emit(PoseStack.Pose pose, VertexConsumer out, int light, Sheet s, Corner p, float d) {
        int col=d<.006f ? 0xffc7d7e3 : p.tint;
        out.addVertex(pose,p.x,p.y+d,p.z).setColor(col).setUv(.5f+p.x*.16f,.5f+p.z*.028f)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,s.nx,s.ny,s.nz);
    }

    private static Sheet[] surfaces(CarMesh.Model model,boolean near) {
        var result=new ArrayList<Sheet>();
        for (int g=0;g<model.batches().length;g++) {
            var batch = model.batches()[g];
            // Moving fairings already receive the shell's snow shading.
            String group = model.groups()[g];
            if (group.equals("n700s_cap") || group.equals("n700s_collar")
                    || group.equals("n700s_coupler") || group.equals("n700s_recess")) continue;
            if (batch.layer()!=0 || batch.bogie()>=0 || batch.door()>=0 || batch.handle()) continue;
            float[] v=batch.vertices(), n=batch.normals();
            for (int f=0,j=0;f<v.length;f+=20,j+=3) {
                if (n[j+1]<.46f) continue;
                float minY=Float.MAX_VALUE, end=Float.MAX_VALUE, far=0;
                for (int p=f;p<f+20;p+=5) {
                    minY=Math.min(minY,v[p+1]);
                    end=Math.min(end,Math.abs(v[p+2]));
                    far=Math.max(far,Math.abs(v[p+2]));
                }
                boolean trim=minY<5.83f;
                if (trim && (far<17.25f || end<17.20f || minY<1.12f || minY>4.05f)) continue;
                boolean fine=trim || batch.collectorBase();
                int rows=parts(v,f,f+5,f+10,f+15,fine,near);
                int cols=parts(v,f+5,f+10,f+15,f,fine,near);
                for (int copy=0;copy<=(batch.collectorBase()?1:0);copy++) {
                    boolean mirror=copy!=0;
                    Corner[] vertices=new Corner[(rows+1)*(cols+1)];
                    for (int x=0;x<=rows;x++) for (int z=0;z<=cols;z++) {
                        float u=(float)x/rows,w=(float)z/cols;
                        float a=coord(v,f,u,w), y=coord(v,f+1,u,w), b=coord(v,f+2,u,w)*(mirror?-1:1);
                        vertices[x*(cols+1)+z]=corner(a,y,b,trim);
                    }
                    for (int x=0;x<rows;x++) for (int z=0;z<cols;z++) {
                        int i=x*(cols+1)+z;
                        Corner a=vertices[i], b=vertices[i+cols+1], d=vertices[i+1];
                        result.add(new Sheet(a,mirror?d:b,vertices[i+cols+2],mirror?b:d,
                            n[j],n[j+1],mirror?-n[j+2]:n[j+2],batch.collectorBase(),mirror,fine));
                    }
                }
            }
        }
        return result.toArray(Sheet[]::new);
    }

    private static int parts(float[] v,int a,int b,int c,int d,boolean fine,boolean near) {
        float dx=Math.max(Math.abs(v[a]-v[b]),Math.abs(v[c]-v[d]));
        float dz=Math.max(Math.abs(v[a+2]-v[b+2]),Math.abs(v[c+2]-v[d+2]));
        return Math.clamp((int)Math.ceil(Math.max(dx,dz)/(near ? (fine?.16:.235) : .74)),1,155);
    }

    private static float coord(float[] v,int p,float u,float w) {
        return (v[p]*(1-u)+v[p+5]*u)*(1-w)+(v[p+15]*(1-u)+v[p+10]*u)*w;
    }

    private static Corner corner(float x,float y,float z,boolean trim) {
        // Broad drifts with finer erosion on the shoulders. Keep the same field at shared seams.
        float ripple=(float)(.075*Math.sin(x*3.12+z*1.81)+.054*Math.sin(z*4.25-x*6.72)
            +.042*Math.cos(x*14.6+z*11.4)+.067*Math.sin(z*.89+x*.75));
        float edge=Math.max(0,Math.abs(x)-2.19f);
        float end=Math.max(0,Math.abs(z)-16.86f);
        // The exposed crown and cooling grilles clear first. Keep narrow deposits
        // between the longitudinal ribs and irregular banks downwind of housings.
        float crown=1-Math.min(1,Math.abs(x)*.8f);
        float streak=(float)(.09*Math.sin(16*x+.46*Math.sin(z*.8))+.125*Math.sin(2.1*x+z*.53)
            +.13*Math.cos(5*x-z*.33)+.08*Math.sin(31*x+z*17));
        float field=.30f+.31f*crown+1.7f*ripple+streak+edge*edge*4.25f+end*end*4.6f;
        if (y>6.75f) field+=.38f+.14f*crown;
        if (trim) field=.34f+1.7f*ripple;
        float capacity=trim ? .048f : y>6.65f ? .074f : .137f;
        int shade=(int)Math.clamp(245-43*ripple-25*edge-17*streak,211,249);
        return new Corner(x,y,z,Math.max(.023f,field),capacity,
            0xff000000|shade<<16|(shade+4)<<8|255);
    }
}
