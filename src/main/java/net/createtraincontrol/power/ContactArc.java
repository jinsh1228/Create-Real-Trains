package net.createtraincontrol.power;

import com.simibubi.create.content.trains.entity.Train;
import java.util.*;
import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.train.MonorailPower;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.*;

/** A weather-dependent contact-loss model. Rain or darkness alone never causes a flash. */
final class ContactArc {
    private static final DeferredRegister<SoundEvent> SOUNDS =
        DeferredRegister.create(Registries.SOUND_EVENT,CreateTrainControl.MOD_ID);
    static final DeferredHolder<SoundEvent,SoundEvent> TICK = SOUNDS.register("wire_tick",SoundEvent::createVariableRangeEvent);
    static final DeferredHolder<SoundEvent,SoundEvent> ARC = SOUNDS.register("wire_arc",SoundEvent::createVariableRangeEvent);
    static final DeferredHolder<SoundEvent,SoundEvent> TRIP = SOUNDS.register("wire_trip",SoundEvent::createVariableRangeEvent);
    static final DeferredHolder<SoundEvent,SoundEvent> BUZZ = SOUNDS.register("wire_shock",SoundEvent::createVariableRangeEvent);
    static final DeferredHolder<SoundEvent,SoundEvent> SECTION = SOUNDS.register("wire_section",SoundEvent::createVariableRangeEvent);
    static final DeferredHolder<SoundEvent,SoundEvent> FROST = SOUNDS.register("wire_frost",SoundEvent::createVariableRangeEvent);
    private static final Map<Train,Last> LAST = new WeakHashMap<>();
    enum Weather { DRY, RAIN, STORM, SNOW, FROST }

    private static final class Last {
        long time, next, iceAt;
        int remaining;
        LineGrid.Contact node;
        ServerLevel level;
        double amps;
        int car;
    }

    record Flash(Vec3 position, Vec3 velocity, int kind, float power, int seed, int collector, BlockPos mount) implements CustomPacketPayload {
        static final Type<Flash> TYPE = new Type<>(CreateTrainControl.location("collector_arc"));
        static final StreamCodec<RegistryFriendlyByteBuf,Flash> CODEC = StreamCodec.of((buf,p) -> {
            buf.writeVec3(p.position);
            buf.writeVec3(p.velocity);
            buf.writeByte(p.kind);
            buf.writeFloat(p.power);
            buf.writeInt(p.seed);
            buf.writeVarInt(p.collector);
            buf.writeBoolean(p.mount!=null);
            if (p.mount!=null) buf.writeBlockPos(p.mount);
        },buf -> new Flash(buf.readVec3(),buf.readVec3(),buf.readUnsignedByte(),buf.readFloat(),buf.readInt(),buf.readVarInt(),
            buf.readBoolean() ? buf.readBlockPos() : null));
        @Override public Type<Flash> type() { return TYPE; }
    }

    static void register(IEventBus bus) {
        SOUNDS.register(bus);
        bus.addListener((net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent e) ->
            e.registrar("19").playToClient(Flash.TYPE,Flash.CODEC,(flash,ctx) -> ArcRenderer.play(flash)));
    }

    static void clear() { LAST.clear(); }

    static Weather weather(ServerLevel level,BlockPos at,boolean swept) {
        if (!level.hasChunkAt(at) || !level.canSeeSky(at)) return Weather.DRY;
        var climate=level.getBiome(at).value().getPrecipitationAt(at);
        if (climate==Biome.Precipitation.NONE) return Weather.DRY;
        if (climate==Biome.Precipitation.SNOW) {
            if (level.isRaining()) return swept ? Weather.RAIN : Weather.SNOW;
            long clock=Math.floorMod(level.getDayTime(),24000);
            if (!swept && (clock>=20500 || clock<1700)) return Weather.FROST;
        } else if (level.isRaining()) {
            return level.isThundering() ? Weather.STORM : Weather.RAIN;
        }
        return Weather.DRY;
    }

    // Gameplay probabilities per visited contact, not measured field incidence.
    static double chance(double speed,double amps,Weather weather,boolean transition) {
        if (!Double.isFinite(amps) || !Double.isFinite(speed) || amps<28 || speed<.018) return 0;
        double energy=Math.clamp(amps/450,.03,1.6);
        double velocity=Math.clamp(speed/1.66,.05,1.35);
        double film=switch(weather) {
            case DRY -> .00014;
            case RAIN -> .00054;
            case STORM -> .0016;
            case SNOW -> .008;
            case FROST -> .018;
        };
        return Math.min(.42,energy*(film*(.4+velocity*velocity)+(transition ? .12 : 0)));
    }

    static int soundKind(Weather weather,boolean transition,float intensity) {
        if (weather==Weather.SNOW || weather==Weather.FROST) return 5;
        if (transition) return 4;
        return intensity>.56 ? 1 : 0;
    }

    static boolean continuousContact(double speed, double distanceSquared) {
        // At 320 km/h the shoe advances 4.44 blocks per tick, rounded to neighbouring wire samples.
        double limit = Math.clamp(Math.abs(speed) + 1.5, 4, 6);
        return distanceSquared < limit * limit;
    }

    static void sample(Train train,RailPower.Pickup pick,double kw) {
        if (pick==null || pick.voltage()<=0 || train.derailed
                || MonorailPower.isMonorail(train.carriages.get(pick.car()).getLeadingPoint().edge)) {
            LAST.remove(train);
            return;
        }
        var level=pick.level();
        var node=pick.node();
        long now=level.getGameTime();
        var last=LAST.computeIfAbsent(train,ignored -> new Last());
        boolean same=last.level==level && last.car==pick.car() && now-last.time<=3 && last.node!=null;
        double speed=Math.abs(train.speed), amps=Math.abs(kw)*1000/pick.voltage();
        // The film can survive one loss of contact. Recheck actual current, wire and weather
        // before each following group. Never extrapolate a long flash across a tunnel or stop.
        if (!same || speed<.018 || amps<28) last.remaining=0;
        if (last.remaining>0 && now>=last.iceAt) {
            Weather ice=weather(level,BlockPos.containing(node.wire),false);
            if (ice==Weather.SNOW || ice==Weather.FROST) {
                collector(train,pick,5,(float)Math.clamp(.45+amps/980,.48,1));
                last.remaining--;
                last.iceAt=now+12;
            } else last.remaining=0;
        }
        if ((!same || last.node!=node) && speed>.018 && level.hasChunkAt(node.pos)) {
            boolean swept=node.swept!=Long.MIN_VALUE && now-node.swept < 20*90;
            node.swept=now;
            if (now>=last.next && amps>=28) {
                boolean transition=same && last.amps>=28 && continuousContact(speed, last.node.point.distanceToSqr(node.point)) &&
                    (node.boundary || last.node.feed!=node.feed || Math.abs(last.node.height-node.height)>.15);
                Weather weather=weather(level,BlockPos.containing(node.wire),swept);
                if (level.random.nextDouble()<chance(speed,amps,weather,transition)) {
                    float intensity=(float)Math.clamp(.19+amps/1100+(transition ? .16 : 0),.2,1);
                    int kind=soundKind(weather,transition,intensity);
                    collector(train,pick,kind,intensity);
                    if (kind==5 && level.random.nextFloat()<.55f) {
                        last.remaining=3;
                        last.iceAt=now+25;
                        last.next=now+66+level.random.nextInt(15);
                    } else last.next=now+(kind==5 ? 18 : 8)+level.random.nextInt(15);
                }
            }
        }
        last.level=level;
        last.time=now;
        last.node=node;
        last.car=pick.car();
        last.amps=amps;
    }

    private static Vec3 motion(Train train,int index) {
        var car=train.carriages.get(index);
        if (car.leadingBogey()==null || car.trailingBogey()==null) return Vec3.ZERO;
        var front=car.leadingBogey().getAnchorPosition();
        var rear=car.trailingBogey().getAnchorPosition();
        if (front==null || rear==null) return Vec3.ZERO;
        return front.subtract(rear).normalize().scale(Math.clamp(train.speed, -5, 5));
    }

    static void emit(ServerLevel level,Vec3 point,Vec3 motion,int kind,float power) {
        send(level,point,motion,kind,power,0,null);
    }

    static void collector(Train train,RailPower.Pickup p,int kind,float power) {
        var car=train.carriages.get(p.car()).getDimensionalIfPresent(p.level().dimension());
        var entity=car==null ? null : car.entity.get();
        send(p.level(),p.contactPoint(train),motion(train,p.car()),kind,power,entity==null ? 0 : entity.getId(),p.customPos());
    }

    private static void send(ServerLevel level,Vec3 point,Vec3 motion,int kind,float power,int collector,BlockPos mount) {
        var flash=new Flash(point,motion,kind,power,level.random.nextInt(),collector,mount);
        for (var player:level.players()) {
            if (player.position().distanceToSqr(point)<96*96) PacketDistributor.sendToPlayer(player,flash);
        }
    }
    private ContactArc() {}
}
