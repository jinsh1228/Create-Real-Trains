package net.createrealtrain.integration;

import com.mojang.authlib.GameProfile;
import com.simibubi.create.content.trains.entity.Train;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E235Power;
import net.createrealtrain.platform.PlatformDoors;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** Opt-in dedicated map creation and a full round trip on the persisted Create schedule. */
@EventBusSubscriber(modid = "createrealtrain")
public final class YamanoteMapQa {
    private static final Logger LOG = LoggerFactory.getLogger("Yamanote-Map");
    private static final UUID MAP_OWNER = UUID.fromString("c0118fef-8e8f-564f-8d1f-f726bb937d74");
    private static YamanoteLineQa line;
    private static boolean built, finished;
    private static long started, lastStopTick;
    private static int stops;
    private static String dockedAt;
    private static double peak, maxLong, maxShort;
    private static double previousSpeed, peakAcceleration;
    private static int direction, deadTicks;

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (!Boolean.getBoolean("createrealtrain.yamanoteMap") || finished) return;
        var server = event.getServer();
        var level = server.overworld();
        long now = level.getGameTime();
        try {
            if (line == null) {
                var owner = FakePlayerFactory.get(level,new GameProfile(MAP_OWNER,"E235Debug"));
                owner.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
                line = new YamanoteLineQa(level,owner);
                started = now;
                LOG.info("Building the Yamanote trial in {}",level.dimension().location());
            }
            if (!built) {
                if (now - started > 24000) throw new IllegalStateException("Map construction timed out");
                if (!line.build()) return;
                built = true;
                lastStopTick = now;
                server.tickRateManager().setTickRate(100);
                LOG.info("Running accelerated simulation with normal train physics");
            }
            run(level,now);
        } catch (Exception e) {
            LOG.error("YAMANOTE MAP FAILED at tick {}",now,e);
            finished = true;
            server.tickRateManager().setTickRate(20);
            server.halt(false);
        }
    }

    private static void run(ServerLevel level,long now) {
        Train train = line.train();
        if (train.derailed || train.carriages.size() != 11 || train.graph == null)
            throw new IllegalStateException("Invalid assembled train: " + train.carriages.size());
        var station = train.getCurrentStation();
        String here = station == null ? null : station.name;
        double kmh = Math.abs(train.speed) * 72;
        peakAcceleration = Math.max(peakAcceleration,(kmh-previousSpeed)*20);
        previousSpeed = kmh;
        if (here == null && kmh < .01 && train.navigation.destination != null && !E235Power.energized(train)) {
            if (++deadTicks > 500) throw new IllegalStateException("Stopped without overhead power at "
                + train.carriages.getFirst().getLeadingPoint().getPosition(train.graph));
        } else deadTicks = 0;
        if (now % 400 == 0) LOG.info("Running tick={} stop={} state={} v={} target={} max={} z={} power={}",
            now,here,train.runtime.state,rounded(kmh),rounded(train.targetSpeed*72),rounded(train.maxSpeed()*72),
            train.carriages.getFirst().getLeadingPoint().getPosition(train.graph).z,E235Power.energized(train));
        if (now-lastStopTick>9500) throw new IllegalStateException("Timed out approaching " + nextStop() + " at " + here);
        if (kmh > .1) {
            if (dockedAt != null) {
                verifyClosed(level,train,line.platform(dockedAt));
                dockedAt = null;
            }
            if (kmh > 90.15) throw new IllegalStateException("Exceeded route maximum: " + kmh);
            peak = Math.max(peak,kmh);
            direction = train.speed > 0 ? 1 : -1;
        }
        if (dockedAt != null || here == null || kmh > .001 || !here.equals(nextStop())) return;
        if (now % 4 != 0 || !openAndAligned(level,train,line.platform(here))) return;
        LOG.info("Verified stop {} (index {}): 44/44 open and aligned, opposite 44/44 closed, approach peak {} km/h, signed direction {}, {} ticks",
            here,stops,rounded(peak),direction,now-lastStopTick);
        if (stops > 0) {
            boolean longLeg = here.equals("駒込") || nextStop(-1).equals("駒込");
            if (longLeg && (peak < 87 || peak > 90.15) || !longLeg && (peak < 63 || peak > 66.0))
                throw new IllegalStateException("Incorrect in-service speed to " + here + ": " + peak + " km/h");
            if (longLeg) maxLong=Math.max(maxLong,peak); else maxShort=Math.max(maxShort,peak);
        }
        dockedAt=here;
        lastStopTick=now;
        peak=0;
        stops++;
        if (stops <= line.itinerary().length) return;
        if (maxLong < 87 || maxShort < 50) throw new IllegalStateException("Service speed not reached: "+maxShort+" / "+maxLong);
        line.verifyGrid();
        level.getServer().tickRateManager().setTickRate(20);
        finished=true;
        LOG.info("YAMANOTE MAP PASS: 11 cars, a complete 4800 m round trip, 44 linked openings at each call; short-leg maximum {} km/h, long-leg maximum {} km/h, maximum measured acceleration {} km/h/s",rounded(maxShort),rounded(maxLong),rounded(peakAcceleration));
        level.getServer().saveEverything(false,true,true);
        level.getServer().halt(false);
    }

    private static String nextStop() { return nextStop(0); }
    private static String nextStop(int offset) {
        String[] names = line.itinerary();
        return names[Math.floorMod(stops+offset,names.length)];
    }

    private static double rounded(double n) { return Math.round(n*10)/10d; }

    private static boolean openAndAligned(ServerLevel level,Train train,List<BlockPos> gates) {
        if (gates.size()!=11 || new HashSet<>(gates).size()!=11)
            throw new IllegalStateException("Expected eleven distinct platform door banks");
        var used = new HashSet<BlockPos>();
        for (var carriage : train.carriages) {
            var car = carriage.anyAvailableEntity();
            if (car==null || car.getContraption()==null) return false;
            var c=car.getContraption();
            Vec3 centre=car.toGlobalVector(E235Layout.center(c),1);
            var bank=gates.stream().min(java.util.Comparator.comparingDouble(b->b.getCenter().distanceToSqr(centre))).orElseThrow();
            if (!used.add(bank)) return false;
            var right=car.applyRotation(new Vec3(1,0,0),1);
            int side=right.dot(bank.getCenter().subtract(centre))>0 ? 4 : 0;
            for (int i=0;i<4;i++) {
                if (!E235Layout.doorOpen(c,side+i) || E235Layout.doorOpen(c,(side+i+4)%8)) return false;
                if (!PlatformDoors.isOpen(level,bank,i) || obstructed(level,bank,i)) return false;
                var goal=PlatformDoors.openingCenter(level,bank,i);
                boolean aligned=false;
                for (int j=0;j<4;j++) {
                    var center=car.toGlobalVector(E235Layout.point(c,side==0 ? -3 : 3,2,E235Layout.passengerDoorZ(c,j)),1);
                    if (Math.abs(goal.z-center.z)<.46) aligned=true;
                }
                if (!aligned) return false;
            }
        }
        return true;
    }

    private static void verifyClosed(ServerLevel level,Train train,List<BlockPos> banks) {
        for (var bank:banks) for (int i=0;i<4;i++)
            if (PlatformDoors.isOpen(level,bank,i) || !obstructed(level,bank,i))
                throw new IllegalStateException("Departed with an open platform gate at "+bank+" / "+i);
        for (var car:train.carriages) {
            var entity=car.anyAvailableEntity();
            if (entity==null) throw new IllegalStateException("Missing carriage at departure");
            for(int i=0;i<8;i++) if (E235Layout.doorOpen(entity.getContraption(),i))
                throw new IllegalStateException("Departed with an open passenger door");
        }
    }

    private static boolean obstructed(ServerLevel level,BlockPos root,int opening) {
        var p=PlatformDoors.openingCenter(level,root,opening).add(0,.9,0);
        var cell=BlockPos.containing(p);
        var axis=level.getBlockState(root).getValue(BlockStateProperties.HORIZONTAL_FACING);
        var across=Vec3.atLowerCornerOf(axis.getClockWise().getNormal()).scale(.45);
        return level.getBlockState(cell).getCollisionShape(level,cell).clip(p.subtract(across),p.add(across),cell)!=null;
    }
}
