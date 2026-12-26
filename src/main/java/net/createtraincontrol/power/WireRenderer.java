package net.createtraincontrol.power;

import java.util.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import org.joml.Matrix4f;
import net.createrealtrain.client.IrisShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** A span mesh is built once per local snapshot, in double precision up to the final camera subtraction. */
@EventBusSubscriber(modid="create_real_trains",value=Dist.CLIENT)
public final class WireRenderer {
    private static final int STEEL=0xff82888b, SHADE=0xff555961, CERAMIC=0xffe1e4d6;
    private static final int CONTACT=0xff44392f, MESSENGER=0xff292b2b;
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final List<Bar> bars=new ArrayList<>();
    private static WireView view;
    private static final Map<Long,List<WireView.Span>> strips=new HashMap<>();

    private static int tile(double x) { return net.minecraft.util.Mth.floor(x)>>3; }

    private static List<WireView.Span> near(Vec3 p) {
        return strips.getOrDefault(net.minecraft.world.level.ChunkPos.asLong(tile(p.x),tile(p.z)),List.of());
    }

    static Vec3 contact(Vec3 base,Vec3 up,Vec3 forward) {
        var level=Minecraft.getInstance().level;
        if (view==null || level==null || !level.dimension().location().equals(view.dimension())) return null;
        Vec3 result=null;
        double best=Double.POSITIVE_INFINITY;
        // A pitched roof can put a tall shoe over a different tile from its base.
        var top=base.add(up.scale(PantographContact.MAX_HEIGHT));
        int x0=tile(Math.min(base.x,top.x)), x1=tile(Math.max(base.x,top.x));
        int z0=tile(Math.min(base.z,top.z)), z1=tile(Math.max(base.z,top.z));
        for (int x=x0;x<=x1;x++) for (int z=z0;z<=z1;z++) {
            var lines=strips.get(net.minecraft.world.level.ChunkPos.asLong(x,z));
            if (lines==null) continue;
            for (var line:lines) {
                var hit=PantographContact.hit(base,up,forward,line.a(),line.b());
                if (hit==null) continue;
                double h=hit.subtract(base).dot(up);
                if (h<best) { best=h; result=hit; }
            }
        }
        return result;
    }
    private static VertexBuffer mesh;
    private static Vec3 origin;
    private static boolean pending;
    private record Bar(Vec3[] corners, int color) {}
    private static final int[] FACES={0,1,5,4,1,2,6,5,2,3,7,6,3,0,4,7,0,3,2,1,4,5,6,7};

    // Only needed during a visible arc. Test short adjacent segments against the moving strip;
    // the wire also wanders laterally when the pantograph itself moves in a straight line.
    static Vec3 onStrip(Vec3 centre, Vec3 travel) {
        if (view==null) return null;
        double shortest=.88*.88;
        Vec3 hit=null;
        for (var span : near(centre)) {
            if (!span.wire()) continue;
            var a=span.a();
            var b=span.b();
            if (Math.min(a.x,b.x)>centre.x+1 || Math.max(a.x,b.x)<centre.x-1 ||
                Math.min(a.z,b.z)>centre.z+1 || Math.max(a.z,b.z)<centre.z-1) continue;
            double da=a.subtract(centre).dot(travel), db=b.subtract(centre).dot(travel);
            if (Math.abs(da-db)<1e-6) continue;
            var at=a.lerp(b,Math.clamp(da/(da-db),0,1));
            double d=at.distanceToSqr(centre);
            if (d<shortest && Math.abs(at.y-centre.y)<.22 && Math.abs(at.subtract(centre).dot(travel))<.16) {
                hit=at;
                shortest=d;
            }
        }
        return hit;
    }

    private static void rod(Vec3 a,Vec3 b,double w,int color) {
        Vec3 d=b.subtract(a).normalize();
        if (d.lengthSqr()<.5) return;
        Vec3 u=d.cross(Math.abs(d.y)>.95 ? new Vec3(1,0,0) : UP).normalize().scale(w*.5);
        Vec3 v=d.cross(u);
        bars.add(new Bar(new Vec3[]{a.add(u).add(v),a.subtract(u).add(v),a.subtract(u).subtract(v),a.add(u).subtract(v),
            b.add(u).add(v),b.subtract(u).add(v),b.subtract(u).subtract(v),b.add(u).subtract(v)}, color));
    }

    private static void insulator(Vec3 top) {
        rod(top,top.add(0,-.49,0),.07,SHADE);
        for (int j=0;j<5;j++) {
            Vec3 edge=top.add(0,-.05-j*.084,0);
            rod(edge,edge.add(0,-.048,0),.19,CERAMIC);
        }
    }

    private static void pole(Vec3 top,Vec3 axis,boolean lattice) {
        Vec3 foot=top.add(0,-7.8,0);
        rod(foot,foot.add(0,.63,0),lattice ? .75 : .51,0xff8b8781);
        if (lattice) {
            Vec3 side=axis.cross(UP).scale(.235);
            Vec3 inset=axis.scale(.235);
            for (int sign : new int[]{-1,1}) {
                Vec3 a=top.add(side.scale(sign)), b=top.add(inset.scale(sign));
                for (int i=0;i<10;i++) {
                    double y=.48-i*.77;
                    Vec3 left=a.add(0,y,0).subtract(inset), right=a.add(0,y,0).add(inset);
                    rod(left,right.add(0,-.77,0),.043,STEEL);
                    rod(right,left.add(0,-.77,0),.043,SHADE);
                    rod(b.add(0,y,0).add(side.scale(i%2==0 ? 1 : -1)),
                        b.add(0,y-.77,0).add(side.scale(i%2==0 ? -1 : 1)),.048,STEEL);
                    if (i%3==0) rod(left,right,.067,0xff806959);
                }
                for (int column : new int[]{-1,1}) {
                    Vec3 corner=a.add(inset.scale(column));
                    rod(corner.add(0,-7.22,0),corner.add(0,.54,0),.078,STEEL);
                }
            }
        } else {
            rod(foot,top.add(0,.36,0),.29,0xff929496);
            for (int h=0;h<3;h++) {
                Vec3 band=top.add(0,-h*.76,0);
                rod(band,band.add(0,-.092,0),.34,SHADE);
            }
        }
        rod(top.add(0,-1.5,0),top.add(axis.scale(1.45)),.085,SHADE);
    }

    private static void bridge(Vec3 a,Vec3 b,Vec3 axis,boolean portal) {
        Vec3 left=a.add(axis.scale(-3)).add(0,1.68,0);
        Vec3 right=b.add(axis.scale(portal ? 3 : .58)).add(0,1.68,0);
        Vec3 front=axis.cross(UP).scale(.22);
        pole(left,axis,portal);
        if (portal) pole(right,axis.scale(-1),true);
        int panels=(int)Math.ceil(left.distanceTo(right)/.8);
        for (int side : new int[]{-1,1}) {
            Vec3 start=left.add(front.scale(side)), end=right.add(front.scale(side));
            rod(start,end,.081,STEEL);
            rod(start.add(0,.51,0),end.add(0,.51,0),.087,STEEL);
            for (int j=0;j<panels;j++) {
                var p=start.lerp(end,(double)j/panels);
                var q=start.lerp(end,(j+1d)/panels);
                rod(p.add(0,(j%2)*.51,0),q.add(0,(1-j%2)*.51,0),.048,SHADE);
                if (side==1) rod(p,p.add(front.scale(-2)),.065,STEEL);
            }
        }
        for (Vec3 wire : portal ? List.of(a,b) : List.of(a)) {
            insulator(wire.add(0,1.68,0));
            Vec3 end=wire.add(axis.scale(wire==a ? -.96 : .96));
            rod(end.add(0,1.68,0),end.add(0,.23,0),.067,STEEL);
            rod(end.add(0,.23,0),wire,.054,SHADE);
            insulator(end.add(0,1.47,0));
        }
    }

    // Porcelain strain string with end caps, transverse ribs and a clevis at each end.
    private static void strain(Vec3 a, Vec3 b) {
        rod(a, b, .060, SHADE);
        rod(a.lerp(b, .14), a.lerp(b, .86), .082, 0xffb7b9ae);
        for (int n=0; n<6; n++) {
            double t=.16+.126*n;
            rod(a.lerp(b,t), a.lerp(b,t+.055), .164, CERAMIC);
        }
        rod(a, a.lerp(b,.1), .108, STEEL);
        rod(b.lerp(a,.1), b, .108, STEEL);
    }

    /** The two outgoing ends rise on opposite sides to separate brackets on the crossbeam. */
    private static void tension(Vec3 tip, Vec3 foot, double lift) {
        Vec3 side = tip.subtract(foot).multiply(1,0,1).normalize();
        Vec3 arm = foot.add(0,1.68,0);
        Vec3 head = arm.add(side.scale(1.34));
        rod(arm,head,.102,STEEL);
        rod(head,arm.add(0,.48,0),.058,SHADE);
        Vec3 heel = head.add(0,-.68,0);
        rod(head,heel,.071,STEEL);
        rod(heel,arm.add(side.scale(.36)),.049,SHADE);
        var knuckle = tip.add(0,lift,0);
        strain(knuckle,head.add(0,-.13,0));
        strain(tip,heel);
        rod(tip.add(0,-.04,0),tip.add(0,.075,0),.085,0xff936239);
        rod(knuckle.add(0,-.06,0),knuckle.add(0,.065,0),.093,0xff453d35);
        // The CRT sign is mounted clear of the swept volume of a pantograph.
        var sign=head.add(side.scale(.48));
        rod(head,sign,.052,STEEL);
        rod(sign,sign.add(0,-.66,0),.39,SHADE);
        rod(sign.add(0,-.04,0),sign.add(0,-.62,0),.402,0xffedece2);
        rod(sign.add(0,-.24,0),sign.add(0,-.42,0),.416,0xffc32932);
    }

    private static void section(Vec3 p, Vec3 direction, boolean neutral) {
        var side=direction.cross(UP).normalize();
        if (neutral) {
            // Short insulated runner between the contact wires, with parallel sliding rails.
            strain(p.subtract(direction.scale(.46)).add(0,.16,0),p.add(direction.scale(.46)).add(0,.16,0));
            for (int k : new int[]{-1,1}) {
                Vec3 leg=side.scale(k*.105);
                Vec3 from=p.add(leg).subtract(direction.scale(.41)),to=p.add(leg).add(direction.scale(.41));
                rod(from,to,.054,0xffae7a3c);
                rod(from,from.add(0,.16,0).subtract(leg),.043,SHADE);
                rod(to,to.add(0,.16,0).subtract(leg),.043,SHADE);
            }
        }
        var mast=p.add(side.scale(1.15)).add(0,1.52,0);
        rod(mast,p.add(0,1.18,0),.058,SHADE);
        // Bowed pull-off arm turns up well clear of the other wire.
        var pivot=mast.add(0,-.88,0);
        rod(mast,pivot,.058,STEEL);
        var bend=p.add(side.scale(.64)).add(0,.50,0);
        rod(pivot,bend,.055,STEEL);
        rod(bend,p.add(side.scale(.12)).add(0,.27,0),.046,SHADE);
        rod(p.add(side.scale(.12)).add(0,.27,0),p.add(0,.048,0),.042,SHADE);
        rod(p,p.add(0,.086,0),.074,CONTACT);
        var sign=mast.add(side.scale(.72));
        rod(mast,sign,.052,STEEL);
        rod(sign,sign.add(0,-.54,0),.37,neutral ? 0xfff0c038 : 0xfff4efe1);
        rod(sign.add(0,-.19,0),sign.add(0,-.35,0),.38,neutral ? 0xff22252b : 0xffc12e32);
    }

    static void receive(WireView snapshot) {
        bars.clear();
        view=snapshot;
        strips.clear();
        for (var span:snapshot.lines()) {
            if (!span.wire()) continue;
            var a=span.a();
            var b=span.b();
            // Contact wire is piecewise linear. Neighbouring tiles include the strip width.
            int x0=tile(Math.min(a.x,b.x)-1),x1=tile(Math.max(a.x,b.x)+1);
            int z0=tile(Math.min(a.z,b.z)-1),z1=tile(Math.max(a.z,b.z)+1);
            if (x1-x0>8 || z1-z0>8) continue;
            for (int x=x0;x<=x1;x++) for (int z=z0;z<=z1;z++)
                strips.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(x,z),key -> new ArrayList<>()).add(span);
        }
        pending=true;
        Map<Vec3,Vec3> poles=new LinkedHashMap<>();
        Set<Vec3> signs=new HashSet<>();
        for (var span:snapshot.lines()) {
            if (span.flags() == 130) {
                tension(span.a(),span.b(),span.liftA()*.01);
                continue;
            }
            if (span.secondary() || span.flags()==64 || span.flags()==128) continue;
            Vec3 dir=span.b().subtract(span.a()).multiply(1,0,1).normalize();
            if (span.marker()) {
                if (signs.add(span.a())) section(span.a(),dir,true);
                continue;
            }
            if ((span.flags()&1)!=0) poles.put(span.a(),dir);
            if ((span.flags()&2)!=0) poles.put(span.b(),dir);
            if ((span.flags()&4)!=0 && signs.add(span.a())) section(span.a(),dir,false);
            if ((span.flags()&8)!=0 && signs.add(span.b())) section(span.b(),dir,false);
        }
        var supports=new ArrayList<>(poles.keySet());
        Set<Vec3> used=new HashSet<>();
        for (Vec3 a:supports) {
            if (!used.add(a)) continue;
            Vec3 dir=poles.get(a), axis=dir.cross(UP).normalize(), b=a;
            double best=9;
            for (var candidate:supports) {
                Vec3 delta=candidate.subtract(a);
                if (used.contains(candidate) || Math.abs(delta.y)>.6 || Math.abs(dir.dot(delta))>1.05
                        || Math.abs(dir.dot(poles.get(candidate)))<.93) continue;
                double d=delta.length();
                if (d>=3 && d<best) { b=candidate; best=d; }
            }
            if (a!=b) {
                used.add(b);
                axis=b.subtract(a).multiply(1,0,1).normalize();
            }
            bridge(a,b,axis,a!=b);
        }
        Set<Vec3> hangers=new HashSet<>(), ties=new HashSet<>();
        for (var s:snapshot.lines()) {
            if (s.marker()) continue;
            if (s.flags()==64) {
                feeder(s.a(),s.b(),s.liftA()>0,s.liftB()>0);
                continue;
            }
            if (s.flags()==128) {
                cable(s.a(),s.b(),Math.min(.68,s.a().distanceTo(s.b())*.035),.062,0xff242830);
                continue;
            }
            Vec3 a=s.a(), b=s.b(), x=a.add(0,s.liftA()*.01,0), y=b.add(0,s.liftB()*.01,0);
            // An overlap can add an anchor between existing masts, below the standard saddle height.
            if (!s.secondary()) {
                if ((s.flags()&1)!=0 && s.liftA()<119 && ties.add(a)) rod(x,a.add(0,1.19,0),.032,SHADE);
                if ((s.flags()&2)!=0 && s.liftB()<119 && ties.add(b)) rod(y,b.add(0,1.19,0),.032,SHADE);
            }
            if (s.compound()) {
                // Heavy compound catenary. The contact wire stays on the sampled server curve.
                Vec3 auxA = a.lerp(x, .38);
                Vec3 auxB = b.lerp(y, .38);
                rod(a, b, .044, CONTACT);
                rod(auxA, auxB, .032, 0xff977154);
                rod(x, y, .041, MESSENGER);
                if ((s.flags() & 17) != 0 && hangers.add(a)) {
                    hanger(a, auxA);
                    rod(auxA, x, .024, 0xff474541);
                }
                if ((s.flags() & 34) != 0 && hangers.add(b)) {
                    hanger(b, auxB);
                    rod(auxB, y, .024, 0xff474541);
                }
                continue;
            }
            rod(a,b,.037,CONTACT);
            rod(x,y,.033,MESSENGER);
            if ((s.flags()&16)!=0 && hangers.add(a)) hanger(a,x);
            if ((s.flags()&32)!=0 && hangers.add(b)) hanger(b,y);
        }
    }

    private static void cable(Vec3 a,Vec3 b,double sag,double width,int color) {
        Vec3 prev=a;
        int count=Math.clamp((int)Math.ceil(a.distanceTo(b)*1.5),6,64);
        for (int i=1;i<=count;i++) {
            double t=(double)i/count;
            Vec3 p=a.lerp(b,t).add(0,-4*sag*t*(1-t),0);
            rod(prev,p,width,color);
            prev=p;
        }
    }

    /** Insulated supply bushings and the outgoing traction pair are separate pieces of equipment. */
    private static void feeder(Vec3 a,Vec3 b,boolean relay,boolean on) {
        Vec3 dir=b.subtract(a).multiply(1,0,1).normalize();
        if (dir.lengthSqr()<.5) dir=new Vec3(0,0,1);
        Vec3 side=dir.cross(UP);
        if (side.x<0 || (side.x==0 && dir.x<0)) side=side.scale(-1);
        double dist=b.subtract(a).horizontalDistance();
        Vec3 rack=a.add(dir.scale(Math.min(dist*.45,relay ? 1.16 : 2.34)));
        Vec3 head=new Vec3(rack.x,Math.max(b.y+2.58,a.y+1.9),rack.z);
        Vec3 base=rack.add(0,relay ? -1.04 : -3.65,0);
        Vec3 lower=head.add(0,-2.32,0);
        double span=relay ? .48 : .93;
        // Twin steel uprights, footings, diagonal bracing and a three-place terminal crossarm.
        for (int sign:new int[]{-1,1}) {
            Vec3 offset=side.scale(sign*(relay ? .15 : .26));
            Vec3 start=base.add(offset), end=head.add(offset);
            rod(start,end,.088,STEEL);
            rod(start,start.add(0,.37,0),.29,0xff80817d);
            rod(start.add(0,.37,0),start.add(0,.43,0),.22,0xff53565a);
            rod(end.add(0,-.72,0),head.add(side.scale(sign*span)),.062,SHADE);
            rod(lower.add(offset).add(0,-.62,0),lower.add(side.scale(sign*(span+.17))),.048,STEEL);
        }
        int n=Math.max(3,(int)Math.ceil((head.y-base.y-.42)/.64));
        for (int i=0;i<n;i++) {
            Vec3 p=base.add(0,.42,0).lerp(head,i/(double)n);
            Vec3 q=base.add(0,.42,0).lerp(head,(i+1d)/n);
            double width=(i%2==0 ? 1 : -1)*(relay ? .15 : .26);
            rod(p.add(side.scale(width)),q.subtract(side.scale(width)),.044,0xff686d71);
            if (i%2==0) rod(p.add(side.scale(width)),p.subtract(side.scale(width)),.042,STEEL);
        }
        for (Vec3 cross:List.of(head,lower)) {
            rod(cross.subtract(side.scale(span+.2)),cross.add(side.scale(span+.2)),.108,STEEL);
            rod(cross.subtract(side.scale(span+.2)).add(0,-.057,0),
                cross.add(side.scale(span+.2)).add(0,-.057,0),.065,SHADE);
        }
        // The transformer is not rotated with the line. Its three ceramic posts have fixed X centres.
        for (int phase=-1;phase<=1;phase++) {
            Vec3 terminal=a.add(phase*(relay ? .25 : .74),0,0);
            Vec3 clamp=terminal.add(0,.18,0);
            rod(terminal.add(0,-.08,0),clamp,.056,0xff514943);
            rod(terminal.add(0,.012,0),terminal.add(0,.085,0),.108,SHADE);
            Vec3 lug=lower.add(side.scale(span*phase)).add(0,.52,0);
            insulator(lug);
            rod(lug.add(0,-.09,0),lug.add(0,.055,0),.076,0xff473931);
            cable(clamp,lug,relay ? .2 : .31,.041,0xff3b3935);
            // Flexible loops terminate in the compact switch cabinet on the steelwork.
            Vec3 elbow=lug.add(dir.scale(.21)).add(0,.02,0);
            rod(lug,elbow,.043,0xff65513e);
            cable(elbow,lower.add(dir.scale(.24)).add(side.scale(.14*phase)).add(0,-.8,0),.22,.038,MESSENGER);
        }
        var box=lower.add(dir.scale(.23));
        rod(box.add(0,-.82,0),box.add(0,-1.62,0),.52,0xff8d9294);
        rod(box.add(0,-.8,0),box.add(0,-.88,0),.59,0xff565e61);
        rod(box.add(0,-1.16,0),box.add(0,-1.22,0),.54,on ? 0xffc4a23b : SHADE);
        // The outgoing pair has its own insulators, two suspension clamps and a common jumper.
        Vec3 splice=b.subtract(dir.scale(.22)).add(0,.33,0);
        for (int sign:new int[]{-1,1}) {
            var offset=side.scale(sign*span*.67);
            Vec3 tip=head.add(offset).add(0,.5,0);
            insulator(tip);
            var riser=box.add(side.scale(sign*.17)).add(0,-.8,0);
            Vec3 tie=lower.add(offset).add(dir.scale(.33)).add(0,.31,0);
            rod(riser,tie,.047,MESSENGER);
            cable(tie,tip,.14,.048,MESSENGER);
            Vec3 contact=b.add(0,2.72,0).add(side.scale(.16*sign));
            cable(tip,contact,Math.min(.7,dist*.03),.046,0xff383431);
            cable(contact,splice.add(side.scale(.015*sign)),.12,.035,0xff5b4537);
            rod(contact.add(0,-.055,0),contact.add(0,.062,0),.084,SHADE);
        }
        rod(splice,b,.052,CONTACT);
        rod(b,b.add(0,.093,0),.103,on ? 0xffbf7839 : SHADE);
    }

    private static void hanger(Vec3 a,Vec3 b) {
        rod(a,b,.021,SHADE);
        rod(a,a.add(0,.066,0),.068,CONTACT);
        rod(b,b.add(0,-.06,0),.058,MESSENGER);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        bars.clear();
        view=null;
        strips.clear();
        pending=false;
        if (mesh!=null) mesh.close();
        mesh=null;
    }

    // Coordinates relative to a nearby point keep thin wires stable far from spawn.
    private static void upload() {
        pending=false;
        if (mesh!=null) mesh.close();
        mesh=null;
        if (bars.isEmpty()) return;
        origin=bars.getFirst().corners[0];
        var vbo=new VertexBuffer(VertexBuffer.Usage.STATIC);
        try (var arena=new ByteBufferBuilder(bars.size()*FACES.length*16)) {
            var out=new BufferBuilder(arena,VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            for (var bar:bars) {
                int c=bar.color;
                for (int k=0;k<FACES.length;k++) {
                    Vec3 p=bar.corners[FACES[k]];
                    float shade=k/4==1 || k/4==2 ? .78f : 1f;
                    out.addVertex((float)(p.x-origin.x),(float)(p.y-origin.y),(float)(p.z-origin.z))
                        .setColor((int)((c>>16&255)*shade),(int)((c>>8&255)*shade),(int)((c&255)*shade),255);
                }
            }
            vbo.bind();
            vbo.upload(out.buildOrThrow());
            mesh=vbo;
        } catch (RuntimeException | Error ex) {
            vbo.close();
            throw ex;
        } finally {
            bars.clear();
            VertexBuffer.unbind();
        }
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES || view==null) return;
        var level=Minecraft.getInstance().level;
        if (level==null || !level.dimension().location().equals(view.dimension()) || IrisShaders.shadowPass()) return;
        if (pending) upload();
        if (mesh==null) return;
        var offset=origin.subtract(event.getCamera().getPosition());
        var model=new Matrix4f(RenderSystem.getModelViewMatrix()).mul(event.getPoseStack().last().pose())
            .translate((float)offset.x,(float)offset.y,(float)offset.z);
        var type=RenderType.debugQuads();
        float day=1f-.9f*level.getStarBrightness(1f);
        type.setupRenderState();
        try {
            RenderSystem.setShaderColor(day,day,day,1f);
            mesh.bind();
            mesh.drawWithShader(model,event.getProjectionMatrix(),RenderSystem.getShader());
        } finally {
            VertexBuffer.unbind();
            RenderSystem.setShaderColor(1,1,1,1);
            type.clearRenderState();
        }
    }
    private WireRenderer() {}
}
