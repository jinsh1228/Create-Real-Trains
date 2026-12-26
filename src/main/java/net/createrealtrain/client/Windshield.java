package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.ArrayList;
import java.util.Random;
import net.createrealtrain.E235Auxiliary;
import net.createrealtrain.E235Layout;
import net.createrealtrain.integration.CabLights;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Both sides of the cab see the same two physical blades and the same deposits on the glass. */
record Windshield(CarMesh.Batch left, CarMesh.Batch right) {
    static final float LEFT=-1.35f, RIGHT=.52f, BASE=3.62f, ANGLE=95;
    static final int STROKE=12, PERIOD=42;

    // The original cab meshes bake both arms into the shell. Extract before computing paint
    // and before the GPU upload, leaving pivots and trim on the fixed body.
    static Windshield split(float[] vertices, float[] normals) {
        var a=new ArrayList<Integer>();
        var b=new ArrayList<Integer>();
        for (int i=0;i<vertices.length;i+=20) {
            float lo=10,hi=-10,y=10;
            for (int v=i;v<i+20;v+=5) {
                float h=vertices[v+1], z=vertices[v+2];
                if (h<3.598f || h>3.940f || z< -17.316f || z> -17.254f) { lo=10; hi=-10; y=0; break; }
                lo=Math.min(lo,vertices[v]);
                hi=Math.max(hi,vertices[v]);
                y=Math.min(y,h);
            }
            if (hi-lo>.20f || y>=3.74f) (hi<0?a:b).add(i/20);
        }
        // An alternative resource pack may have completely different glass and arm positions.
        if (a.size()!=27 || b.size()!=27) return null;
        var pair=new Windshield(blade(a,vertices,normals),blade(b,vertices,normals));
        int keep=0, i=0, j=0;
        for (int f=0;f<normals.length/3;f++) {
            if (i<a.size() && a.get(i)==f) {i++;continue;}
            if (j<b.size() && b.get(j)==f) {j++;continue;}
            if (keep!=f) {
                System.arraycopy(vertices,f*20,vertices,keep*20,20);
                System.arraycopy(normals,f*3,normals,keep*3,3);
            }
            keep++;
        }
        return pair;
    }

    private static CarMesh.Batch blade(ArrayList<Integer> faces,float[] vertices,float[] normals) {
        float[] v=new float[faces.size()*20],n=new float[faces.size()*3];
        for (int f=0;f<faces.size();f++) {
            System.arraycopy(vertices,faces.get(f)*20,v,f*20,20);
            System.arraycopy(normals,faces.get(f)*3,n,f*3,3);
        }
        return new CarMesh.Batch(-1,false,-1,-1,0,CabLights.OFF,false,false,v,n,null,null);
    }

    int faces() { return (left.normals().length+right.normals().length)/3; }

    static final class Motor {
        long sample=Long.MIN_VALUE, park=Long.MIN_VALUE;
        boolean active;
        float phase(CarriageContraptionEntity car,float partial,int depth) {
            long now=car.level().getGameTime();
            int tick=Math.floorMod(now,PERIOD);
            if (sample!=now) {
                sample=now;
                active=false;
                var level=car.level();
                if (depth>0 && level.isRaining()) {
                    var point=E235Layout.point(car.getContraption(),0,6.42,-16);
                    var pos=BlockPos.containing(car.toGlobalVector(point,1));
                    active=level.hasChunkAt(pos) && level.canSeeSky(pos)
                        && level.getHeight(Heightmap.Types.MOTION_BLOCKING,pos.getX(),pos.getZ())<=pos.getY()
                        && level.getBiome(pos).value().getPrecipitationAt(pos)==Biome.Precipitation.SNOW;
                }
                if (active) park=now-tick+2*STROKE;
            }
            // Complete the return stroke when entering a tunnel or leaving a snow shower.
            return active || now<park ? tick+partial : -1;
        }
    }

    void blades(float phase,PoseStack pose,MultiBufferSource buffers,int light,CarMesh.Model model,
                Vec3 eye,CabLights lamps,E235Auxiliary.Supply supply) {
        float angle=phase<0 || phase>=2*STROKE ? 0 : ANGLE*.5f*(1-(float)Math.cos(phase*Math.PI/STROKE));
        for (int i=0;i<2;i++) {
            float x=i==0?LEFT:RIGHT;
            pose.pushPose();
            pose.translate(x,BASE,0);
            pose.mulPose(Axis.ZP.rotationDegrees(angle));
            pose.translate(-x,-BASE,0);
            (i==0?left:right).draw(pose.last(),buffers,light,model,eye,lamps,false,supply,0,false);
            pose.popPose();
        }
    }

    // Solve the sweep of the actual slanted rubber strip at each radius once. The edge ridge
    // is outside the swept sector. Within it, age is counted from the last pass in either direction.
    private record Drop(float x,float y,float opacity,float hit,float flake) {
        static Drop at(float x,float y,Random rng) {
            float edge=Math.min(2.16f-Math.abs(x),Math.min(5.46f-y,(y-3.69f)*.6f));
            double ridge=0;
            float hit=-1;
            for (int side=0;side<2;side++) {
                double dx=x-(side==0?LEFT:RIGHT),dy=y-BASE,r=Math.hypot(dx,dy);
                double start=Math.atan2(.14,.91)+Math.asin(.0996/Math.max(.35,r));
                double f=(Math.atan2(dy,dx)-start)/Math.toRadians(ANGLE);
                double outside=Math.max(Math.max(.35-r,r-1.267),Math.max(-f,f-1)*r);
                if (outside<=0) hit=(float)(STROKE*Math.acos(1-2*f)/Math.PI);
                else ridge=Math.max(ridge,1-outside/.075);
            }
            float grain=rng.nextFloat();
            double noise=.13*Math.sin(19*x+6*y)+.11*Math.sin(33*y-7*x)+.07*Math.sin(47*x+31*y);
            float opacity=(float)(.12+.42*grain*grain+noise+ridge*.58+Math.max(0,1-edge/.23)*.86);
            return new Drop(x,y,opacity,hit,grain);
        }
        int alpha(float phase,float depth) {
            float amount=opacity;
            if (hit>=0) {
                if (phase<0) return 0;
                float back=2*STROKE-hit;
                float age=phase>=back ? phase-back : phase>=hit ? phase-hit : phase+PERIOD-back;
                amount=(age/PERIOD)*(.045f+.67f*Math.max(0,(flake-.91f)/.09f));
            }
            return Math.clamp((int)(amount*depth*255),0,245);
        }
        void emit(VertexConsumer out,PoseStack.Pose pose,int light,int alpha) {
            out.addVertex(pose,x,y,-17.241f).setColor(alpha<<24|0xe9f5ff)
                .setUv(E235Glazing.WHITE_U,E235Glazing.WHITE_V).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose,0,0,-1);
        }
    }

    private static final class Film {
        final int cols;
        final Drop[] drops;
        final int[] alpha;
        Film(int w,int h) {
            cols=w+1;
            drops=new Drop[cols*(h+1)];
            alpha=new int[drops.length];
            Random rng=new Random(235);
            for (int j=0;j<=h;j++) for (int i=0;i<=w;i++) {
                float u=i==0||i==w?i:i+.68f*(rng.nextFloat()-.5f);
                float v=j==0||j==h?j:j+.68f*(rng.nextFloat()-.5f);
                drops[j*cols+i]=Drop.at(-2.16f+4.32f*u/w,3.695f+1.76f*v/h,rng);
            }
        }
        void draw(PoseStack.Pose pose,VertexConsumer out,int light,float depth,float phase) {
            for (int i=0;i<drops.length;i++) alpha[i]=drops[i].alpha(phase,depth);
            for (int i=cols+1;i<drops.length;i++) {
                if (i%cols==0 || (alpha[i]|alpha[i-1]|alpha[i-cols]|alpha[i-1-cols])<3) continue;
                drops[i].emit(out,pose,light,alpha[i]);
                drops[i-cols].emit(out,pose,light,alpha[i-cols]);
                drops[i-cols-1].emit(out,pose,light,alpha[i-cols-1]);
                drops[i-1].emit(out,pose,light,alpha[i-1]);
            }
        }
    }

    private static final class Films {
        static final Film CLOSE=new Film(104,44), DISTANT=new Film(34,14);
    }
    static void glass(PoseStack.Pose pose,MultiBufferSource buffers,int light,int depth,float phase,Vec3 eye) {
        var film=eye.distanceToSqr(0,4.5,-17.24)<12*12 ? Films.CLOSE : Films.DISTANT;
        film.draw(pose,buffers.getBuffer(E235Glazing.LAYER),light,(float)Math.sqrt(depth/63f),phase);
    }
}
