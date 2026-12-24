package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Random;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Create's collision shape does not follow the two rail heads outside the track block. */
final class TrackStains {
    private static final ArrayDeque<TrackStains> trails=new ArrayDeque<>();
    private record Mark(float x,float z,float w,float h,boolean rail,int tint) {}
    private final ArrayList<Mark> marks=new ArrayList<>();
    private final BlockPos pos;
    private final TrackShape track;
    private final int start;
    private int age;

    private TrackStains(BlockPos pos,TrackShape track,int delay,int start) {
        this.pos=pos;
        this.track=track;
        this.start=start;
        this.age=-delay;
    }

    static void clear() { trails.clear(); }
    static void tick() {
        if (!trails.isEmpty()) trails.removeIf(t->++t.age>=ImpactPrint.LIFETIME);
    }
    static boolean empty() { return trails.isEmpty(); }

    static void hit(ClientLevel level,Vec3 point,Vec3 axis,float force,int delay,long seed) {
        boolean alongX=Math.abs(axis.x)>Math.abs(axis.z);
        var track=alongX?TrackShape.XO:TrackShape.ZO;
        var origin=BlockPos.containing(point);
        BlockPos center=null;
        double best=Double.MAX_VALUE;
        // Resolve the actual supporting line even for an off-centre impact.
        for (int y=0;y>=-3;y--) for (int s=-2;s<=2;s++) {
            var p=origin.offset(alongX?0:s,y,alongX?s:0);
            if (level.getBlockState(p).getOptionalValue(TrackBlock.SHAPE).orElse(null)!=track) continue;
            double d=point.distanceToSqr(Vec3.atBottomCenterOf(p));
            if (d<best) { best=d; center=p; }
        }
        if (center==null) return;
        double lateral=alongX?point.z-center.getZ()-.5:point.x-center.getX()-.5;
        int direction=(alongX?axis.x:axis.z)<0?-1:1;
        Random r=new Random(seed);
        int length=2+(int)(force*9);
        for (int i=-1;i<=length;i++) {
            int shift=i*direction;
            var p=center.offset(alongX?shift:0,0,alongX?0:shift);
            if (level.getBlockState(p).getOptionalValue(TrackBlock.SHAPE).orElse(null)!=track) {
                if (i>0) break;
                continue;
            }
            var section=new TrackStains(p,track,delay,Math.round(Math.max(i,0)/Math.max(.35f,force*1.5f)));
            float amount=i<0?.18f+r.nextFloat()*.45f:Math.min(1,(1f-i/(length+1f))*(.63f+r.nextFloat()*.63f));
            section.spray(r,amount,(float)Math.clamp(lateral,-1,1));
            if (trails.size()>=1024) trails.removeFirst();
            trails.add(section);
        }
    }

    private void spray(Random r,float amount,float offset) {
        for (int sign:new int[]{-1,1}) {
            if (r.nextFloat()>amount*1.35f+sign*offset*.26f) continue;
            float x=sign*.966f+(r.nextFloat()-.5f)*.116f;
            float w=.034f+(.066f+.042f*r.nextFloat())*amount;
            float h=.037f+(.21f+.237f*r.nextFloat())*amount;
            float z=(r.nextFloat()-.5f)*(1-2*h);
            marks.add(new Mark(x,z,w,h,true,r.nextBoolean()?0xff65060c:0xff850710));
            for (int i=r.nextInt(4);i>0;i--) {
                float spot=r.nextFloat()*.018f+.008f;
                marks.add(new Mark(sign*.966f+(r.nextFloat()-.5f)*.2f,(r.nextFloat()-.5f)*.83f,
                    spot,.016f+r.nextFloat()*.065f,true,0xff870811));
            }
        }
        // Clip pools to the individual sleeper tops, leaving the spaces between them open.
        for (int i=0;i<2+(int)(amount*10);i++) {
            float x=Math.clamp(offset*.61f+(r.nextFloat()-.5f)*2.4f,-1.17f,1.17f);
            float z=(r.nextBoolean()?.25f:-.25f);
            float w=.018f+r.nextFloat()*.18f*amount,h=.012f+r.nextFloat()*.104f*amount;
            marks.add(new Mark(x,z+(r.nextFloat()-.5f)*(.23f-2*h),w,h,false,
                r.nextBoolean()?0xff830b11:0xff50050a));
        }
    }

    static void draw(ClientLevel level,Vec3 camera,PoseStack pose,VertexConsumer out) {
        for (var t:trails) {
            if (t.age<t.start || !t.pos.closerToCenterThan(camera,58)
                    || level.getBlockState(t.pos).getOptionalValue(TrackBlock.SHAPE).orElse(null)!=t.track) continue;
            boolean rotate=t.track==TrackShape.XO;
            int light=LevelRenderer.getLightColor(level,t.pos);
            pose.pushPose();
            pose.translate(t.pos.getX()+.5-camera.x,t.pos.getY()-camera.y,t.pos.getZ()+.5-camera.z);
            float lift=rotate?.005f:.009f;
            for (Mark m:t.marks) {
                int seed=t.pos.hashCode()^Float.floatToIntBits(m.z)^Float.floatToIntBits(m.w);
                float wet=Math.clamp((t.age-t.start-WetMarks.noise(seed)*4)/(9+WetMarks.noise(seed+13)*24),0,1);
                if (wet==0) continue;
                float grow=.21f+.79f*wet*(2-wet);
                float y=(m.rail?.34375f:.13f)+lift;
                lift+=.00016f;
                WetMarks.patch(pose.last(),out,light,seed,rotate,m.rail,m.x,y,m.z,
                    m.w*grow,m.h*grow,m.tint,wet);
            }
            pose.popPose();
        }
    }
}
