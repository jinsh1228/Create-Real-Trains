package net.createrealtrain.client;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Random;
import net.minecraft.world.phys.Vec3;

/** Isolated secondary-drop tests. Requires the development Minecraft class path. */
public final class PieceBleedQa {
    public static void main(String[] args) {
        verify(true,false,16,8);
        verify(true,true,16,3);
        verify(true,false,2,1);
        verify(false,false,16,0);
    }

    static ImpactPiece sample(Vec3 center,boolean cut) {
        var vertices=new ImpactMesh.Vertex[4];
        for (int i=0;i<4;i++)
            vertices[i]=new ImpactMesh.Vertex(new Vec3(i<2?-.06:.06,.11,i==0 || i==3?-.06:.06),0,0);
        var face=new ImpactMesh.Face(vertices,new Vec3(0,1,0),cut);
        var part=new ImpactMesh.Chunk(Vec3.ZERO,.14,List.of(face));
        var p=new ImpactPiece(part,null,0xff850808,center,new Vec3(.3,.15,.1),.14f,false,new Random(12));
        p.axis.set(0,0,1);
        p.angle=(float)Math.PI*.5f;
        return p;
    }

    private static void verify(boolean cut,boolean decreased,int capacity,int expected) {
        PieceBleed.clear();
        var active=new ArrayDeque<ImpactPiece>();
        var p=sample(new Vec3(1,2,3),cut);
        active.add(p);
        PieceBleed.attach(p);
        int air=0,ground=0;
        for (int tick=-5;tick<=ImpactPrint.LIFETIME;tick++) {
            p.age=tick;
            p.settled=tick>=35;
            int before=active.size();
            PieceBleed.tick(active,capacity,decreased);
            if (active.size()==before) continue;
            var child=active.getLast();
            if (tick<=0 || !child.droplet || child.chunk!=null || child.age!=tick || child.lifetime!=p.lifetime)
                throw new AssertionError("Drop lifetime");
            if (Math.abs(child.pos.x-(p.pos.x-.119))>1e-5 || Math.abs(child.pos.z-p.pos.z)>.06)
                throw new AssertionError("Drop off rotated face");
            if (p.settled) {
                if (child.velocity.y>=0) throw new AssertionError("Resting drop launched upward");
                ground++;
            } else air++;
        }
        if (air+ground!=expected || expected>1 && (air==0 || ground==0)) throw new AssertionError("Emission count");
        if (expected>1) {
            var child=active.getLast();
            PieceBleed.spread(child);
            if (PieceBleed.growth(child)>.4f) throw new AssertionError("Instant pool");
            child.age+=32;
            PieceBleed.tick(active,capacity,decreased);
            if (PieceBleed.growth(child)!=1) throw new AssertionError("Incomplete pool");
        }
        PieceBleed.clear();
        System.out.printf("cut=%b reduced=%b cap=%d air=%d ground=%d%n",cut,decreased,capacity,air,ground);
    }
}
