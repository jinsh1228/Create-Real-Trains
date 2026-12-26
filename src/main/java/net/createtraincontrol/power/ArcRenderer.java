package net.createtraincontrol.power;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import java.util.*;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.CatenaryContact;
import net.createrealtrain.E235Layout;
import net.createrealtrain.integration.OnboardClient;
import net.createrealtrain.client.IrisShaders;
import net.createrealtrain.client.VeilLighting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Short-lived additive corona and a white hot core, lit from the contact rather than the camera. */
@EventBusSubscriber(modid="create_real_trains",value=Dist.CLIENT)
public final class ArcRenderer {
    // Depth test the arc against the shoe, but never let a transparent halo occlude its own core.
    private static final RenderType LIGHT = RenderType.create("crt_collector_plasma",DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.QUADS,32768,RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
            .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
            .setCullState(RenderStateShard.NO_CULL)
            .setWriteMaskState(RenderStateShard.COLOR_WRITE).createCompositeState(false));

    private static final double[] ICE_BURSTS={0,3.22,6.2,8.66};
    private static final class Spark {
        final ContactArc.Flash flash;
        final long birth;
        double firstFrame = Double.NaN;
        Spark(ContactArc.Flash flash, long birth) { this.flash=flash; this.birth=birth; }
    }
    private static final Deque<Spark> ACTIVE=new ArrayDeque<>();
    private ArcRenderer() {}

    static void play(ContactArc.Flash flash) {
        var world=Minecraft.getInstance().level;
        if (world==null || !Float.isFinite(flash.power())) return;
        while (ACTIVE.size()>=12) ACTIVE.removeFirst();
        ACTIVE.addLast(new Spark(flash,world.getGameTime()));
        if (System.getProperty("createtraincontrol.docShots") != null)
            com.mojang.logging.LogUtils.getLogger().info("DOC SHOTS received contact arc, kind={}", flash.kind());
        Vec3 p=flash.position();
        var sound=switch(flash.kind()) {
            case 0 -> ContactArc.TICK.get();
            case 1 -> ContactArc.ARC.get();
            case 3 -> ContactArc.BUZZ.get();
            case 4 -> ContactArc.SECTION.get();
            case 5 -> ContactArc.FROST.get();
            default -> ContactArc.TRIP.get();
        };
        world.playLocalSound(p.x,p.y,p.z,sound,SoundSource.BLOCKS,.24f+.72f*flash.power(),
            flash.kind()==5 ? 1f : .92f+.16f*world.random.nextFloat(),false);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ACTIVE.clear();
    }

    @SubscribeEvent(priority=net.neoforged.bus.api.EventPriority.LOW)
    public static void render(RenderLevelStageEvent event) {
        if (ACTIVE.isEmpty() || event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES || IrisShaders.shadowPass()) return;
        var mc=Minecraft.getInstance();
        if (mc.level==null) return;
        var camera=event.getCamera();
        var buffers=mc.renderBuffers().bufferSource();
        var type=LIGHT;
        var out=buffers.getBuffer(type);
        Matrix4f pose=event.getPoseStack().last().pose();
        var iterator=ACTIVE.iterator();
        while (iterator.hasNext()) {
            var s=iterator.next();
            double time=mc.level.getGameTime()-s.birth+event.getPartialTick().getGameTimeDeltaPartialTick(false);
            if (Double.isNaN(s.firstFrame)) s.firstFrame=time;
            double age=time-s.firstFrame;
            int lifetime=s.flash.kind()==3 || s.flash.kind()==5 ? 16 : 7;
            if (age<0 || age>=lifetime || time>18) {
                iterator.remove();
                continue;
            }
            var origin=s.flash.position();
            if (s.flash.mount()!=null && mc.level.getEntity(s.flash.collector()) instanceof CarriageContraptionEntity custom) {
                float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
                origin=PantographArm.contact(custom,s.flash.mount(),partial);
                if (origin==null) continue;
            } else if (s.flash.collector()!=0 && mc.level.getEntity(s.flash.collector()) instanceof CarriageContraptionEntity car
                    && car.getContraption()!=null && E235Layout.isCar(car.getContraption())) {
                float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
                float height=OnboardClient.collectorHeight(car);
                if (height<=CatenaryContact.DOWN) continue;
                var centre=car.toGlobalVector(E235Layout.point(car.getContraption(),0,height,CatenaryContact.HEAD),partial)
                    .add(car.getPosition(partial).subtract(car.position()));
                var live=WireRenderer.onStrip(centre,car.applyRotation(new Vec3(0,0,1),partial));
                if (live==null) continue;
                origin=live;
            } else if (s.flash.kind()==5) {
                // One short event can arrive before the tracked carriage has spawned.
                if (age>2) continue;
                origin=origin.add(s.flash.velocity().scale(age));
            }
            Vec3 relative=origin.subtract(camera.getPosition());
            if (relative.lengthSqr()<.12) continue;
            var up=new Vec3(camera.getUpVector());
            var right=new Vec3(camera.getLeftVector()).scale(-1);
            if (s.flash.kind()==5) {
                ice(out,pose,s.flash,relative,up,right,age);
            } else {
                draw(out,pose,s.flash,relative,up,right,age);
            }
        }
        buffers.endBatch(type);
    }

    // Four acoustic impulses sit inside a single, uneven luminous envelope. The reflector
    // is local to the strip and the surrounding snow, never a full-screen exposure flash.
    private static void ice(VertexConsumer out, Matrix4f matrix, ContactArc.Flash flash,
                            Vec3 point, Vec3 up, Vec3 right, double age) {
        double dt=age;
        for (double start:ICE_BURSTS) if (age>=start) dt=age-start;
        var centre=point.subtract(point.normalize().scale(.06));
        if (age>=11.4) {
            double tail=(age-11.4)/2.65;
            if (tail>=1) return;
            int rgb=tail<.25 ? 0xffdda3 : tail<.63 ? 0xffbd64 : 0xff782e;
            halo(out,matrix,centre,up,right,.68-.53*tail,rgb,(int)(164*(1-tail)));
            halo(out,matrix,centre,up,right,.14-.09*tail,rgb,(int)(244*(1-tail)));
            return;
        }
        double energy=(.25+.75*flash.power())*(.63+.37*Math.exp(-dt*1.65))
            *(.90+.10*Math.sin(flash.seed()+age*16))*(.84+.16*Math.sin(age*2.5));
        double spread=Math.sqrt(energy);
        halo(out,matrix,centre,up,right,3.9*spread,0x60e9ef,(int)(74*energy));
        halo(out,matrix,centre,up,right,1.68*spread,0xa2fff9,(int)(116*energy));
        halo(out,matrix,centre,up,right,.76*spread,0xbcffff,(int)(214*energy));
        halo(out,matrix,centre,up,right,.32*spread,0xffffff,(int)(253*spread));
        VeilLighting.point(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().add(point),
            0xb2fcf7,6,5.3f*(float)energy);
        // Brief reflections from individual ice grains in the air. Use a stable, drifting
        // volume so the same grain moves between frames irrespective of the frame rate.
        Random flakes=new Random(flash.seed());
        for (int i=0;i<76;i++) {
            double x=flakes.nextDouble()*4.8-2.4, z=flakes.nextDouble()*4.8-2.4;
            double v=.09+flakes.nextDouble()*.19;
            double y=(flakes.nextDouble()*3.3+6.6-age*v)%3.3-1;
            var p=point.add(x+.024*age,y,z);
            double light=energy/(1+.48*(x*x+y*y+z*z));
            streak(out,matrix,p,p.add(-.012,v*.41,0),.003+.006*light,0xedffff,(int)(252*light),0);
        }
        draw(out,matrix,flash,point,up,right,dt);
    }

    private static void draw(VertexConsumer out, Matrix4f pose, ContactArc.Flash f,
                             Vec3 origin, Vec3 up, Vec3 right, double age) {
        double duration=switch(f.kind()) { case 0 -> 1.1; case 1 -> 2.1; case 5 -> 1.65; default -> 3.5; };
        double speed=f.velocity().length();
        Vec3 along=speed>.015 ? f.velocity().normalize() : new Vec3(0,0,1);
        Vec3 across=new Vec3(-along.z,0,along.x);
        Random rng=new Random(f.seed());
        double energy=f.power();
        // The air column breaks down almost instantaneously. The luminous gas decays much
        // faster than the incandescent specks. Keep the return stroke close to the wire.
        if (age<duration) {
            double phase=age/duration;
            double pulse=(.76+.24*Math.cos(age*11))*(1-phase*phase);
            double power=pulse*energy;
            Vec3 head=f.collector()!=0 ? origin : origin.add(f.velocity().scale(Math.min(.58,age)*.75));
            Vec3 glow=head.subtract(head.normalize().scale(.055));
            VeilLighting.point(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().add(head),0x91d9ff,4,2.7f*(float)power);
            double radius=(.05+.072*energy)*Math.sqrt(pulse);
            halo(out,pose,glow,up,right,8*radius,0x426aff,(int)(46*power));
            halo(out,pose,glow,up,right,3.6*radius,0x68dcff,(int)(120*power));
            halo(out,pose,glow,up,right,1.65*radius,0xb3fbff,(int)(226*pulse));
            halo(out,pose,glow,up,right,radius,0xffffff,(int)(252*pulse));
            // A narrow hot channel pulled back from the copper contact. Both ends
            // stay at the head. Do not branch into distant lightning bolts.
            Vec3 prev=glow;
            double length=(.05+Math.min(speed,1.7)*.14)*(.5+energy)*(.88+.22*phase);
            Random channel=new Random(f.seed()+(long)(age*8));
            for (int i=1;i<=9;i++) {
                double t=i/9., bend=Math.sin(Math.PI*t);
                Vec3 next=glow.add(along.scale(-length*t))
                    .add(across.scale((channel.nextDouble()-.5)*.044*bend))
                    .add(0,(.018+channel.nextDouble()*.047)*bend-t*.016,0);
                streak(out,pose,prev,next,.033*power,0x5fbfff,126,85);
                streak(out,pose,prev,next,.009+.007*power,0xf0ffff,(int)(255*pulse),(int)(202*pulse));
                prev=next;
            }
        }
        // A fault on an object has no direction of train travel. The initial contact
        // ejects molten specks, followed by two weaker, irregular interruptions.
        if (f.kind()==3) {
            for (int burst=0;burst<3;burst++) {
                Random fault=new Random(f.seed()+7919L*burst);
                double t=age+.88-burst*(3.65+fault.nextDouble());
                if (t<0 || t>8) continue;
                double scale=energy*(1-.22*burst);
                Vec3 contact=origin.subtract(origin.normalize().scale(.19));
                if (burst>0 && t<1.4) {
                    halo(out,pose,contact,up,right,.46*scale,0x5faaff,(int)(91*scale*(1-t/1.4)));
                    halo(out,pose,contact,up,right,.095*scale,0xe4fbff,(int)(230*scale*(1-t/1.4)));
                }
                for (int i=0;i<15-3*burst;i++) {
                    double azimuth=fault.nextDouble()*Math.PI*2;
                    double speedOut=(.13+.52*fault.nextDouble())*scale;
                    double lift=(fault.nextDouble()-.55)*.41;
                    double elapsed=t-fault.nextDouble()*.6, life=2.4+fault.nextDouble()*5.1;
                    if (elapsed<=0 || elapsed>=life) continue;
                    Vec3 v=new Vec3(speedOut*Math.cos(azimuth),lift,speedOut*Math.sin(azimuth));
                    Vec3 tip=flight(contact,v,elapsed);
                    Vec3 tail=flight(contact,v,Math.max(0,elapsed-.68));
                    double heat=Math.sqrt(1-elapsed/life)*scale;
                    int color=elapsed<.65 ? 0xfffdec : elapsed<2.6 ? 0xffc65f : 0xff6321;
                    streak(out,pose,tip,tail,.019*heat,0xff7921,(int)(98*heat),0);
                    streak(out,pose,tip,tail,.004+.006*heat,color,(int)(255*heat),0);
                    halo(out,pose,tip,up,right,.007+.022*heat,color,(int)(213*heat));
                }
            }
            return;
        }
        // A different, seeded fan on each strike. Drag slows each fleck separately and
        // its tail is the integral over the last fraction of a tick, not a sprite.
        int count=1+(int)(energy*8);
        for (int i=0;i<count;i++) {
            double start=rng.nextDouble()*.55, life=1.35+rng.nextDouble()*4.65;
            double speedAlong=(.07+rng.nextDouble()*.32)*energy;
            if (speed<.015 && rng.nextBoolean()) speedAlong=-speedAlong;
            var initial=along.scale(-speedAlong).add(across.scale((rng.nextDouble()-.5)*.18))
                .add(0,(rng.nextDouble()-.32)*.145,0);
            double t=age-start;
            if (t<0 || t>=life) continue;
            Vec3 from=origin.add(f.velocity().scale(f.collector()!=0 ? -t : start*.65));
            Vec3 tip=flight(from,initial,t);
            Vec3 tail=flight(from,initial,Math.max(0,t-.44));
            double brightness=energy*(1-t/life);
            int color=t<.9 ? 0xfff3c0 : t<2.1 ? 0xffbb5a : 0xff6a26;
            streak(out,pose,tip,tail,.012*brightness,0xff7726,(int)(98*brightness),0);
            streak(out,pose,tip,tail,.0025+.003*brightness,color,(int)(255*brightness),0);
            halo(out,pose,tip,up,right,.012+.014*brightness,color,(int)(204*brightness));
        }
    }

    private static Vec3 flight(Vec3 from, Vec3 v, double t) {
        return from.add(v.scale(-Math.expm1(-.31*t)/.31)).add(0,-.01226*t*t,0);
    }

    private static void streak(VertexConsumer out, Matrix4f m, Vec3 a, Vec3 b,
                               double width, int color, int start, int end) {
        Vec3 w=b.subtract(a).cross(a).normalize().scale(width);
        vertex(out,m,a.add(w),color,start);
        vertex(out,m,a.subtract(w),color,start);
        vertex(out,m,b.subtract(w),color,end);
        vertex(out,m,b.add(w),color,end);
    }

    private static void halo(VertexConsumer out, Matrix4f matrix, Vec3 c, Vec3 up, Vec3 side, double radius, int rgb, int alpha) {
        Vec3 last=c.add(side.scale(radius));
        for (int i=1;i<=20;i++) {
            double angle=Math.PI*i/10;
            Vec3 edge=c.add(side.scale(radius*Math.cos(angle))).add(up.scale(radius*Math.sin(angle)));
            vertex(out,matrix,c,rgb,alpha);
            vertex(out,matrix,last,rgb,0);
            vertex(out,matrix,edge,rgb,0);
            vertex(out,matrix,c,rgb,alpha);
            last=edge;
        }
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, Vec3 v, int rgb, int alpha) {
        out.addVertex(matrix,(float)v.x,(float)v.y,(float)v.z).setColor((alpha<<24)|rgb);
    }
}
