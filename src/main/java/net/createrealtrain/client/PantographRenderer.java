package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.createrealtrain.CatenaryContact;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public final class PantographRenderer {
    private static final RenderType METAL = RenderType.entityCutoutNoCull(ResourceLocation.fromNamespaceAndPath(
        "create_real_trains", "textures/block/platform_face.png"));

    private PantographRenderer() {}

    static void draw(PoseStack pose, MultiBufferSource buffers, int light, double height) {
        var out = buffers.getBuffer(METAL);
        var transform = pose.last();
        double fold = Math.clamp((height-6.98)/2.0,0,1);
        double kneeHeight = 6.80+(height-6.98)*.52;
        double kneeZ = 13.14-fold*.54;
        for (int side : new int[]{-1,1}) {
            Vec3 foot = new Vec3(side*.42,6.62,10.38);
            Vec3 knee = new Vec3(side*.29,kneeHeight,kneeZ);
            Vec3 top = new Vec3(side*.21,height-.073,11.0);
            rod(transform,out,light,foot,knee,.045,0xff646e70);
            rod(transform,out,light,knee,top,.045,0xff646e70);
            rod(transform,out,light,foot.add(0,-.025,.40),knee.add(0,-.095,.16),.028,0xff454e52);
            rod(transform,out,light,knee.add(0,-.095,.16),top.add(0,-.045,.16),.028,0xff454e52);
        }
        for (double z : new double[]{10.87,11.13}) {
            rod(transform,out,light,new Vec3(-.86,height-.018,z),new Vec3(.86,height-.018,z),.019,0xff252a2b);
            for (int side : new int[]{-1,1})
                rod(transform,out,light,new Vec3(side*.86,height-.018,z),new Vec3(side*1.13,height-.11,z),.018,0xff333a3c);
        }
    }

    /** Leave the strip and insulator sizes unchanged even at extreme wire heights. */
    static void drawPS33(PoseStack stack, MultiBufferSource buffers, int light, double height) {
        var pose=stack.last();
        var out=buffers.getBuffer(METAL);
        final int graphite=0xff272e32, frame=0xff586265, alloy=0xff889293, bearing=0xff384247;
        var base=new Vec3(0,6.67,10.38);
        var wrist=new Vec3(0,height-.125,11);
        var elbow=CatenaryContact.elbow(base,wrist);
        var shoulder=base.lerp(elbow,.31);
        rod(pose,out,light,base.add(-.44,0,0),base.add(.44,0,0),.052,bearing);
        rod(pose,out,light,base,elbow,.062,frame);
        rod(pose,out,light,elbow.add(-.18,0,0),elbow.add(.18,0,0),.076,bearing);
        rod(pose,out,light,wrist.add(-.33,0,0),wrist.add(.33,0,0),.028,alloy);
        // Parallel motion link keeps the contact head level through the entire stroke.
        var tie=elbow.add(.179,-.087,-.064);
        rod(pose,out,light,base.add(.179,-.087,-.064),tie,.018,alloy);
        rod(pose,out,light,tie,elbow.add(.155,0,0),.023,bearing);
        rod(pose,out,light,tie,wrist.add(.18,-.087,-.064),.014,frame);
        rod(pose,out,light,wrist.add(.18,-.087,-.064),wrist.add(.18,0,0),.021,frame);
        for (int side=-1;side<=1;side+=2) {
            var pin=elbow.add(side*.112,0,0);
            var fork=wrist.add(side*.222,0,0);
            rod(pose,out,light,pin,fork,.033,frame);
            rod(pose,out,light,pin,elbow.add(side*.198,0,0),.046,alloy);
            rod(pose,out,light,base.add(side*.309,0,0),shoulder,.032,frame);
            var braid=elbow.add(side*.166,-.001,.116);
            rod(pose,out,light,base.lerp(elbow,.926).add(side*.057,0,0),braid,.012,graphite);
            rod(pose,out,light,braid,pin.lerp(fork,.128),.012,graphite);
            rod(pose,out,light,fork,fork.add(side*.125,.066,0),.020,bearing);
            var seat=fork.add(side*.125,.066,0);
            rod(pose,out,light,seat.add(0,0,-.147),seat.add(0,0,.147),.021,alloy);
            double z=CatenaryContact.HEAD+side*CatenaryContact.STRIP;
            rod(pose,out,light,new Vec3(-.85,height-.046,z),new Vec3(.85,height-.046,z),.024,alloy);
            rod(pose,out,light,new Vec3(-.84,height-.018,z),new Vec3(.84,height-.018,z),.018,graphite);
            for (int end=-1;end<=1;end+=2) {
                var tip=new Vec3(end*.83,height-.034,z);
                var bend=new Vec3(end*1.012,height-.055,z);
                var horn=new Vec3(end*1.135,height-.135,z);
                rod(pose,out,light,tip,bend,.021,frame);
                rod(pose,out,light,bend,horn,.019,frame);
                rod(pose,out,light,horn,horn.add(end*.044,-.097,0),.016,alloy);
            }
        }
    }

    /** Player-built vehicle. The origin is the bottom centre of the mount, in blocks. */
    public static void mounted(PoseStack stack, MultiBufferSource buffers, int light, double h, int snow, int seed) {
        var pose=stack.last();
        var out=buffers.getBuffer(METAL);
        var base=new Vec3(0,.15,-.4);
        var wrist=new Vec3(0,h-.07,0);
        // The ordinary arm is a two-link closure. Only the shafts extend for high custom wires.
        double y=Math.clamp(h-.22,.18,2.24);
        double len2=.16+y*y, len=Math.sqrt(len2);
        double along=(len2+1.38*1.38-.98*.98)/(2*len);
        double offset=Math.sqrt(Math.max(0,1.38*1.38-along*along));
        var knee=base.add(0,(y*along-.4*offset)/len+(h-.22-y)*.54,(.4*along+y*offset)/len);
        int graphite=0xff252b30, steel=0xff616b70, silver=0xffafb7ba, dark=0xff414b50;
        rod(pose,out,light,base,knee,.047,steel);
        rod(pose,out,light,knee.add(-.145,0,0),knee.add(.145,0,0),.042,dark);
        rod(pose,out,light,wrist.add(-.34,0,0),wrist.add(.34,0,0),.022,silver);
        var offsetRod=new Vec3(.125,-.04,-.036);
        rod(pose,out,light,base.add(offsetRod),knee.add(offsetRod),.013,silver);
        rod(pose,out,light,knee.add(offsetRod),wrist.add(offsetRod),.013,dark);
        rod(pose,out,light,knee.add(offsetRod),knee.add(.125,0,0),.021,dark);
        rod(pose,out,light,wrist.add(offsetRod),wrist.add(.125,0,0),.017,dark);
        for (int side=-1;side<=1;side+=2) {
            var hinge=knee.add(side*.10,0,0);
            var fork=wrist.add(side*.24,0,0);
            rod(pose,out,light,hinge,fork,.024,steel);
            rod(pose,out,light,base.add(side*.235,0,0),base.lerp(knee,.43),.023,steel);
            rod(pose,out,light,wrist.add(side*.32,0,-.142),wrist.add(side*.32,0,.142),.021,silver);
            double z=side*.127;
            rod(pose,out,light,new Vec3(-.85,h-.044,z),new Vec3(.85,h-.044,z),.023,silver);
            rod(pose,out,light,new Vec3(-.84,h-.016,z),new Vec3(.84,h-.016,z),.016,graphite);
            for (int end=-1;end<=1;end+=2) {
                var endA=new Vec3(end*.83,h-.035,z);
                var endB=new Vec3(end*1.01,h-.055,z);
                var endC=new Vec3(end*1.135,h-.135,z);
                rod(pose,out,light,endA,endB,.019,steel);
                rod(pose,out,light,endB,endC,.017,steel);
                rod(pose,out,light,endC,endC.add(end*.044,-.097,0),.014,silver);
            }
        }
        if (snow>0) {
            stack.pushPose();
            stack.translate(0,h-8,-CatenaryContact.HEAD);
            CollectorSnow.draw(stack.last(),buffers,light,8,snow*0x1041041,false,seed);
            stack.popPose();
        }
    }

    private static void rod(PoseStack.Pose pose, VertexConsumer out, int light, Vec3 from, Vec3 to, double width, int color) {
        Vec3 axis = to.subtract(from).normalize();
        Vec3 right = axis.cross(Math.abs(axis.y)>.98 ? new Vec3(1,0,0) : new Vec3(0,1,0)).normalize().scale(width);
        Vec3 up = right.cross(axis).normalize().scale(width);
        Vec3 diagonal=right.add(up).scale(.707107), other=right.subtract(up).scale(.707107);
        Vec3[] offsets = {right,diagonal,up,other.scale(-1),right.scale(-1),diagonal.scale(-1),up.scale(-1),other};
        var transformed = new Vector3f();
        var position = new Vector3f();
        for (int i=0;i<8;i++) {
            Vec3 a=offsets[i], b=offsets[(i+1)%8];
            Vec3 normal=a.add(b).normalize();
            pose.transformNormal((float)normal.x,(float)normal.y,(float)normal.z,transformed);
            for (int corner=0;corner<4;corner++) {
                Vec3 base = corner==0 || corner==3 ? from : to;
                vertex(pose,out,light,color,base,corner<2?a:b,position,transformed);
            }
        }
        if (width<.027) return;
        for (int side=-1;side<=1;side+=2) {
            Vec3 center=side<0 ? from : to;
            pose.transformNormal((float)axis.x*side,(float)axis.y*side,(float)axis.z*side,transformed);
            for (int i=0;i<8;i+=2) {
                for (int k=0;k<3;k++) vertex(pose,out,light,color,center,offsets[(i+k)%8],position,transformed);
                vertex(pose,out,light,color,center,Vec3.ZERO,position,transformed);
            }
        }
    }

    private static void vertex(PoseStack.Pose pose,VertexConsumer out,int light,int color,Vec3 base,Vec3 offset,
                               Vector3f position,Vector3f normal) {
        pose.pose().transformPosition((float)(base.x+offset.x),(float)(base.y+offset.y),(float)(base.z+offset.z),position);
        out.addVertex(position.x,position.y,position.z,color,.5f,.5f,OverlayTexture.NO_OVERLAY,light,normal.x,normal.y,normal.z);
    }
}
