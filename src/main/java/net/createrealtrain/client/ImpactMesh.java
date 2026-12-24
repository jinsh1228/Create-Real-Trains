package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EnderDragonRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.Vec3;

/** Sample the current skin once. ModelPart emits six quads per cube, even for rotated limbs. */
final class ImpactMesh implements VertexConsumer {
    record Vertex(Vec3 p, float u, float v) {
        Vertex between(Vertex b,double t) {
            return new Vertex(p.lerp(b.p,t),(float)(u+(b.u-u)*t),(float)(v+(b.v-v)*t));
        }
    }
    record Face(Vertex[] corners, Vec3 normal, boolean cut) {}
    record Chunk(Vec3 offset, double radius, List<Face> faces) {}

    private static final int LIMIT=24*128;
    private final ArrayList<Vertex> input=new ArrayList<>();
    private Vec3 position;
    private ResourceLocation skin;
    final List<Chunk> chunks=new ArrayList<>();

    ResourceLocation skin() { return skin; }

    @Override public VertexConsumer addVertex(float x,float y,float z) {
        position=new Vec3(-x,-y,z);
        return this;
    }
    @Override public VertexConsumer setUv(float u,float v) {
        if (input.size()<LIMIT) input.add(new Vertex(position,u,v));
        return this;
    }
    @Override public VertexConsumer setColor(int r,int g,int b,int a) { return this; }
    @Override public VertexConsumer setNormal(float x,float y,float z) { return this; }
    @Override public VertexConsumer setUv1(int x,int y) { return this; }
    @Override public VertexConsumer setUv2(int x,int y) { return this; }

    @SuppressWarnings("unchecked")
    static ImpactMesh capture(LivingEntity entity,float force,Random random) {
        var mesh=new ImpactMesh();
        var dispatcher=Minecraft.getInstance().getEntityRenderDispatcher();
        mesh.skin=dispatcher.getRenderer(entity).getTextureLocation(entity);
        if (entity instanceof EnderDragon dragon) {
            var model=new EnderDragonRenderer.DragonModel(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.ENDER_DRAGON));
            model.prepareMobModel(dragon,0,0,1);
            model.renderToBuffer(new PoseStack(),mesh,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,-1);
            mesh.split(entity,force,random);
            return mesh;
        }
        if (!(dispatcher.getRenderer(entity) instanceof LivingEntityRenderer<?,?> renderer)) return mesh;
        EntityModel<LivingEntity> model=(EntityModel<LivingEntity>)renderer.getModel();
        model.young=entity.isBaby();
        model.riding=entity.isPassenger();
        model.attackTime=entity.getAttackAnim(0);
        float step=entity.walkAnimation.position(), amount=entity.walkAnimation.speed();
        model.prepareMobModel(entity,step,amount,0);
        model.setupAnim(entity,step,amount,entity.tickCount,entity.getYHeadRot()-entity.yBodyRot,entity.getXRot());
        model.renderToBuffer(new PoseStack(),mesh,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,-1);
        mesh.split(entity,force,random);
        return mesh;
    }

    private void split(LivingEntity entity,float force,Random random) {
        if (input.isEmpty() || input.size()%24!=0) return;
        double bottom=Double.POSITIVE_INFINITY,top=Double.NEGATIVE_INFINITY;
        for (var v:input) {
            top=Math.max(top,v.p.y);
            bottom=Math.min(bottom,v.p.y);
        }
        if (!(top-bottom>1e-4)) return;
        boolean large=entity instanceof EnderDragon;
        double scale=large ? 1 : Math.clamp(entity.getBbHeight()/(top-bottom),.08,5);
        float yaw=(float)Math.toRadians(large ? -entity.getYRot() : 180-entity.yBodyRot);
        for (int i=0;i<input.size();i++) {
            Vertex v=input.get(i);
            input.set(i,new Vertex(v.p.add(0,-bottom,0).scale(scale).yRot(yaw),v.u,v.v));
        }
        for (int i=0;i<input.size() && chunks.size()<(large?176:40);i+=24) {
            List<Vertex> box=input.subList(i,i+24);
            Vec3 longest=Vec3.ZERO;
            for (int j=0;j<24;j++) {
                Vec3 edge=box.get(j).p.subtract(box.get((j&~3)+((j+1)&3)).p);
                if (edge.lengthSqr()>longest.lengthSqr()) longest=edge;
            }
            double size=longest.length();
            if (!(size>.025)) continue;
            Vec3 axis=longest.scale(1/size);
            double start=box.stream().mapToDouble(v->axis.dot(v.p)).min().orElseThrow();
            // The two sides share the slice plane and UVs. Only the new end caps use the inside material.
            double cut=.32+random.nextDouble()*.36;
            if (size>.55 && force>.78) {
                slice(box,axis,start,size,0,cut*.68);
                slice(box,axis,start,size,cut*.68,cut*.68+.30);
                slice(box,axis,start,size,cut*.68+.30,1);
            } else if (size>.29 && random.nextFloat()<force) {
                slice(box,axis,start,size,0,cut);
                slice(box,axis,start,size,cut,1);
            } else slice(box,axis,start,size,0,1);
        }
        input.clear();
    }

    private void slice(List<Vertex> box,Vec3 axis,double start,double size,double lo,double hi) {
        Vec3 center=Vec3.ZERO;
        for (var v:box) center=center.add(v.p);
        center=center.scale(1/24d).add(axis.scale(size*(lo+hi-1)*.5));
        List<Face> faces=new ArrayList<>(6);
        double radius=.03;
        for (int j=0;j<24;j+=4) {
            Vertex[] out=new Vertex[4];
            int ends=0;
            for (int k=0;k<4;k++) {
                Vertex v=box.get(j+k);
                boolean upper=axis.dot(v.p)>start+size*.5;
                if (upper) ends++;
                double t=upper ? 1-hi : lo;
                if (t>0) {
                    // Side face: interpolate to the corresponding point on the opposite edge.
                    Vertex a=box.get(j+((k+1)&3)), b=box.get(j+((k+3)&3));
                    if (Math.abs(axis.dot(a.p.subtract(v.p)))>size*.5) v=v.between(a,t);
                    else if (Math.abs(axis.dot(b.p.subtract(v.p)))>size*.5) v=v.between(b,t);
                    else v=new Vertex(v.p.add(axis.scale((upper?-1:1)*size*t)),v.u,v.v);
                }
                out[k]=new Vertex(v.p.subtract(center),v.u,v.v);
                radius=Math.max(radius,out[k].p.length());
            }
            Vec3 n=out[1].p.subtract(out[0].p).cross(out[3].p.subtract(out[0].p)).normalize();
            if (n.lengthSqr()<.5) continue;
            faces.add(new Face(out,n,ends==0 && lo>0 || ends==4 && hi<1));
        }
        if (!faces.isEmpty()) chunks.add(new Chunk(center,Math.min(.4,radius*.58),faces));
    }
}
