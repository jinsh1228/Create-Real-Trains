package net.createtraincontrol.power;

import java.util.*;
import net.createtraincontrol.power.LineGrid.Contact;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Stagger and messenger sag follow the saved span graph, independently of client view distance. */
final class CatenaryShape {
    private static final Vec3 UP = new Vec3(0,1,0);
    private static final double STAGGER = .20;
    private CatenaryShape() {}

    private static Vec3 center(Contact c) {
        return c.point.add(0,c.height-.125,0);
    }

    private static boolean anchor(Contact c) {
        return c.support || c.links.size()!=2;
    }

    static void bake(Map<BlockPos,Contact> wires) {
        var anchors = new ArrayList<Contact>();
        for (Contact c : wires.values()) {
            c.wire=center(c);
            c.lift=119;
            c.dropper=false;
            if (anchor(c)) anchors.add(c);
        }
        anchors.sort(Comparator.comparing(n -> n.pos));
        Set<Contact> assigned = new HashSet<>();
        Set<Contact> done = new HashSet<>();
        var queue = new ArrayDeque<Contact>();
        for (Contact root : anchors) {
            if (done.contains(root)) continue;
            queue.add(root);
            while (!queue.isEmpty()) {
                Contact first=queue.removeFirst();
                if (!done.add(first)) continue;
                for (BlockPos link:first.links) {
                    Contact next=wires.get(link);
                    var chain = new ArrayList<Contact>();
                    chain.add(first);
                    Contact prev=first;
                    while (next!=null && !anchor(next) && chain.size()<=1024) {
                        chain.add(next);
                        var it=next.links.iterator();
                        BlockPos other=it.next();
                        if (other.equals(prev.pos)) other=it.next();
                        prev=next;
                        next=wires.get(other);
                    }
                    if (next==null || !anchor(next) || done.contains(next)) continue;
                    chain.add(next);
                    fit(chain,assigned);
                    queue.add(next);
                }
            }
        }
    }

    private static void fit(List<Contact> chain, Set<Contact> assigned) {
        Contact a=chain.getFirst(), b=chain.getLast();
        var dir=center(b).subtract(center(a)).cross(UP).normalize();
        // Keep the same anchor when a span joins an already installed run.
        if (assigned.add(a) && a.support && a.links.size()<=2) a.wire=center(a).add(dir.scale(STAGGER));
        double sign=a.wire.subtract(center(a)).dot(dir)>0 ? -1 : 1;
        if (assigned.add(b) && b.support && b.links.size()<=2) b.wire=center(b).add(dir.scale(sign*STAGGER));
        double length=0;
        for (int i=1;i<chain.size();i++) length+=center(chain.get(i)).distanceTo(center(chain.get(i-1)));
        if (length<.001) return;
        double d=0;
        int intervals=Math.max(1,(int)Math.round(length/4));
        int last=0;
        for (int i=1;i<chain.size()-1;i++) {
            Contact p=chain.get(i);
            Vec3 before=center(chain.get(i-1)), after=center(chain.get(i+1));
            d+=center(p).distanceTo(before);
            double t=d/length;
            Vec3 chord=a.wire.lerp(b.wire,t);
            Vec3 local=after.subtract(before).cross(UP).normalize();
            double lateral=Math.clamp(chord.subtract(center(p)).dot(local),-STAGGER,STAGGER);
            p.wire=center(p).add(local.scale(lateral));
            // 1.19 m at supports; up to 46 cm sag in the middle of a 24 m span.
            double sag=Math.min(.46,.46*length*length/(24*24));
            p.lift=119-(int)Math.round(400*sag*t*(1-t));
            int step=(int)Math.floor(t*intervals+.5/length*intervals);
            p.dropper=step>last && step<intervals;
            last=step;
        }
    }
}
