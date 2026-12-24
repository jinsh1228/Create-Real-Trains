package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Local wet film on the ground. Sample supporting surfaces once, not in the render loop. */
final class ImpactPuddle {
    private static final ArrayDeque<ImpactPuddle> active=new ArrayDeque<>();
    private static final int N=BloodFlow.SIZE;
    private static final int[] TINTS={0,0xff64060c,0xff8a0810,0xff73040c,0xff56030c,0xff42050c,0xffb52a2a};
    private final BloodFlow flow;
    private final BlockPos origin;
    private final double x,z;
    private final int[] spans=new int[BloodFlow.CELLS];
    private int age,used;

    private record Tile(VoxelShape floor,VoxelShape block,int axisX,int axisZ) {
        static Tile read(ClientLevel level,BlockPos p) {
            var state=level.getBlockState(p);
            int x=2,z=2;
            for (int i=-1;i<=1;i++) {
                if (level.getBlockState(p.offset(i,0,0)).getOptionalValue(TrackBlock.SHAPE).orElse(null)==TrackShape.ZO) x=i;
                if (level.getBlockState(p.offset(0,0,i)).getOptionalValue(TrackBlock.SHAPE).orElse(null)==TrackShape.XO) z=i;
            }
            return new Tile(level.getBlockState(p.below()).getCollisionShape(level,p.below()),
                state.getCollisionShape(level,p),x,z);
        }

        byte height(double u,double v) {
            double h=block.max(Direction.Axis.Y,v,u);
            if (h>.92) return 0;
            double d=Math.min(Math.abs(u-.5-axisX),Math.abs(v-.5-axisZ));
            if (d<1.37) {
                if (Math.abs(d-.966)<.122) return 34;
                return 14;
            }
            if (h>=0) return (byte)(1+Math.round(96*h));
            return (byte)(floor.max(Direction.Axis.Y,v,u)>.995?1:0);
        }
    }

    static void hit(ClientLevel level,Vec3 feet,Vec3 forward,float force,float litres,long seed,int delay) {
        var start=feet.add(0,.85,0);
        var ray=level.clip(new ClipContext(start,feet.add(0,-(litres>20?12:5),0),ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE,Minecraft.getInstance().player));
        if (ray.getType()==HitResult.Type.MISS || ray.getDirection()!=Direction.UP) return;
        var at=ray.getLocation().add(0,.008,0);
        if (active.size()>=64) active.removeFirst();
        active.add(new ImpactPuddle(level,at,forward,force,litres,seed,delay));
    }

    private ImpactPuddle(ClientLevel level,Vec3 at,Vec3 axis,float force,float litres,long seed,int delay) {
        age=-delay-3;
        origin=BlockPos.containing(at);
        flow=new BloodFlow(litres,seed);
        x=at.x-N*.5*flow.step;
        z=at.z-N*.5*flow.step;
        int w=2+(int)Math.ceil(N*flow.step);
        var tiles=new Tile[w*w];
        for (int j=0;j<N;j++) for (int i=0;i<N;i++) {
            double u=x+(i+.5)*flow.step,v=z+(j+.5)*flow.step;
            int bx=(int)Math.floor(u),bz=(int)Math.floor(v);
            int index=bx-(int)Math.floor(x)+w*(bz-(int)Math.floor(z));
            if (tiles[index]==null) tiles[index]=Tile.read(level,new BlockPos(bx,origin.getY(),bz));
            flow.surface[j*N+i]=tiles[index].height(u-bx,v-bz);
        }
        flow.splash(litres,(float)axis.x,(float)axis.z,force,seed);
    }

    static boolean empty() { return active.isEmpty(); }
    static void clear() { active.clear(); }

    static void tick() {
        if (active.isEmpty()) return;
        active.removeIf(p->{
            if (++p.age>=ImpactPrint.LIFETIME-3) return true;
            if (p.age>=0 && p.age<64) {
                p.flow.advance(p.age);
                p.rebuild();
            }
            return false;
        });
    }

    private int tint(int k) {
        return WetFilm.shade(flow,k,TINTS);
    }

    // Cache the colour at each sample only while it flows. Adjacent faces share the same colour.
    private void rebuild() {
        used=0;
        for (int i=0;i<spans.length;i++) {
            spans[i]=tint(i);
            if (spans[i]!=0) used=i+1;
        }
    }

    static void draw(ClientLevel level,Vec3 camera,PoseStack pose,VertexConsumer out) {
        for (var p:active) {
            if (p.used==0 || !p.origin.closerToCenterThan(camera,64)) continue;
            int light=LevelRenderer.getLightColor(level,p.origin);
            pose.pushPose();
            pose.translate(p.x-camera.x,p.origin.getY()-camera.y,p.z-camera.z);
            new WetFilm(p.flow,p.spans,pose.last(),out,light).draw(p.used);
            pose.popPose();
        }
    }
}
