package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;

/** A bounded, local powder wake. No per-flake entities or persistent world particles. */
final class SnowWake {
    private static final RenderType POWDER=RenderType.create("crt_spindrift", DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.QUADS,65536,RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
            .setCullState(RenderStateShard.NO_CULL)
            .setWriteMaskState(RenderStateShard.COLOR_WRITE).createCompositeState(false));
    private static final double[] X=new double[11], Y=new double[11];
    static {
        for (int i=0;i<X.length;i++) {
            X[i]=Math.cos(i*Math.PI/5);
            Y[i]=Math.sin(i*Math.PI/5);
        }
    }
    private SnowWake() {}

    static void draw(CarriageContraptionEntity car, PoseStack.Pose pose, MultiBufferSource buffers,
                     Vec3 eye, int seed, float clock, float partial, int snow) {
        var before=car.getPrevPositionVec();
        if (before==null || eye.y>15 || !car.level().isRaining()) return;
        double speed=car.position().subtract(before).dot(car.applyRotation(new Vec3(0,0,1),partial));
        if (Math.abs(speed)<.105 || Math.abs(speed)>6) return;
        BlockPos pos=car.blockPosition();
        var level=car.level();
        if (!level.hasChunkAt(pos) || level.getBiome(pos).value().getPrecipitationAt(pos)!=Biome.Precipitation.SNOW
            || !level.canSeeSky(pos.above(5))) return;
        double drift=Math.clamp(Math.abs(speed)/1.67,0,1.45);
        double density=Math.sqrt(drift)*(.47+.53*((snow>>>12)&63)/63.);
        int grey=220-level.getSkyDarken()*10;
        int rgb=grey<<16|(grey+9)<<8|(grey+22);
        var out=buffers.getBuffer(POWDER);
        for (int end=-1;end<=1;end+=2) for (int sign=-1;sign<=1;sign+=2) {
            // A pair of streams leaves each bogie, accelerates outwards, curls up, then settles.
            if (eye.x*sign<0 && Math.abs(eye.z)<16) continue;
            double phase=(seed&255)*.031+sign*.14+end*.29;
            for (int i=0;i<13;i++) {
                double t=clock*(.018+.004*(i%4))+i*.618+phase;
                t-=Math.floor(t);
                double arc=Math.sin(t*Math.PI);
                double x=sign*(1.68+1.72*t+.23*Math.sin(phase+i+t*6));
                double y=.52+arc*(.35+.66*drift+.22*Math.sin(i*31+phase));
                double z=end*12.05-Math.signum(speed)*t*(5+7*drift);
                double radius=.24+(.66+.59*drift)*t;
                double alpha=arc*density;
                double angle=Math.atan2(eye.x-x,eye.z-z);
                double sideX=Math.cos(angle)*radius*1.42,sideZ=-Math.sin(angle)*radius*1.42;
                for (int k=0;k<10;k++) {
                    vertex(pose,out,x,y,z,rgb,(int)(52*alpha));
                    vertex(pose,out,x+sideX*X[k],y+radius*Y[k],z+sideZ*X[k],rgb,0);
                    vertex(pose,out,x+sideX*X[k+1],y+radius*Y[k+1],z+sideZ*X[k+1],rgb,0);
                    vertex(pose,out,x,y,z,rgb,(int)(52*alpha));
                }
            }
        }
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer out,double x,double y,double z,int rgb,int a) {
        out.addVertex(pose,(float)x,(float)y,(float)z).setColor(rgb|a<<24);
    }
}
