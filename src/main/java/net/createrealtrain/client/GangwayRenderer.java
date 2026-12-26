package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235Layout;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Each coupled end contributes half the tread plate and drawbar, meeting its partner on curves. */
final class GangwayRenderer {
    private static final RenderType STEEL = RenderType.entityCutoutNoCull(
            ResourceLocation.fromNamespaceAndPath("create_real_trains","textures/car/gangway_tread.png"));

    static void draw(CarriageContraptionEntity car, float tick, PoseStack pose, MultiBufferSource buffers, int light, Vec3 shift) {
        var carriage = car.getCarriage();
        if (carriage == null || carriage.train == null || carriage.train.carriages.size() < 2) return;
        var consist = carriage.train.carriages;
        int index = consist.indexOf(carriage);
        if (index < 0) return;
        int orientation = E235Layout.isReversed(car.getContraption()) ? -1 : 1;
        for (int step = -1; step <= 1; step += 2) {
            int next = index + step;
            if (next < 0 || next >= consist.size()) continue;
            int end = step * orientation;
            if (end < 0 && !E235Layout.isCoach(car.getContraption())) continue;
            var mate = consist.get(next).anyAvailableEntity();
            if (mate == null || mate.level() != car.level() || !E235Layout.isCar(mate.getContraption())) continue;
            int mateEnd = E235Layout.isReversed(mate.getContraption()) ? step : -step;
            if (mateEnd < 0 && !E235Layout.isCoach(mate.getContraption())) continue;

            Vec3 origin = E235Layout.center(car.getContraption());
            Vec3 other = E235Layout.center(mate.getContraption());
            Vec3 right = car.toGlobalVector(origin.add(1,0,0),tick).subtract(car.toGlobalVector(origin,tick));
            Vec3 otherRight = mate.toGlobalVector(other.add(1,0,0),tick).subtract(mate.toGlobalVector(other,tick));
            double flip = right.dot(otherRight) >= 0 ? 1 : -1;
            double scale = E235Layout.heightScale(car.getContraption());
            double horizontal = E235Layout.horizontalScale(car.getContraption());
            double extra = net.createrealtrain.E5.number(carriage) != 0 ? 4.5 : 0;
            Vec3 sill = E235Layout.point(mate.getContraption(),0,2,mateEnd*(17.50 + extra));
            if (extra > 0) {
                if (!E5Renderer.aligned(mate)) continue;
                Vec3 offset = E5Renderer.displayOffset(mate, tick).subtract(shift);
                if (offset.lengthSqr() > 1e-8) {
                    Vec3 delta = mate.toLocalVector(mate.toGlobalVector(other, tick).add(offset), tick).subtract(other);
                    other = other.add(delta);
                    sill = sill.add(delta);
                }
            }
            Vec3 otherSill = car.toLocalVector(mate.toGlobalVector(sill,tick),tick).subtract(origin);
            if (otherSill.distanceToSqr(new Vec3(0,2*scale,end*(17.50 + extra)*horizontal)) > 25) continue;
            var out = buffers.getBuffer(STEEL);
            // Lap the tread over each fixed sill and under the concertina side folds, including
            // at their widest part. The two halves follow the same moving midpoint on curves.
            halfBridge(car,mate,tick,origin,other,end,mateEnd,flip,.956*horizontal,2.044*scale,.092*scale,(17.19 + extra)*horizontal,pose.last(),out,light,true);
            halfBridge(car,mate,tick,origin,other,end,mateEnd,flip,.157*horizontal,1.105*scale,.235*scale,(17.62 + extra)*horizontal,pose.last(),out,light,false);
            bellows(car,mate,tick,origin,other,end,mateEnd,flip,horizontal,scale,pose.last(),out,light);
            if (extra > 0) {
                fairing(car, mate, tick, origin, other, end, mateEnd, flip, horizontal, pose.last(), out, light);
            }
        }
    }

    private static final double[][] OUTLINE = {
        {-2.45,.29}, {-2.91,1.48}, {-2.98,3.5}, {-2.9,5.55}, {-2.55,6.05}, {-2,6.31}, {0,6.47},
        {2,6.31}, {2.55,6.05}, {2.9,5.55}, {2.98,3.5}, {2.91,1.48}, {2.45,.29}
    };

    private static void fairing(CarriageContraptionEntity car, CarriageContraptionEntity mate, float tick,
            Vec3 origin, Vec3 other, int end, int mateEnd, double flip, double scale,
            PoseStack.Pose pose, VertexConsumer out, int light) {
        Vec3[] start = new Vec3[OUTLINE.length], middle = new Vec3[OUTLINE.length];
        for (int i = 0; i < OUTLINE.length; i++) {
            double x = OUTLINE[i][0] * scale, y = OUTLINE[i][1] * scale;
            start[i] = new Vec3(x, y, end * 21.77 * scale);
            Vec3 opposite = other.add(x * flip, y, mateEnd * 21.77 * scale);
            Vec3 target = car.toLocalVector(mate.toGlobalVector(opposite, tick), tick).subtract(origin);
            middle[i] = start[i].lerp(target, .5);
        }
        for (int i = 0; i < OUTLINE.length; i++) {
            int j = (i + 1) % OUTLINE.length;
            int tint = OUTLINE[i][1] > 3.4 && OUTLINE[j][1] > 3.4 ? 0xff11787c : 0xffb3bdc3;
            Vec3 a = start[i].lerp(middle[i], .87), b = start[j].lerp(middle[j], .87);
            quad(start[i], start[j], b, a, pose, out, light, tint);
            quad(a, b, middle[j], middle[i], pose, out, light, 0xff26333c);
        }
    }

    private static void bellows(CarriageContraptionEntity car, CarriageContraptionEntity mate, float tick,
                                Vec3 origin, Vec3 other, int end, int mateEnd, double flip,
                                double horizontal, double scale, PoseStack.Pose pose, VertexConsumer out, int light) {
        Vec3[] previous = null;
        for (int fold=0; fold<=6; fold++) {
            double pleat = (fold & 1) == 0 ? 0 : .055;
            double half = (.89 + pleat) * horizontal;
            double base = (2.015 - pleat) * scale, top = (5.395 + pleat) * scale;
            double reach = (net.createrealtrain.E5.number(car.getContraption()) != 0 ? 21.75 : 17.35) * horizontal;
            Vec3[] ring = {new Vec3(-half,base,end*reach), new Vec3(-half,top,end*reach),
                           new Vec3(half,top,end*reach), new Vec3(half,base,end*reach)};
            for (int corner=0;corner<ring.length;corner++) {
                Vec3 p = ring[corner];
                Vec3 opposite = other.add(p.x*flip,p.y,mateEnd*reach);
                Vec3 target = car.toLocalVector(mate.toGlobalVector(opposite,tick),tick).subtract(origin);
                ring[corner] = p.lerp(target, fold / 12d);
            }
            if (previous != null) for (int face=0;face<4;face++) {
                int color = (fold & 1) == 0 ? 0xff474b4e : 0xff64696a;
                int next = (face+1)%4;
                quad(previous[face], previous[next], ring[next], ring[face], pose, out, light, color);
            }
            previous = ring;
        }
    }

    private static void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, PoseStack.Pose pose, VertexConsumer out, int light, int color) {
        var n = b.subtract(a).cross(d.subtract(a)).normalize();
        for (var p : new Vec3[]{a,b,c,d})
            out.addVertex(pose,(float)p.x,(float)p.y,(float)p.z).setColor(color).setUv(.50f,.97f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,(float)n.x,(float)n.y,(float)n.z);
    }

    private static void halfBridge(CarriageContraptionEntity car, CarriageContraptionEntity mate, float tick,
                                   Vec3 origin, Vec3 other, int end, int mateEnd, double flip, double width,
                                   double height, double depth, double reach, PoseStack.Pose pose,
                                   VertexConsumer out, int light, boolean tread) {
        Vec3[] p = new Vec3[4];
        p[0] = new Vec3(-width,height,end*reach);
        p[1] = new Vec3(width,height,end*reach);
        for (int i=0; i<2; i++) {
            Vec3 opposite = other.add(p[i].x*flip, height, mateEnd*reach);
            Vec3 target = car.toLocalVector(mate.toGlobalVector(opposite,tick),tick).subtract(origin);
            p[3-i] = p[i].lerp(target,.5);
        }
        face(pose,out,light,p[0],p[1],p[2],p[3],tread,0,1,0);
        face(pose,out,light,p[3].add(0,-depth,0),p[2].add(0,-depth,0),
            p[1].add(0,-depth,0),p[0].add(0,-depth,0),false,0,-1,0);
        for (int i=0; i<2; i++) {
            Vec3 a=p[i], b=p[3-i];
            face(pose,out,light,a,b,b.add(0,-depth,0),a.add(0,-depth,0),false,i==0?-1:1,0,0);
        }
    }

    private static void face(PoseStack.Pose pose, VertexConsumer out, int light,
                             Vec3 a, Vec3 b, Vec3 c, Vec3 d, boolean tread, float nx, float ny, float nz) {
        vertex(pose,out,light,a,0,0,tread,nx,ny,nz);
        vertex(pose,out,light,b,1,0,tread,nx,ny,nz);
        vertex(pose,out,light,c,1,.875f,tread,nx,ny,nz);
        vertex(pose,out,light,d,0,.875f,tread,nx,ny,nz);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer out, int light, Vec3 p, float u, float v,
                               boolean tread, float nx, float ny, float nz) {
        out.addVertex(pose,(float)p.x,(float)p.y,(float)p.z).setColor(-1)
                .setUv(tread ? u : .50f,tread ? v : .97f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,nx,ny,nz);
    }

    private GangwayRenderer() {}
}
