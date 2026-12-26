package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.createrealtrain.CatenaryContact;
import net.createrealtrain.E5;
import net.createrealtrain.Shinkansen;
import net.createrealtrain.E5Coupling;
import net.createrealtrain.E235Layout;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.HashMap;
import org.joml.Vector3f;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

/** Local coordinates in the E5.mesh car frame. The stack already has COMPACT_SCALE. */
final class E5Renderer {
    private E5Renderer() {}

    // Create's dimensional carriages keep weak references beyond untracking.
    // Do not use one as a reference after removal or while its first yaw
    // interpolates from the spawn angle by a quarter turn or more.
    static boolean aligned(CarriageContraptionEntity car) {
        return car != null && !car.isRemoved() && !car.firstPositionUpdate && car.validForRender
                && car.getContraption() != null && (car.tickCount > 5 || trainAxis(car,0).dot(trainAxis(car,1)) > .8);
    }

    record Alignment(Vec3 shift, float yaw) {
        static final Alignment NONE = new Alignment(Vec3.ZERO, 0);
    }

    static Vec3 displayOffset(CarriageContraptionEntity car, float tick) {
        return alignment(car,tick).shift();
    }

    /** Create interpolates newly tracked carriages separately. On a straight at 300 km/h,
     * even one update of skew opens a four-block hole. Keep the oldest tracked unit
     * (or the rider's own car) as a common visual origin, without moving entities.
     * Curves, transitions and separate dimensions retain native bogey geometry. */
    static Alignment alignment(CarriageContraptionEntity car, float tick) {
        var member = car.getCarriage();
        if (member == null || member.train == null) return Alignment.NONE;
        var vehicles = member.train.carriages;
        var player = net.minecraft.client.Minecraft.getInstance().player;
        var rider = player == null ? null : player.getVehicle();
        if (rider == car) return Alignment.NONE;
        CarriageContraptionEntity reference = null;
        int refIndex = -1;
        for (int i = 0; i < vehicles.size(); i++) {
            var candidate = vehicles.get(i).anyAvailableEntity();
            if (!aligned(candidate) || candidate.level() != car.level()) continue;
            if (reference == null || candidate.tickCount > reference.tickCount || candidate == rider) {
                reference = candidate;
                refIndex = i;
                if (candidate == rider) break;
            }
        }
        if (reference == null || reference == car) return Alignment.NONE;
        int index = vehicles.indexOf(member);
        if (index < 0) return Alignment.NONE;
        var axis = trainAxis(reference, tick);
        var facing = trainAxis(car, tick);
        var origin = reference.toGlobalVector(E235Layout.center(reference.getContraption()), tick);
        var actual = car.toGlobalVector(E235Layout.center(car.getContraption()), tick);
        boolean jSeries = Shinkansen.n700(Shinkansen.number(member));
        int unit = jSeries ? E5Coupling.J_UNIT : 10;
        int gap = jSeries ? E5Coupling.J_PITCH : E5Coupling.PITCH;
        double spacing = E5.PITCH * (index - refIndex)
                + (gap - E5.PITCH) * (index / unit - refIndex / unit);
        var correction = origin.add(axis.scale(spacing)).subtract(actual);
        // At the tracking boundary an old yaw can persist even after the
        // entity is valid. Check the leading pivot, not the centre, during a
        // yaw reset. Only correct a gross reset on a level straight with a
        // collinear pivot and a second, independently aligned neighbour.
        if (axis.dot(facing) < .999995) {
            if (car.tickCount > 80 || axis.dot(facing) > .75 || Math.abs(axis.y) > .0001
                    || Math.abs(facing.y) > .0001 || correction.lengthSqr() > 88*88) return Alignment.NONE;
            var pivot = correction.add(facing.subtract(axis).scale(.5 * E5.BOGEY_SPACING));
            if (pivot.subtract(axis.scale(axis.dot(pivot))).lengthSqr() > .04) return Alignment.NONE;
            for (int j : new int[]{index-1, index+1}) {
                if (j < 0 || j >= vehicles.size() || j == refIndex) continue;
                var witness = vehicles.get(j).anyAvailableEntity();
                if (!aligned(witness) || car.level() != witness.level() || axis.dot(trainAxis(witness,tick)) < .999995) continue;
                var at = witness.toGlobalVector(E235Layout.center(witness.getContraption()),tick).subtract(origin);
                if (at.subtract(axis.scale(axis.dot(at))).lengthSqr() > .04) continue;
                return new Alignment(correction,(float)(Math.atan2(axis.x,axis.z) - Math.atan2(facing.x,facing.z)));
            }
            return Alignment.NONE;
        }
        double along = axis.dot(correction);
        // A newly visible car can be nearly eight ticks late. Reject teleports
        // beyond one second of movement at the operating speed limit.
        if (Math.abs(along) > E5.MAX_KMH / 3.6 || Math.abs(along) < .002
                || correction.subtract(axis.scale(along)).lengthSqr() > .04) return Alignment.NONE;
        return new Alignment(axis.scale(along),0);
    }

    private static Vec3 trainAxis(CarriageContraptionEntity car, float tick) {
        return car.applyRotation(new Vec3(0, 0, E235Layout.isReversed(car.getContraption()) ? -1 : 1), tick);
    }

    /** Weld only coincident paint vertices when uploading. Adhesive labels and seals stay crisp. */
    static Vector3f[] smoothNormals(float[] v, float[] normals) {
        var byPosition = new HashMap<Long,Vector3f>();
        var result = new Vector3f[v.length/5];
        for (int i=0; i<result.length; i++) {
            int p = i*5, n = i/4*3;
            long key = (Math.round(v[p]*1000)&65535L) | ((Math.round(v[p+1]*1000)&65535L)<<16)
                | ((Math.round(v[p+2]*1000)&65535L)<<32);
            var normal = byPosition.computeIfAbsent(key,unused -> new Vector3f());
            result[i] = normal.add(normals[n],normals[n+1],normals[n+2]);
        }
        for (var normal : byPosition.values()) {
            if (normal.lengthSquared() < 1e-6) normal.set(0,1,0);
            else normal.normalize();
        }
        return result;
    }

    private static final RenderType POWDER = RenderType.entityTranslucent(
            ResourceLocation.withDefaultNamespace("textures/block/snow.png"));

    /** Depth-tested approximation when a shader pack owns the opaque vertex pass. */
    static void snowFallback(PoseStack.Pose pose, MultiBufferSource buffers, int light,
                             CarMesh.Batch batch, float[] snow) {
        if (snow[0]+snow[1]+snow[2]+snow[3]+snow[4] <= .001f) return;
        float[] v = batch.vertices(), normals = batch.normals();
        var out = buffers.getBuffer(POWDER);
        for (int i=0,n=0; i<v.length; i+=20,n+=3) {
            float nx=normals[n], ny=normals[n+1], nz=normals[n+2];
            if (batch.layer()==0 && ny>.4) continue;
            float y=v[i+1], z=v[i+2];
            float t=Math.clamp((z+16)/8,0f,4f);
            int index=Math.min(3,(int)t);
            float level=snow[index]+(snow[index+1]-snow[index])*(t-index);
            float exposure=y<1.95 ? 1-y*.29f : z < -12 ? Math.max(-nz,ny) : y>5.4 ? ny : 0;
            int alpha=(int)Math.clamp(225*level*exposure,0,240);
            if (alpha<3) continue;
            for (int k=0;k<4;k++) {
                int p=i+k*5;
                out.addVertex(pose,v[p]+nx*.004f,v[p+1]+ny*.004f,v[p+2]+nz*.004f)
                    .setColor(225,236,247,alpha).setUv(k==0||k==3 ? 0 : 1,k<2 ? 0 : 1)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,nx,ny,nz);
            }
        }
    }

    // The J-series has two removable fairings. The shorter end cap comes off
    // first, followed by the collar. The manual steps are compressed for play.
    static boolean stowed(String name, float t) {
        return switch (name) {
            case "n700s_cap" -> t >= .31f;
            case "n700s_collar" -> t >= .65f;
            case "n700s_coupler", "n700s_recess" -> t <= 0;
            default -> false;
        };
    }

    private static float progress(float t, float from, float to) {
        float f = Math.clamp((t-from)/(to-from),0f,1f);
        return f*f*(3-2*f);
    }

    static void stripFairing(PoseStack pose, boolean cap, float t) {
        float f = cap ? progress(t,.02f,.31f) : progress(t,.34f,.65f);
        pose.translate(0,-.12*f*f,-(cap ? .64 : .86)*f);
    }

    /** Face the adjacent socket instead of leaving two parallel heads on a curve. */
    static void coupler(CarriageContraptionEntity entity, PoseStack pose, float tick, Vec3 shift, boolean j, float cover) {
        var member = entity.getCarriage();
        if (!E5Coupling.linked(member)) {
            if (j) pose.translate(0,0,-E5Coupling.J_THROW*progress(cover,.66f,1));
            return;
        }
        var consist = member.train.carriages;
        int index = consist.indexOf(member) + (Shinkansen.last(Shinkansen.number(member)) ? 1 : -1);
        var other = consist.get(index).anyAvailableEntity();
        double pivotY = j ? 1.81 : 1.795, pivotZ = j ? -24.10 : -23.43;
        double extension = j ? E5Coupling.J_THROW : .99;
        if (other != null && entity.level() == other.level() && other.getContraption() != null) {
            var socket = E235Layout.point(other.getContraption(),0,pivotY,pivotZ);
            var mate = entity.toLocalVector(other.toGlobalVector(socket,tick).add(displayOffset(other,tick)).subtract(shift),tick)
                .subtract(E235Layout.point(entity.getContraption(),0,pivotY,pivotZ))
                .scale(1/E235Layout.COMPACT_SCALE);
            if (mate.lengthSqr() < 144 && mate.z < -.01) {
                extension = mate.length()*.5 - (j ? .88 : .78);
                pose.translate(0,pivotY,pivotZ);
                pose.mulPose(Axis.YP.rotation((float)Math.atan2(-mate.x,-mate.z)));
                pose.mulPose(Axis.XP.rotation((float)Math.atan2(mate.y,mate.horizontalDistance())));
                pose.translate(0,-pivotY,-pivotZ);
            }
        }
        pose.translate(0,0,-extension);
    }


    static void door(PoseStack pose, int number, CarMesh.Batch batch, float t) {
        int id = batch.door();
        if (id < 8) {
            // Unseat the pressure seal and run the single leaf into the pocket between the skins.
            double lift = Math.min(1, t * 8);
            double travel = 2 * Shinkansen.doorHalf(number) * t;
            pose.translate((id < 4 ? 1 : -1) * .012 * lift, 0, batch.firstLeaf() ? -travel : travel);
        } else if (id < 10) {
            int side = id == 8 ? -1 : 1;
            double hinge = Shinkansen.crew(number) + .55;
            pose.translate(side * 2.93, 0, hinge);
            pose.mulPose(Axis.YP.rotationDegrees(side * 90 * t));
            pose.translate(-side * 2.93, 0, -hinge);
        } else if (id >= 13) {
            // Retract into the wider pocket, away from the staggered aisle.
            pose.translate(-1.535 * t, 0, 0);
        } else if (id == 12) {
            int side = batch.firstLeaf() ? -1 : 1;
            // The centre edges swing out and back. Guide rails tuck the outer
            // edges under the fairing instead of forming two projecting wings.
            pose.translate(0, 1.909, -22.08);
            // Hold the projected width of each half inside the fixed oval at
            // every angle. Its forward radius is 1.17 and half-width is 2.058.
            double a = Math.toRadians(55.5*t);
            double span = 1.35*Math.sin(a) + Math.hypot(2.058*Math.cos(a),1.17*Math.sin(a));
            pose.scale((float)((2.058-.076*t)/span),1-.06f*t,1);
            pose.mulPose(Axis.YP.rotation((float)(-side*a)));
            pose.translate(0,-1.909,22.08);
        } else {
            pose.translate(1.54 * t, 0, 0);
        }
    }

    static void handle(PoseStack pose, float angle, boolean brake, boolean j) {
        double y = j ? 3.51 : 3.429, z = j ? -16.22 : -8.20;
        pose.translate(0, y, z);
        pose.mulPose(Axis.XP.rotationDegrees(brake ? Math.min(0, angle) : Math.max(0, angle)));
        pose.translate(0, -y, -z);
    }

    static void truck(PoseStack pose, CarMesh.Batch batch, float yaw, float pitch, float roll) {
        double z = batch.bogie() == 0 ? -15.4 : 15.4;
        pose.translate(0, .744, z);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.translate(0, -.744, -z);
        if (batch.wheel() < 0) return;
        double axle = z + ((batch.wheel() & 1) == 0 ? -2.205 : 2.205);
        pose.translate(0, .744, axle);
        pose.mulPose(Axis.XP.rotationDegrees(roll));
        pose.translate(0, -.744, -axle);
    }

    /** Articulated single-arm collector with a segmented head and turned-down end horns. */
    static void collector(PoseStack stack, MultiBufferSource buffers, int light, double height) {
        var pose = stack.last();
        var out = buffers.getBuffer(PantographRenderer.METAL);
        final int charcoal = 0xff343c40, metal = 0xffa3afaf, dark = 0xff586668, carbon = 0xff22282a;
        double head = CatenaryContact.HEAD;
        var base = new Vec3(0, 6.67, head-.62);
        var wrist = new Vec3(0, height-.125, head);
        var knee = CatenaryContact.elbow(base, wrist);
        PantographRenderer.rod(pose,out,light,base,knee,.097,dark);
        PantographRenderer.rod(pose,out,light,knee,wrist,.059,metal);
        PantographRenderer.rod(pose,out,light,knee.add(-.15,0,0),knee.add(.15,0,0),.094,charcoal);
        PantographRenderer.rod(pose,out,light,base.add(-.46,0,0),base.add(.46,0,0),.072,charcoal);
        var pin = knee.add(.105,-.083,-.07);
        PantographRenderer.rod(pose,out,light,base.add(.105,-.08,-.07),pin,.019,metal);
        PantographRenderer.rod(pose,out,light,pin,wrist.add(.105,-.083,-.07),.018,dark);
        PantographRenderer.rod(pose,out,light,wrist.add(.105,-.083,-.07),wrist,.025,charcoal);
        PantographRenderer.rod(pose,out,light,wrist.add(-.41,0,0),wrist.add(.41,0,0),.037,dark);
        for (int side = -1; side <= 1; side += 2) {
            double z = head + side * CatenaryContact.STRIP;
            var support = wrist.add(side*.353,0,0);
            PantographRenderer.rod(pose,out,light,support.add(0,.067,-.134),support,.028,dark);
            PantographRenderer.rod(pose,out,light,support.add(0,.067,.134),support,.028,dark);
            PantographRenderer.rod(pose,out,light,new Vec3(-.857,height-.058,z),
                    new Vec3(.857,height-.058,z),.035,metal);
            for (int i=0; i<14; i++) {
                double x = (i-7)*.12;
                PantographRenderer.rod(pose,out,light,new Vec3(x,height-.019,z),
                        new Vec3(x+.118,height-.019,z),.019,(i&1)==0 ? carbon : charcoal);
            }
            for (int tip=-1; tip<=1; tip+=2) {
                var joint = new Vec3(tip*.968,height-.086,z);
                var bend = new Vec3(tip*1.085,height-.174,z);
                PantographRenderer.rod(pose,out,light,new Vec3(tip*.84,height-.04,z),joint,.029,dark);
                PantographRenderer.rod(pose,out,light,joint,bend,.024,dark);
                PantographRenderer.rod(pose,out,light,bend,bend.add(tip*.057,-.119,0),.019,charcoal);
            }
        }
    }
}
