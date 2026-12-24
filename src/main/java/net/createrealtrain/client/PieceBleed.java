package net.createrealtrain.client;

import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Random;
import net.minecraft.world.phys.Vec3;

/** Finite secondary drops from the exposed ends of a rotating piece. Client tick only. */
final class PieceBleed {
    private static final IdentityHashMap<ImpactPiece,PieceBleed> sources=new IdentityHashMap<>();
    private static final IdentityHashMap<ImpactPiece,Integer> spreading=new IdentityHashMap<>();
    private final ImpactPiece piece;
    private final Random random;
    private final ImpactMesh.Face first,second;
    private int next,landed=-1,airborne,pools;

    private PieceBleed(ImpactPiece piece,ImpactMesh.Face first,ImpactMesh.Face second) {
        this.piece=piece;
        this.first=first;
        this.second=second;
        random=new Random(Float.floatToIntBits(piece.axis.x)*31L+Float.floatToIntBits(piece.axis.z));
        next=1+random.nextInt(3);
    }

    static void attach(ImpactPiece piece) {
        ImpactMesh.Face first=null,second=null;
        for (var face:piece.chunk.faces()) if (face.cut()) {
            if (first==null) first=face;
            else second=face;
        }
        if (first!=null) sources.put(piece,new PieceBleed(piece,first,second));
    }

    static void clear() { sources.clear(); spreading.clear(); }
    static void forget(ImpactPiece piece) { sources.remove(piece); spreading.remove(piece); }

    static void tick(ArrayDeque<ImpactPiece> active,int capacity,boolean decreased) {
        if (!spreading.isEmpty()) spreading.entrySet().removeIf(entry->{
            var p=entry.getKey();
            return p.age-entry.getValue()>=32 || p.age>=p.lifetime;
        });
        if (sources.isEmpty()) return;
        var it=sources.values().iterator();
        while (it.hasNext()) {
            var source=it.next();
            var p=source.piece;
            if (p.age<=0) continue;
            if (p.age>=p.lifetime || p.age>90 || active.size()>=capacity) { it.remove(); continue; }
            if (p.settled && source.landed<0) {
                source.landed=p.age;
                source.next=p.age;
            }
            if (p.age<source.next) continue;
            if (p.settled) {
                active.addLast(source.drop(true));
                source.next=p.age+5+source.random.nextInt(10)+source.pools*4;
                if (++source.pools>=(decreased?1:3)) it.remove();
            } else if (source.airborne<(decreased?2:5)) {
                active.addLast(source.drop(false));
                source.next=p.age+2+source.random.nextInt(4)+source.airborne++;
            }
        }
    }

    static void spread(ImpactPiece drop) {
        if (ImpactResidue.red(drop.tint)) spreading.put(drop,drop.age);
    }

    static float growth(ImpactPiece drop) {
        Integer start=spreading.get(drop);
        if (start==null) return 1;
        float t=Math.clamp((drop.age-start)/(6+260*drop.radius),0,1);
        return .31f+.69f*t*(2-t);
    }

    private ImpactPiece drop(boolean resting) {
        var rotation=piece.rotation(1);
        var face=first;
        if (second!=null && (resting
                ? rotation.transform(second.normal().toVector3f()).y < rotation.transform(first.normal().toVector3f()).y
                : random.nextBoolean())) face=second;
        var corners=face.corners();
        double u=.18+.64*random.nextDouble(),v=.18+.64*random.nextDouble();
        var local=corners[0].p().lerp(corners[1].p(),u).lerp(corners[3].p().lerp(corners[2].p(),u),v);
        var offset=new Vec3(rotation.transform(local.toVector3f()));
        var normal=new Vec3(rotation.transform(face.normal().toVector3f()));
        var origin=piece.pos.add(offset).add(normal.scale(.009));
        // A rotated corner can lie below the swept sphere. Start above the contact plane.
        if (resting && origin.y<piece.pos.y-piece.radius+.016)
            origin=new Vec3(origin.x,piece.pos.y-piece.radius+.016,origin.z);
        Vec3 velocity;
        if (resting) {
            velocity=new Vec3(.02*random.nextGaussian(),-.048,.02*random.nextGaussian());
        } else {
            var tangent=new Vec3(piece.axis).cross(offset).scale(piece.spin);
            velocity=piece.velocity.scale(.68+random.nextDouble()*.25).add(tangent)
                .add(normal.scale(.025+.10*random.nextDouble())).add(0,-.04,0);
        }
        float scale=Math.clamp(piece.radius*4,.55f,1.6f);
        float radius=resting ? (.052f+.026f*random.nextFloat())*scale/(1+.42f*pools)
                             : (.012f+.018f*random.nextFloat())*scale;
        var drop=new ImpactPiece(null,null,random.nextBoolean()?0xff72050d:0xff980b14,origin,velocity,
            radius,true,random);
        drop.age=piece.age;
        return drop;
    }
}
