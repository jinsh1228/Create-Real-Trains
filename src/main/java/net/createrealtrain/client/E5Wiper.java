package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235Layout;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;

/** One active driver's blade. The other remains parked on the opposite reveal. */
final class E5Wiper {
    // Section coordinates of the raked glass. The tip and every intermediate
    // shoe are projected back onto the transverse curvature as the arm turns.
    private static final double[] E5_Z={-14.77,-14.65,-14.54,-14.37,-14.05,-13.63,-13.20,-12.70,-12.20,-11.90};
    private static final double[] E5_X={-.988,-1.164,-1.290,-1.319,-1.322,-1.329,-1.308,-1.261,-1.220,-1.189};
    private static final double[] Y={4.047,4.093,4.138,4.206,4.339,4.510,4.697,4.898,5.091,5.211};
    private static final double[] J_X={0,.11,.20,.28,.355,.425,.491,.56,.622};
    private static final double[] J_Z={-19.28,-19.17,-19.03,-18.87,-18.70,-18.53,-18.36,-18.19,-18.02};
    private final double[] X, Z;
    private final double ARC, RAKE;
    private final boolean j;

    E5Wiper(boolean j) {
        this.j = j;
        X = j ? J_X : E5_X;
        Z = j ? J_Z : E5_Z;
        ARC = j ? -.945 : .725;
        RAKE = j ? 1.074 : 1.079;
    }
    private float started=Float.NaN, period, lastCheck=Float.NEGATIVE_INFINITY, wet;
    private boolean raining, snow;

    private double glass(double x,double z) {
        if (j) {
            double u = x / .865;
            return 4.19 + (1.06/2.70)*(z+19.25) - .062*u*u;
        }
        int i=1;
        while (i<Z.length-1 && z>Z[i]) i++;
        double frac=Math.clamp((z-Z[i-1])/(Z[i]-Z[i-1]),0,1);
        double top=Y[i-1]+frac*(Y[i]-Y[i-1]);
        double u=Math.abs(x)/2.988;
        return 3.24+(top-3.24)*Math.sqrt(1-u*u)*(1-.006*u);
    }

    /** Called before opaque batches. Returning true suppresses only the parked
     * driver's blade. Complete a stroke even on entering a tunnel. */
    boolean draw(CarriageContraptionEntity car,float time,float tick,PoseStack stack,
                 MultiBufferSource buffers,int light,Vec3 eye,boolean powered) {
        if (eye.distanceToSqr(0,4.5,j ? -17.9 : -12)>140*140) return false;
        if (time-lastCheck>=2 || time<lastCheck) {
            var level=car.level();
            raining=false;
            if (level.isRaining()) {
                var point=E235Layout.point(car.getContraption(),0,6.1,j ? -17.96 : -13.18);
                var pos=BlockPos.containing(car.toGlobalVector(point,tick));
                if (level.hasChunkAt(pos) && level.canSeeSky(pos)) {
                    var type=level.getBiome(pos).value().getPrecipitationAt(pos);
                    if (type!=Biome.Precipitation.NONE) {
                        raining=true;
                        snow=type==Biome.Precipitation.SNOW;
                    }
                }
            }
            float elapsed=Math.clamp(time-lastCheck,0f,10f);
            wet=Math.clamp(wet+(raining ? elapsed*.075f : -elapsed*.02f),0f,1f);
            lastCheck=time;
        }
        if (time-started>=period) started=Float.NaN;
        if (powered && raining && Float.isNaN(started)) {
            started=time;
            period=car.level().isThundering() ? 22 : snow ? 28 : 32;
        }
        boolean moving=Float.isFinite(started);
        double phase=moving ? (time-started)/period : 0;
        double angle=ARC*(.5-.5*Math.cos(phase*2*Math.PI));
        if (moving) blade(stack.last(),buffers.getBuffer(PantographRenderer.METAL),light,angle);
        if (wet>0 && !IrisShaders.shadowPass() && eye.distanceToSqr(0,4.5,j ? -17.9 : -12)<42*42)
            drops(stack.last(),buffers.getBuffer(E235Glazing.LAYER),light,phase,moving);
        return moving;
    }

    private void blade(PoseStack.Pose pose,VertexConsumer out,int light,double angle) {
        Vec3 base=new Vec3(X[0],j ? glass(X[0],Z[0])+.032 : 4.031,Z[0]-.018);
        Vec3 last=base;
        double sine=Math.sin(angle), cosine=Math.cos(angle);
        for (int i=1;i<Z.length;i++) {
            double u=X[i]-X[0], v=(Z[i]-Z[0])*RAKE;
            double x=X[0]+cosine*u+sine*v;
            double z=Z[0]+(cosine*v-sine*u)/RAKE;
            var shoe=new Vec3(x,glass(x,z)+.032,z-.018);
            PantographRenderer.rod(pose,out,light,last,shoe,j ? .021 : .031,0xff111b21);
            if (i==6) {
                double length = j ? -.112 : .188;
                Vec3 link=shoe.add(length*cosine,j ? .035 : .055,-length*sine/RAKE);
                PantographRenderer.rod(pose,out,light,base.add(0,.051,0),link,.028,0xff2c383e);
                PantographRenderer.rod(pose,out,light,shoe,link,.031,0xff67777e);
            }
            last=shoe;
        }
    }

    // A deterministic angular distribution lets each bead re-form after the
    // last crossing of its radius, without spawning world particles.
    private void drops(PoseStack.Pose pose,VertexConsumer out,int light,double phase,boolean moving) {
        for (int i=1;i<=168;i++) {
            double radius=.45+2.56*((i*.61803399)%1);
            double az=(j ? -.79 : -.20)+(j ? 1.55 : 1.19)*((i*.38312765+i*i*.023719)%1);
            double x=X[0]+Math.sin(az)*radius, z=Z[0]+Math.cos(az)*radius/RAKE;
            if (Math.abs(x)>(j ? .77 : 1.12) || z < (j ? -19.10 : -14.52) || z > (j ? -16.64 : -12.06)) continue;
            double along=j ? (az-.48)/ARC : (az+Math.asin(Math.min(.92,.30/radius)))/ARC;
            double amount=wet;
            if (moving && along>0 && along<1) {
                double pass=Math.acos(1-2*along)/(2*Math.PI);
                double age=phase<pass ? phase+pass : phase<1-pass ? phase-pass : phase+pass-1;
                amount*=Math.clamp((age-.038)*3.6,0,1);
            }
            if (amount<.08) continue;
            double w=(snow ? .013 : .008)*(1+.7*((i*.327)%1));
            double h=snow ? w : w*1.82;
            int alpha=(int)((snow ? 152 : 99)*amount);
            int color=alpha<<24|0xdceefb;
            drop(pose,out,light,x-w,z,color);
            drop(pose,out,light,x,z+h,color);
            drop(pose,out,light,x+w,z,color);
            drop(pose,out,light,x,z-h,color);
        }
    }

    private void drop(PoseStack.Pose pose,VertexConsumer out,int light,double x,double z,int color) {
        out.addVertex(pose,(float)x,(float)glass(x,z)+.013f,(float)z-.008f)
           .setColor(color).setUv(E235Glazing.WHITE_U,E235Glazing.WHITE_V)
           .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,0,.88f,-.475f);
    }
}
