package net.createrealtrain;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.Train;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import java.util.WeakHashMap;
import java.util.HashSet;
import java.util.Set;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Continuous clearance test in the car's bogie frame. The Create track collision check remains active. */
public final class E235Clearance {
    private static final double EPS=1e-7;
    private static final Vec3 UP=new Vec3(0,1,0);
    static final double DERAIL_KMH=20;
    private static final WeakHashMap<Train,Integer> STOPPED=new WeakHashMap<>();
    private static final Set<Train> CRASH=new HashSet<>();

    // Dimensions in source model units. The coupler and bridge project beyond the body,
    // but neither should turn the full car width into a 26-block-long cuboid.
    private record Part(double halfWidth,double low,double high,double halfLength) {}
    private static final Part[] PARTS={
        new Part(2.63,1.58,5.92,17.30),
        new Part(2.43,5.92,6.34,17.18),
        new Part(1.18,6.34,7,5.42),
        new Part(2.49,.46,1.58,17.23),
        new Part(1.45,0,.46,13.98),
        new Part(.95,.82,5.41,18.20)
    };
    private static final Part[] E5_PARTS = {
        new Part(3, 1.58, 5.8, 21.8), new Part(2.76, 5.8, 6.48, 21.8),
        new Part(2.91, .22, 1.58, 21.8), new Part(.92, .8, 5.4, 22.4)
    };
    private E235Clearance() {}

    record Frame(Vec3 center,Vec3 forward,Vec3 right,Vec3 up,double horizontal,double vertical, int stock) {
        static Frame at(Vec3 rail,Vec3 axis,double xz,double y) {
            Vec3 f=axis.normalize(),side=f.cross(UP).normalize();
            return new Frame(rail,f,side,side.cross(f),xz,y,0);
        }
        Frame stock(int number) {
            return number == 0 ? this : new Frame(center, forward, right, up, horizontal, vertical, number);
        }
        Part[] parts() {
            return stock == 0 ? PARTS : E5_PARTS;
        }
        Vec3[] axes() { return new Vec3[]{forward,right,up}; }
        double radius(Part p,Vec3 axis) {
            return horizontal*((p.halfLength + extension(p))*Math.abs(forward.dot(axis))+p.halfWidth*Math.abs(right.dot(axis)))
                + vertical*(p.high-p.low)*.5*Math.abs(up.dot(axis));
        }
        double extension(Part p) {
            return Shinkansen.cab(stock) && p == E5_PARTS[0] ? (Shinkansen.n700(stock) ? 2.07 : 1.4) : 0;
        }
        Vec3 middle(Part p) {
            var middle = center.add(up.scale((p.high+p.low)*vertical*.5));
            return extension(p) == 0 ? middle : middle.add(forward.scale((Shinkansen.last(stock) ? -1 : 1) * extension(p) * horizontal));
        }
    }

    static Frame at(Carriage car, ResourceKey<Level> dimension) {
        var dim=car.getDimensionalIfPresent(dimension);
        if (dim==null || dim.positionAnchor==null) return null;
        var a=dim.rotationAnchors.getFirst();
        var b=dim.rotationAnchors.getSecond();
        if (a==null || b==null || a.subtract(b).horizontalDistanceSqr()<EPS) return null;
        var entity=dim.entity.get();
        var body=entity==null ? null : entity.getContraption();
        double xz=body==null ? E235Layout.COMPACT_SCALE : E235Layout.horizontalScale(body);
        double y=body==null ? E235Layout.COMPACT_SCALE : E235Layout.heightScale(body);
        return Frame.at(a.lerp(b,.5).add(0,E235Layout.RAIL_HEAD-1,0),a.subtract(b),xz,y).stock(Shinkansen.number(car));
    }

    /** Separating axis intervals must coincide at a common instant, including on grades.
     * For a vehicle already in contact allow backing away, even if the saves overlap slightly. */
    static boolean conflicts(Frame a, Frame b, double distance) {
        if (a==null || b==null) return false;
        return intersects(a,b,a.forward.scale(distance));
    }

    private static boolean intersects(Frame a,Frame b,Vec3 motion) {
        double bound=(a.stock != 0 || b.stock != 0 ? 26 : 19)*(a.horizontal+b.horizontal)+motion.length()+1;
        if (a.center.distanceToSqr(b.center)>bound*bound) return false;
        var aa=a.axes();
        var bb=b.axes();
        Vec3[] axes=new Vec3[15];
        int count=0;
        for (var axis:aa) axes[count++]=axis;
        for (var axis:bb) axes[count++]=axis;
        for (var x:aa) for (var y:bb) {
            var axis=x.cross(y);
            if (axis.lengthSqr()>EPS) axes[count++]=axis.normalize();
        }
        for (var p:a.parts()) for (var q:b.parts()) {
            Vec3 relative=b.middle(q).subtract(a.middle(p));
            double enter=Double.NEGATIVE_INFINITY,exit=Double.POSITIVE_INFINITY;
            for (int i=0;i<count;i++) {
                Vec3 axis=axes[i];
                double gap=relative.dot(axis),rate=motion.dot(axis);
                double radius=a.radius(p,axis)+b.radius(q,axis)-EPS;
                if (Math.abs(rate)<EPS) {
                    if (Math.abs(gap)>=radius) {exit=-1;break;}
                } else {
                    double t0=(gap-radius)/rate, t1=(gap+radius)/rate;
                    enter=Math.max(enter,Math.min(t0,t1));
                    exit=Math.min(exit,Math.max(t0,t1));
                    if (exit<=0 || enter>1 || enter>=exit) break;
                }
            }
            if (exit>0 && enter<=1 && enter<exit && (motion.lengthSqr()<EPS*EPS || enter>=0 || -enter<exit)) return true;
        }
        return false;
    }

    // Both axes point toward carriage zero, even for a reversed cab. Do not
    // charge the sum of the two speedometers for a slow rear-end impact.
    static double impact(Frame a,Frame b,double speed,double otherSpeed) {
        Vec3 relative=a.forward.scale(speed).subtract(b.forward.scale(otherSpeed));
        return relative.lengthSqr()>EPS*EPS && intersects(a,b,relative) ? relative.length()*72 : 0;
    }

    public static void guard(Train train, Level level) {
        if (!(level instanceof ServerLevel world) || train.derailed || !E235Formation.isStock(train)) return;
        int tick=world.getServer().getTickCount();
        if (tick<STOPPED.getOrDefault(train,-1)) {
            train.speed=train.targetSpeed=0;
            return;
        }
        if (Math.abs(train.speed)<EPS) return;
        if (Create.RAILWAYS.trains.size()>1 && trains(train,world,tick)) return;
        TrainImpact.sweep(train,world);
    }

    private static boolean trains(Train train,ServerLevel world,int tick) {
        for (var other:Create.RAILWAYS.trains.values()) {
            if (other==train || !E235Formation.isStock(other)) continue;
            for (var car:train.carriages) for (var dim:car.getPresentDimensions()) {
                var frame=at(car,dim);
                if (frame==null) continue;
                for (var obstacle:other.carriages) {
                    var present=obstacle.getDimensionalIfPresent(dim);
                    if (present==null || present.positionAnchor==null ||
                        present.positionAnchor.distanceToSqr(frame.center)>Math.pow(55+Math.abs(train.speed),2)) continue;
                    var second=at(obstacle,dim);
                    if (second==null) continue;
                    double kmh=impact(frame,second,train.speed,other.speed);
                    if (kmh==0) continue;
                    boolean severe=kmh>=DERAIL_KMH;
                    stop(train,tick,severe);
                    stop(other,tick,severe);
                    var at=world.getServer().getLevel(dim);
                    if (at!=null) {
                        double z=Math.clamp(second.center.subtract(frame.center).dot(frame.forward),
                            -18.2*frame.horizontal,18.2*frame.horizontal);
                        Vec3 p=frame.center.add(frame.forward.scale(z)).add(0,1.2,0);
                        at.playSound(null,p.x,p.y,p.z,SoundEvents.ANVIL_LAND,SoundSource.BLOCKS,severe?3:1.2f,severe?.55f:.93f);
                        if (frame.stock == 0 && second.stock == 0) at.sendParticles(ParticleTypes.ELECTRIC_SPARK,p.x,p.y,p.z,severe?55:9,.65,.4,.65,.22);
                        if (severe) {
                            at.playSound(null,p.x,p.y,p.z,SoundEvents.GENERIC_EXPLODE.value(),SoundSource.BLOCKS,3,.72f);
                            if (frame.stock == 0 && second.stock == 0) at.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,p.x,p.y,p.z,15,1,.35,1,.04);
                        }
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private static void stop(Train train,int tick,boolean severe) {
        if (train.derailed) return;
        train.speed=train.targetSpeed=0;
        if (train.runtime.getSchedule()!=null) train.runtime.paused=true;
        train.navigation.cancelNavigation();
        STOPPED.put(train,tick+20);
        if (severe) CRASH.add(train);
        Create.RAILWAYS.markTracksDirty();
    }

    // Create still needs the track graph while advancing the remaining bogeys.
    // Detach only after both trains have finished their ticks.
    public static void finish(ServerTickEvent.Post event) {
        if (CRASH.isEmpty()) return;
        for (var train:CRASH) if (Create.RAILWAYS.trains.get(train.id)==train && !train.derailed) {
            train.crash();
            train.speed=train.targetSpeed=0;
        }
        CRASH.clear();
        Create.RAILWAYS.markTracksDirty();
    }
}
