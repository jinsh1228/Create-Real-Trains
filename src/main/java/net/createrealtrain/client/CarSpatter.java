package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.createrealtrain.E235Layout;
import net.createrealtrain.ImpactBurst;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Store marks separately from the livery and shared GPU buffers, including on moving door leaves. */
final class CarSpatter {
    private static final RenderType MATERIAL=RenderType.entityCutoutNoCull(
        ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png"));
    private static final Map<UUID,List<CarSpatter>> CARS=new HashMap<>();
    private final Map<Integer,List<ImpactPrint.Patch>> layers=new HashMap<>();
    private final boolean side;
    private final int sign;
    private int age;
    private ImpactPrint print;

    private CarSpatter(boolean side,int sign,float u,float y,float force,long seed,int delay) {
        this.side=side;
        this.sign=sign;
        age=-delay;
        print=new ImpactPrint(side,sign,u,y,force,seed);
    }

    static void hit(CarriageContraptionEntity car, LivingEntity mob, ImpactBurst hit, float force, int delay) {
        var body=car.getContraption();
        if (body==null || !E235Layout.isCar(body)) return;
        var center=E235Layout.center(body);
        var point=mob.getBoundingBox().getCenter();
        var local=car.toLocalVector(point,1);
        var axis=car.toLocalVector(point.add(new Vec3(hit.direction())),1).subtract(local);
        // Side hits have a predominantly lateral impulse. The leading cab can face
        // either world direction, including when the train is reversing.
        boolean side=Math.abs(axis.x)>Math.abs(axis.z);
        int sign=(side?axis.x:axis.z)<0?-1:1;
        double u=side ? (local.z-center.z)/E235Layout.horizontalScale(body) : -sign*hit.offset()*2.46;
        double y=(local.y-center.y)/E235Layout.heightScale(body);
        var list=CARS.computeIfAbsent(car.getUUID(),id->new ArrayList<>());
        if (list.size()>=64) list.removeFirst();
        long seed=mob.getUUID().getMostSignificantBits();
        float volume=BloodFlow.litres(mob.getBbWidth(),mob.getBbHeight());
        float spread=force*Math.clamp((float)Math.pow(volume*.5,.28),.68f,2.35f);
        var stain=new CarSpatter(side,sign,(float)Math.clamp(u,-16.9,16.9),
            (float)Math.clamp(y+.32*force,side?1.8:1.48,5.65),spread,seed,delay);
        list.add(stain);
        if (!side && sign<0 && !E235Layout.isCoach(body) && !E235Layout.isLegacyCab(body)
                && net.createrealtrain.Seibu2071.number(body)==0)
            if (net.createrealtrain.Shinkansen.number(body)!=0)
                NoseDamage.hit(car.getUUID(),stain,(float)u,(float)y,force,seed,delay);
            else FrontDamage.hit(car.getUUID(),stain,(float)u,(float)y,force,seed,delay);
    }

    static void clear() {
        CARS.clear();
        TrackStains.clear();
        FrontDamage.clear();
        NoseDamage.clear();
    }

    static void tick() {
        TrackStains.tick();
        FrontDamage.tick();
        NoseDamage.tick();
        if (CARS.isEmpty()) return;
        CARS.values().removeIf(marks->{
            marks.removeIf(mark->++mark.age>=ImpactPrint.LIFETIME);
            return marks.isEmpty();
        });
    }

    static List<CarSpatter> visible(CarriageContraptionEntity car,CarMesh.Model model) {
        if (CARS.isEmpty()) return null;
        var list=CARS.get(car.getUUID());
        if (list!=null) for (var mark:list) {
            if (mark.print==null || mark.age<0) continue;
            var batches=model.batches();
            for (int i=0;i<batches.length;i++) {
                var batch=batches[i];
                if (batch.bogie()>=0 || batch.collectorBase() || batch.handle() || batch.layer()==3 || batch.layer()==10
                        || batch.door()>=0 && E235Layout.doorOpen(car.getContraption(),batch.door())) continue;
                mark.print.project(i,batch.vertices(),batch.normals());
            }
            for (var patch:mark.print.patches())
                mark.layers.computeIfAbsent(patch.group(),unused->new ArrayList<>()).add(patch);
            mark.print=null;
        }
        return list;
    }

    void draw(int group,PoseStack.Pose pose,MultiBufferSource buffers,int light) {
        var patches=layers.get(group);
        if (patches==null) return;
        var out=buffers.getBuffer(MATERIAL);
        for (var p:patches) {
            float w=p.halfWidth(), h=p.halfHeight();
            corner(out,pose,light,p,-w,-h);
            corner(out,pose,light,p,w,-h);
            corner(out,pose,light,p,w,h);
            corner(out,pose,light,p,-w,h);
        }
    }

    private void corner(VertexConsumer out,PoseStack.Pose pose,int light,ImpactPrint.Patch p,float dx,float dy) {
        float u=p.u()+dx, d=p.depth()+dx*p.slopeU()+dy*p.slopeY();
        if (!side && sign<0) d+=FrontDamage.shift(this,u,p.y()+dy,d);
        float y=p.y()+dy;
        var dent=side || sign>0 ? null : NoseDamage.of(this);
        if (dent!=null) {
            var move=dent.shift(u,y,d);
            u+=move.x;
            y+=move.y;
            d+=move.z;
        }
        out.addVertex(pose,side?d:u,y,side?u:d).setColor(p.color()).setUv(.5f,.5f)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,side?sign:0,0,side?0:sign);
    }
}
