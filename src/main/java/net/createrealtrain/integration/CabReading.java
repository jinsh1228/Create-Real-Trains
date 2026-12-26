package net.createrealtrain.integration;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import net.createrealtrain.E235Formation;
import net.createrealtrain.CabDoors;
import net.createrealtrain.CabProtection;
import net.createrealtrain.platform.PlatformDoors;
import net.createtraincontrol.train.MasconNotch;
import net.createtraincontrol.train.TrainBraking;
import net.createtraincontrol.train.TrainMascon;
import net.createtraincontrol.train.TrainProtection;
import net.createtraincontrol.train.TrainTraction;
import net.minecraft.network.FriendlyByteBuf;

/** A snapshot of real CTCS controls and pneumatic readings for the physical cab only. */
record CabReading(int notch,int flags,int mr,int bc,int voltage,int amps,int pattern,int remaining,
                  int open,int motors,int effort) {
    static final int ACTIVE=1, ATO=2, GUARD=4, BRAKING=8, CUT=16, LOCKED=32, DERAILED=64, STOP=128;
    static final int TASC=256, LINK=512, GATES_CLOSED=1024, BERTH=2048;
    // Carry the section with the cab snapshot. Create can retain older bogey objects on clients.
    static final int SANYO=1<<14, LOW_SPEED=1<<15;
    boolean has(int flag) { return (flags&flag)!=0; }

    // 11-car presets, including early saves with interchangeable intermediate
    // bodies, have three motor pairs. Custom lengths follow the actual bogies.
    static boolean motorPosition(int number,int count,boolean motor) {
        return motor && (count!=11 || number>=2 && number<=9 && number%3!=1);
    }

    static int effort(int notch,boolean intervention,double kmh,boolean powered) {
        if (Math.abs(kmh)<.5 || !powered || notch==MasconNotch.EMERGENCY) return 0;
        return intervention ? -1 : Integer.signum(notch);
    }

    int driveAt(int index) { return (motors&(1<<index))==0 ? 0 : effort; }

    static boolean pilotLit(int open,PlatformDoors.Link link) {
        return open==0 && link!=PlatformDoors.Link.OPEN;
    }

    static int automaticNotch(double power,double rated,boolean slowing,boolean stopping) {
        if (stopping || slowing) return -8;
        return power<=0 || rated<=0 ? 0 : (int)Math.ceil(5*Math.min(1,power/rated));
    }

    static CabReading sample(Train train,CarriageContraptionEntity car,CabLights lights) {
        var state=TrainTraction.state(train);
        var handle=TrainMascon.session(train);
        var nav=train.navigation;
        boolean auto=!train.derailed && handle==null && train.runtime.getSchedule()!=null
            && !train.runtime.completed && !train.runtime.paused;
        boolean active=handle!=null ? car.getControllingPlayer().isPresent() : lights==CabLights.HEAD;
        boolean intervention=state!=null && state.protection.braking();
        boolean cut=TrainMascon.atsCutOut(train);
        boolean guarded=state!=null && state.protection.guarded() && !cut;
        boolean eb=train.derailed || TrainMascon.emergency(train);
        boolean stop=nav.waitingForSignal!=null;
        int notch=0;
        if (eb) notch=MasconNotch.EMERGENCY;
        else if (handle!=null) notch=handle.notch();
        else if (state!=null && (auto || nav.destination!=null))
            notch=automaticNotch(state.mechanicalWatts,state.ratedElectric+state.ratedDiesel,
                intervention || state.brakes.sounding() || TrainBraking.reducing(train.speed,train.targetSpeed),
                Math.abs(train.speed)<.0001 && (train.getCurrentStation()!=null || stop));
        double pattern=guarded ? Math.min(state.protection.pattern(),state.protection.limit()) : Double.POSITIVE_INFINITY;
        // Timetabled trains have a Create/CTCS ceiling before throttle and braking.
        // Keep that permitted speed visible even on a track without a limit sign.
        if (guarded && auto && train.maxSpeed()>0) pattern=Math.min(pattern,train.maxSpeed());
        if (stop && guarded) pattern=Math.min(pattern,TrainProtection.curve(0,
            TrainBraking.planned(train)*TrainProtection.MARGIN,nav.distanceToSignal-TrainProtection.OVERLAP));
        int remaining=nav.destination==null ? -1 : (int)Math.max(0,Math.round(nav.distanceToDestination));
        long now=car.level().getGameTime();
        boolean jRescue = net.createrealtrain.E5Coupling.jRescue(train);
        boolean lowSpeed = jRescue || net.createrealtrain.N700S.batteryRunning(train);
        int open=0,motors=0;
        boolean locking=false;
        for (int i=0;i<Math.min(train.carriages.size(),32);i++) {
            var unit=train.carriages.get(i);
            int count=train.carriages.size();
            if ((!jRescue || i < net.createrealtrain.E5Coupling.J_UNIT)
                    && (net.createrealtrain.Shinkansen.motor(net.createrealtrain.Shinkansen.number(unit))
                    || motorPosition(count-i,count,E235Formation.isE235Motor(unit)))) motors|=1<<i;
            int doors=CabDoors.state(unit,now);
            if (doors==CabDoors.OPEN) open|=1<<i;
            locking|=doors==CabDoors.LOCKING;
        }
        var gates=PlatformDoors.link(train,now);
        boolean locked=!locking && pilotLit(open,gates);
        boolean sanyo = net.createrealtrain.N700S.limit(train)==net.createrealtrain.N700S.SANYO_KMH;
        int flags=(lowSpeed?LOW_SPEED:0)|(sanyo?SANYO:0)|(active?ACTIVE:0)|(auto?ATO:0)|(guarded?GUARD:0)|(intervention?BRAKING:0)
            |(CabProtection.sending(train)?CabProtection.SENDING:0)|(CabProtection.receiving(train)?CabProtection.RECEIVING:0)
            |(cut?CUT:0)|(locked?LOCKED:0)|(train.derailed?DERAILED:0)|(stop?STOP:0)
            |(TrainMascon.tascEnabled(car)?TASC:0)|(gates!=PlatformDoors.Link.NONE?LINK:0)
            |(gates==PlatformDoors.Link.CLOSED?GATES_CLOSED:0)|(train.getCurrentStation()!=null?BERTH:0);
        int volts=state==null ? 0 : (int)Math.round(state.voltage);
        int amps=volts<=0 ? 0 : (int)Math.round((state.electricalWatts-state.brakes.recoveredWatts())/volts);
        return new CabReading(active?notch:0,flags,state==null?0:(int)Math.round(state.air.mainReservoir()),
            state==null?0:(int)Math.round(state.air.brakeCylinder()),volts,amps,
            Double.isFinite(pattern) ? (int)Math.clamp(Math.round(pattern*72),0,999) : -1,remaining,open,
            motors,effort(notch,intervention,train.speed*72,volts>0 && !eb));
    }

    static void write(FriendlyByteBuf buf,CabReading c) {
        buf.writeBoolean(c!=null);
        if (c==null) return;
        buf.writeByte(c.notch).writeShort(c.flags).writeShort(c.mr).writeShort(c.bc);
        buf.writeVarInt(c.voltage); buf.writeVarInt(c.amps); buf.writeShort(c.pattern);
        buf.writeVarInt(c.remaining+1); buf.writeVarInt(c.open);
        buf.writeVarInt(c.motors); buf.writeByte(c.effort);
    }

    static CabReading read(FriendlyByteBuf b) {
        return !b.readBoolean() ? null : new CabReading(b.readByte(),b.readUnsignedShort(),b.readUnsignedShort(),
            b.readUnsignedShort(),b.readVarInt(),b.readVarInt(),b.readShort(),b.readVarInt()-1,b.readVarInt(),
            b.readVarInt(),b.readByte());
    }
}
