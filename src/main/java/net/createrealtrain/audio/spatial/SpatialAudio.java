package net.createrealtrain.audio.spatial;

import java.util.*;
import net.createrealtrain.E235Formation;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E235Power;
import net.createrealtrain.E235Sounds;
import net.createrealtrain.audio.HornSignal;
import net.createtraincontrol.train.TrainTraction;
import net.createtraincontrol.train.sound.TrainSoundPacket;
import net.createtraincontrol.train.sound.DriveSoundState;
import org.lwjgl.glfw.GLFW;
import com.simibubi.create.CreateClient;
import com.simibubi.create.content.contraptions.actors.trainControls.ControlsHandler;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import net.minecraft.world.phys.AABB;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import static net.createrealtrain.audio.spatial.Propagation.*;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** Listener-relative E235 audio. All train/world access runs on the client tick. */
@EventBusSubscriber(modid="create_real_trains", value=Dist.CLIENT, bus=EventBusSubscriber.Bus.MOD)
public final class SpatialAudio {
    private final CabKey toggle = new CabKey("mute", GLFW.GLFW_KEY_UNKNOWN);
    private record Id(UUID train,int index,String clip){}
    private record Source(Id id,Vec3 pos,double volume,double pitch,double distance){}
    private final Map<Id,Moving> live=new HashMap<>();
    private final List<Source> candidates=new ArrayList<>();
    private final Map<UUID,Double> speeds=new HashMap<>();
    private Object level;
    private Vec3 ear,velocity=Vec3.ZERO;
    private final JointZones joints=JointZones.INSTANCE;
    private final PlatformPass passes=new PlatformPass();
    private final HornAudio horn = new HornAudio();
    private final DepartureKeys announcements = new DepartureKeys();
    private final Map<UUID,Equipment> equipment = new HashMap<>();
    private final Map<Id,Double> crossings = new HashMap<>();
    private static final Map<UUID,Float> STOCK = new HashMap<>();
    private static final Set<UUID> INSIDE = new HashSet<>();
    public static boolean inside(UUID id) { return INSIDE.contains(id); }
    private static final Map<UUID,Double> DRIVE = new HashMap<>();
    private boolean enabled=true;
    private long tick;

    public static float stockGain(UUID train) { return STOCK.getOrDefault(train, 1f); }
    // CTCS can retain a candidate at a stale bogie anchor for a short packet gap.
    // Only a tracked, moving E235 gets a motor voice.
    public static double driveGain(UUID train) { return DRIVE.getOrDefault(train, 0.0); }

    @SubscribeEvent public static void register(RegisterKeyMappingsEvent event) {
        var audio = new SpatialAudio();
        audio.keys(event);
        HornSignal.client = audio.horn::receive;
        NeoForge.EVENT_BUS.addListener(audio::update);
        // CTCS 0.1.40 voices every traction train from the trackside the same way; the E235 keeps these layers.
        net.createtraincontrol.client.sound.ExteriorRunningSound.ownedElsewhere = train -> E235Formation.isE235(train) || net.createrealtrain.E5.is(train);
    }

    private void keys(RegisterKeyMappingsEvent e) {
        horn.register(e);announcements.register(e);e.register(toggle);joints.register(e);
    }
    static class Moving extends AbstractTickableSoundInstance {
        long seen,started;
        Moving(String path) {
            super(E235Sounds.clip(path),SoundSource.NEUTRAL,SoundInstance.createUnseededRandom());
            relative=false;looping=true;attenuation=SoundInstance.Attenuation.LINEAR;
            volume=.001f;
        }
        void place(Vec3 pos,double gain,double rate,boolean initial) {
            x=pos.x;y=pos.y;z=pos.z;
            volume+=(float)((gain-volume)*(initial?.60:.54));
            pitch+=(float)((rate-pitch)*(initial?1:.72));
        }
        boolean fadeOut() {
            volume*=getLocation().getPath().contains("motor_") ? .16f : .57f;
            return volume<.004f;
        }
        void closeVoice() {stop();Minecraft.getInstance().getSoundManager().stop(this);}
        @Override public void tick(){}
        @Override public boolean canStartSilent(){return true;}
    }
    private void clear() {
        for(var s:live.values())s.closeVoice();
        live.clear();candidates.clear();speeds.clear();joints.reset();passes.clear();
        equipment.clear();crossings.clear();DRIVE.clear();STOCK.clear();INSIDE.clear();horn.clear();
        ear=null;velocity=Vec3.ZERO;
    }
    private void add(UUID id,int index,String clip,Vec3 pos,double gain,double pitch,double d) {
        if(gain>.004 && Double.isFinite(pitch))
            candidates.add(new Source(new Id(id,index,clip),pos,gain,Math.clamp(pitch,.50,1.99),d));
    }
    private double effect(Vec3 pos,Vec3 travel) {
        Vec3 axis=pos.subtract(ear).normalize();
        return doppler(axis.dot(travel),axis.dot(velocity));
    }
    private void bogie(UUID id,int n,Vec3 pos,Vec3 travel,boolean motor,double exterior) {
        double d=pos.distanceTo(ear);
        if(!(d<55))return;
        double kmh=travel.length()*3.6;
        double g=attenuation(d)*exterior;
        double rate=effect(pos,travel);
        // Give each shaft a tiny stable tuning offset to avoid coherent comb filtering.
        double scale=1+(.0017*((n*7+3)%5-2));
        double low = ramp(kmh, 1, 12) * ramp(kmh, 57, 29);
        add(id,n,"rolling_low",pos,.21*g*low,rate*scale*(.68+.013*kmh),d);
        if (kmh > 21) crossing(id,n,"bogie",pos,travel,.2,.11*exterior*ramp(kmh,21,62),Math.clamp(kmh/61,.75,1.25));
        for(int j=0;j<2;j++) {
            boolean high=j!=0;
            double mix=mix(kmh,false,high);
            if(mix==0)continue;
            String suffix=high?"fast":"city";
            double ratio=kmh/(high?118.5:62);
            add(id,n,"rolling_"+suffix,pos,g*mix,rate*scale*(.86+.14*ratio),d);
            if(motor)add(id,n,"motor_"+suffix,pos,g*mix(kmh,true,high),rate*scale*ratio,d);
        }
    }
    private static void once(String key, Vec3 p, double gain, double pitch) {
        Minecraft.getInstance().level.playLocalSound(p.x,p.y,p.z,E235Sounds.clip(key),
            SoundSource.NEUTRAL,(float)gain,(float)pitch,false);
    }

    // One transient at closest approach, even when frames are skipped. Playback stays at the crossing.
    private void crossing(UUID train, int index, String key, Vec3 pos, Vec3 travel,
                          double lead, double gain, double pitch) {
        Vec3 axis = travel.normalize();
        double ahead = ear.subtract(pos).dot(axis);
        double remaining = ahead - travel.length()*lead;
        Double previous = crossings.put(new Id(train,index,key),remaining);
        if (previous == null || previous <= 0 || remaining > 0 || remaining < -5) return;
        Vec3 target = pos.add(axis.scale(ahead));
        double distance = target.distanceTo(ear);
        if (distance < 30) once(key,target,gain*attenuation(distance),pitch);
    }

    private final class Equipment {
        private boolean initialized, compressor, braking, rolling;
        private long runningSince, lastBrake = -100;

        void update(UUID id, Vec3 p, Vec3 pump, double speed, double distance) {
            var view = TrainTraction.monitorView(id);
            if (distance > 40 || view == null || !view.enabled()) {
                initialized = rolling = false;
                return;
            }
            boolean air = view.brakeCylinderKpa() > 20;
            boolean running = view.compressorRunning();
            if (initialized) {
                if (air && !braking && tick-lastBrake > 12) {
                    once("brake_apply",p,.43,1);
                    lastBrake = tick;
                }
                if (rolling && speed < .08) {
                    once("stop",p,.28,1);
                    rolling = false;
                }
                if (running != compressor) {
                    if (pump != null) once(running ? "compressor_start" : "compressor_end",pump,.28,1);
                    runningSince = tick;
                }
            } else {
                runningSince = tick-15;
            }
            initialized = true;
            compressor = running;
            braking = air;
            if (speed > .65) rolling = true;
            if (compressor && pump != null && tick-runningSince >= 15)
                add(id,-2,"compressor_loop",pump,.28,1,pump.distanceTo(ear));
            if (view.gridAvailable())
                add(id,-2,"aux_idle",p,.075*ramp(speed,5,.25),1,distance);
            if (air) add(id,-2,"brake_rub",p,.12*ramp(speed,.08,.8)*ramp(speed,6,3),.91+.05*speed,distance);
        }
    }

    private void apply(Minecraft mc) {
        var sm=mc.getSoundManager();
        candidates.sort(Comparator.comparingDouble(s -> -s.volume()));
        for(int i=0;i<Math.min(candidates.size(),28);i++) {
            Source q=candidates.get(i);
            Moving v=live.get(q.id());
            if(v!=null && (v.isStopped() || (tick-v.started>24 && !sm.isActive(v)))) {
                v.closeVoice();live.remove(q.id());v=null;
            }
            boolean fresh=v==null;
            if(fresh){v=new Moving(q.id().clip());live.put(q.id(),v);v.started=tick;}
            v.seen=tick;
            v.place(q.pos(),q.volume(),q.pitch(),fresh);
            if(fresh)sm.play(v);
        }
        live.values().removeIf(v->{
            if(v.seen==tick || !v.fadeOut())return false;
            v.closeVoice();return true;
        });
    }
    private static boolean riding(Train train, Object entity) {
        return entity instanceof CarriageContraptionEntity car && car.getCarriage() != null
            && train.id.equals(car.getCarriage().train.id);
    }

    private static boolean tracked(Minecraft mc, CarriageContraptionEntity car) {
        return car != null && car.level() == mc.level && !car.isRemoved() && car.getContraption() != null;
    }

    private static boolean inCar(CarriageContraptionEntity car, Vec3 eye) {
        var body = car.getContraption();
        if (!E235Layout.isCar(body)) return false;
        var cabin = new AABB(E235Layout.point(body,-2.67,1.62,-18.20),E235Layout.point(body,2.67,6.30,18.20));
        return cabin.contains(car.toLocalVector(eye, 1));
    }

    private void update(ClientTickEvent.Post e) {
        Minecraft mc=Minecraft.getInstance();
        if(mc.level!=level){clear();level=mc.level;}
        if(mc.level==null || mc.player==null){clear();return;}
        if(mc.isPaused())return;
        tick++;
        while(toggle.clicked()) {
            enabled=!enabled;
            mc.player.displayClientMessage(Component.translatable(enabled?"createrealtrain.audio.on":"createrealtrain.audio.off"),true);
        }
        joints.tick(mc,enabled);
        if(!enabled)passes.clear();
        Vec3 p=mc.gameRenderer.getMainCamera().getPosition();
        passes.prune(tick,p,CreateClient.RAILWAYS.trains.keySet());
        Vec3 movement=ear==null?Vec3.ZERO:p.subtract(ear).scale(20);
        velocity=movement.lengthSqr()<3600?velocity.lerp(movement,.6):Vec3.ZERO;
        ear=p;candidates.clear();
        announcements.update(mc);
        horn.update(mc,ear,velocity);
        DRIVE.clear();STOCK.clear();INSIDE.clear();
        equipment.keySet().retainAll(CreateClient.RAILWAYS.trains.keySet());
        crossings.keySet().removeIf(id -> !CreateClient.RAILWAYS.trains.containsKey(id.train()));
        speeds.keySet().retainAll(CreateClient.RAILWAYS.trains.keySet());
        for(var train:CreateClient.RAILWAYS.trains.values()) {
            if (net.createrealtrain.E5.is(train)) {
                // The dedicated E5 stream provides rolling noise at all speeds, including coasting.
                // Never feed the 320 km/h train to the urban train's 67 m/s observation filter.
                Vec3 eye = mc.cameraEntity != null ? mc.cameraEntity.getEyePosition() : ear;
                boolean aboard = riding(train, ControlsHandler.getContraption())
                    || (mc.cameraEntity != null && riding(train, mc.cameraEntity.getVehicle()));
                if (!aboard) {
                    for (var unit : train.carriages) {
                        var entity = unit.anyAvailableEntity();
                        if (tracked(mc,entity) && entity.position().distanceToSqr(eye) < 40*40 && inCar(entity,eye)) {
                            aboard = true;
                            break;
                        }
                    }
                }
                if (aboard) INSIDE.add(train.id);
                if (enabled) STOCK.put(train.id, 0f);
                continue;
            }
            if (!E235Formation.isE235(train)) continue;
            if (enabled) STOCK.put(train.id, 0f);
            if (train.derailed) continue;
            int count=train.carriages.size();
            // train.speed can be stale on remote clients. Average the visible cars' longitudinal motion.
            double observed=0;int observations=0;
            for(var unit:train.carriages) {
                var view=unit.getDimensionalIfPresent(mc.level.dimension());
                if(view==null || view.leadingAnchor()==null || view.trailingAnchor()==null)continue;
                var entity=unit.anyAvailableEntity();
                if(!tracked(mc,entity) || entity.tickCount<3 || entity.getPrevPositionVec()==null)continue;
                var axis=view.leadingAnchor().subtract(view.trailingAnchor()).normalize();
                double mps=entity.position().subtract(entity.getPrevPositionVec()).dot(axis)*20;
                if(Math.abs(mps)<67){observed+=mps;observations++;}
            }
            if (observations == 0) {
                speeds.remove(train.id);
                continue;
            }
            double signed=observed/observations;
            if(!Double.isFinite(signed) || Math.abs(signed)>68)continue;
            signed=speeds.merge(train.id,signed,(old,current)->Math.abs(current)<.015 ? 0 : old+.32*(current-old));
            // A packet can outlive the last movement. A stopped body must silence both
            // the CTCS motor and the coasting loops, even if that packet still says 120.
            if (signed != 0 && TrainSoundPacket.fresh(train.id)) {
                double speed = TrainSoundPacket.speedMps(train.id);
                if (Double.isFinite(speed) && speed >= 0) {
                    signed = Math.copySign(speed, signed);
                    speeds.put(train.id,signed);
                }
            }
            Vec3 eye = mc.cameraEntity != null ? mc.cameraEntity.getEyePosition() : ear;
            boolean aboard = riding(train, ControlsHandler.getContraption())
                || (mc.cameraEntity != null && riding(train, mc.cameraEntity.getVehicle()));
            double near=Double.POSITIVE_INFINITY, motorNear=Double.POSITIVE_INFINITY;
            Vec3 underfloor = null, pump = null;
            Vec3 front=null,frontTravel=Vec3.ZERO;
            for(int i=0;i<count;i++) {
                var entity=train.carriages.get(i).anyAvailableEntity();
                if (!tracked(mc,entity)) continue;
                if (!aboard && entity.position().distanceToSqr(eye) < 40*40) aboard = inCar(entity,eye);
                var car=train.carriages.get(i).getDimensionalIfPresent(mc.level.dimension());
                if(car==null)continue;
                var a=car.leadingAnchor();var b=car.trailingAnchor();
                if(a==null || b==null)continue;
                Vec3 dir=a.subtract(b).normalize();
                Vec3 delta=ear.subtract(a);
                double axial=Math.clamp(delta.dot(dir),-a.distanceTo(b)-4.,4.);
                Vec3 offset=delta.subtract(dir.scale(axial));
                double dist=Math.hypot(offset.horizontalDistance(),Math.max(0,Math.abs(offset.y-1.7)-1.9));
                if (E235Formation.isE235Motor(train.carriages.get(i))) motorNear=Math.min(motorNear,dist);
                if (dist < 36 && E235Power.compressorCar(train,i)) {
                    Vec3 center = a.lerp(b,.5).add(0,.55,0);
                    if (center.distanceToSqr(ear) < (pump == null ? 36*36 : pump.distanceToSqr(ear))) pump = center;
                }
                if (dist < near) {
                    near = dist;
                    underfloor = a.lerp(b, .5).add(0, .55, 0);
                }
                if((signed>=0 && i==0)||(signed<0 && i==count-1)) {
                    front=(signed>=0?a:b).add(dir.scale(signed>=0?3.6:-3.6)).add(0,1.35,0);
                    frontTravel=dir.scale(signed);
                }
            }
            if (underfloor == null) continue;
            if (aboard) INSIDE.add(train.id);
            var state = equipment.computeIfAbsent(train.id, unused -> new Equipment());
            state.update(train.id, underfloor, pump, Math.abs(signed), near);
            double motorLevel=ramp(Math.abs(signed),.04,.35)*(aboard ? 1 : ramp(motorNear,36,12));
            if (!enabled) {
                DRIVE.put(train.id,motorLevel);
                continue;
            }
            double outside=aboard?0:ramp(near,1.9,4.3);
            STOCK.put(train.id, aboard ? 0f : (float)(1 - outside));
            // Only a tracked leading cab can start a pass. Never synthesize a phantom head from
            // an isolated bogie in the middle of the train.
            // The pass already measures distance to the rail. Applying the nearest
            // bogie's crossfade again mutes it right at the platform edge.
            double pass=count==11 ? passes.handle(train.id,tick,front,frontTravel,ear,aboard?0:1,near,Math.abs(signed)) : 0;
            boolean coasting = TrainSoundPacket.client(train.id).mode() == DriveSoundState.COAST;
            double live=Math.sqrt(1-pass);
            if (coasting) motorLevel*=1-outside*ramp(Math.abs(signed)*3.6,29,57);
            DRIVE.put(train.id,motorLevel*live);
            outside*=live;
            if (near > 58 || Math.abs(signed) < .25 || outside < .005) continue;
            for(int i=0;i<count;i++) {
                var unit=train.carriages.get(i);
                if (!tracked(mc,unit.anyAvailableEntity())) continue;
                var car=unit.getDimensionalIfPresent(mc.level.dimension());
                if(car==null)continue;
                Vec3 a=car.leadingAnchor(),b=car.trailingAnchor();
                if(a==null || b==null)continue;
                Vec3 travel=a.subtract(b).normalize().scale(signed);
                boolean motor=coasting && E235Formation.isE235Motor(unit);
                bogie(train.id,2*i,a,travel,motor,outside);
                bogie(train.id,2*i+1,b,travel,motor,outside);
            }
            if(front!=null) {
                double d=ear.distanceTo(front);
                double rate=effect(front,frontTravel);
                double rush=fast(Math.abs(signed)*3.6);
                if (d<55 && rush>0)
                    crossing(train.id,-1,"nose",front,frontTravel,.63,.54*outside*rush,1);
                add(train.id,-1,"wind",front,.20*outside*rush*attenuation(d),
                    rate,d);
            }
        }
        apply(mc);
    }
}
