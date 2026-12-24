package net.createrealtrain.client;

import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Short-lived client debris. A swept ray also catches a thin wall when a chip travels over a block per tick. */
final class ImpactPiece {
    final ImpactMesh.Chunk chunk;
    final ResourceLocation skin;
    final int tint;
    final float radius;
    final boolean droplet;
    final Vector3f axis;
    final int lifetime;
    Vec3 prev, pos, velocity, surface;
    int age;
    float angle, previousAngle, spin;
    boolean settled;

    ImpactPiece(ImpactMesh.Chunk chunk,ResourceLocation skin,int tint,Vec3 pos,Vec3 velocity,
                float radius,boolean droplet,Random r) {
        this.chunk=chunk;
        this.skin=skin;
        this.tint=tint;
        this.pos=prev=pos;
        this.velocity=velocity;
        this.radius=radius;
        this.droplet=droplet;
        axis=new Vector3f(r.nextFloat()-.5f,r.nextFloat()-.5f,r.nextFloat()-.5f);
        if (axis.lengthSquared()<1e-5) axis.set(1,0,0);
        axis.normalize();
        spin=(.17f+r.nextFloat()*.57f)*(float)Math.min(1.4,velocity.length()+.35);
        lifetime=ImpactPrint.LIFETIME;
    }

    boolean tick(Minecraft mc) {
        if (++age>=lifetime) return true;
        if (age<=0) return false;
        prev=pos;
        previousAngle=angle;
        if (settled) return false;
        angle+=spin;
        velocity=velocity.scale(droplet?.926:.978).add(0,-.053,0);
        var end=pos.add(velocity);
        var probe=end.add(velocity.normalize().scale(radius));
        var hit=mc.level.clip(new ClipContext(pos,probe,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,mc.player));
        if (hit.getType()==HitResult.Type.MISS) {
            pos=end;
            if (pos.y<mc.level.getMinBuildHeight()-4) {
                if (chunk!=null) PieceBleed.forget(this);
                return true;
            }
            return false;
        }
        Vec3 n=Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        pos=hit.getLocation().add(n.scale(droplet?.004+radius*.065:radius+.002));
        if (droplet) {
            surface=n;
            settled=true;
            PieceBleed.spread(this);
            return false;
        }
        double incident=Math.min(0,n.dot(velocity));
        Vec3 slide=velocity.subtract(n.scale(incident));
        velocity=slide.scale(.64).subtract(n.scale(incident*.26));
        spin*=-.49f;
        settled=n.y>.5 && velocity.lengthSqr()<.006;
        return false;
    }

    Quaternionf rotation(float partial) {
        if (surface!=null) return new Quaternionf().rotationTo(0,1,0,(float)surface.x,(float)surface.y,(float)surface.z).rotateY(angle);
        if (droplet && velocity.lengthSqr()>1e-8)
            return new Quaternionf().rotationTo(0,1,0,(float)velocity.x,(float)velocity.y,(float)velocity.z);
        return new Quaternionf().rotationAxis(previousAngle+(angle-previousAngle)*partial,axis);
    }
}
