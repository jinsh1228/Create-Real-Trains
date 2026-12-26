package net.createrealtrain.integration;

import net.createtraincontrol.power.DevWires;
import net.createtraincontrol.power.RailPower;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.Create;
import com.simibubi.create.content.decoration.slidingDoor.DoorControl;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.TrackGraphHelper;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.destination.ChangeThrottleInstruction;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import net.createrealtrain.E235Formation;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E235Power;
import net.createrealtrain.E235TestPower;
import net.createrealtrain.YamanoteTrainQa;
import net.createrealtrain.platform.PlatformDoors;
import net.createrealtrain.platform.YamanoteGateQa;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/** A single-track, bidirectional Yamanote test railway. Coordinates along the alignment are metres. */
public final class YamanoteLineQa {
    private enum Phase { TRACK, POWER, FORMATION, GATES, STATIONS, READY }
    private record Stop(String name,int z,Direction arrival,int throttle,String destination) {}
    private static final List<Stop> STOPS = List.of(
        new Stop("西日暮里",0,Direction.NORTH,73,"西日暮里行"),
        new Stop("田端（駒込方面）",800,Direction.SOUTH,73,"田端・駒込方面"),
        new Stop("駒込",2400,Direction.SOUTH,100,"駒込行"),
        new Stop("田端（西日暮里方面）",800,Direction.NORTH,100,"田端・西日暮里方面")
    );
    private static final int[] PLATFORMS = {0,800,2400};
    private static final int CARS = 11, PITCH = E235Layout.CAR_PITCH, DISPATCH = 400;
    private static final int RAIL_X = 8, RAIL_Y = -60, FIRST = -176, LAST = 2576;
    private static final int LINE_VOLTAGE = 1500;
    private static final int ACTIVE_CHUNK_X = Math.floorDiv(RAIL_X,16);
    private final ServerLevel level;
    private final ServerPlayer owner;
    private Phase phase = Phase.TRACK;
    private int nextZ = FIRST, cars, gates, waitTicks;
    private final List<BlockPos> substations = new ArrayList<>();
    private Train train;

    public YamanoteLineQa(ServerLevel level, ServerPlayer owner) {
        this.level=level;
        this.owner=owner;
        level.setDefaultSpawnPos(new BlockPos(14,RAIL_Y+2,-132),90);
        level.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(0,level.getServer());
        level.setDayTime(4000);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,level.getServer());
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,level.getServer());
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false,level.getServer());
    }

    public Train train() { return train; }
    public String[] itinerary() { return STOPS.stream().map(Stop::name).toArray(String[]::new); }

    private static int wireHeight(int z) {
        return Boolean.getBoolean("createrealtrain.audioQa") && z >= 1230 && z <= 1370 ? 7 : 6;
    }

    public void verifyGrid() {
        DevWires.verifyLine(level, new BlockPos(RAIL_X, RAIL_Y, FIRST), LAST, YamanoteLineQa::wireHeight, LINE_VOLTAGE, 8);
    }

    public List<BlockPos> platform(String name) {
        int z = STOPS.stream().filter(stop -> stop.name().equals(name) || name.equals("田端") && stop.z()==800)
            .findFirst().orElseThrow().z();
        var banks = new ArrayList<BlockPos>(CARS);
        for (int i=0;i<CARS;i++) banks.add(anchor(z,i));
        return List.copyOf(banks);
    }

    private static BlockPos anchor(int stationZ,int car) {
        return new BlockPos(RAIL_X+2,RAIL_Y+2,stationZ+(CARS/2-car)*PITCH);
    }

    /** Called on the server thread; distribute world generation, native rail graph updates and entity assembly. */
    public boolean build() {
        switch (phase) {
            case TRACK -> {
                int limit = Math.min(nextZ+16,LAST+1);
                while (nextZ<limit) buildSlice(nextZ++);
                if (nextZ>LAST) phase=Phase.POWER;
            }
            case POWER -> {
                if (substations.isEmpty()) {
                    wireLine();
                    verifyGrid();
                    LoggerFactory.getLogger("E235-Line").info("Laid {} m of track, electrified track and three 11-car platforms",LAST-FIRST);
                }
                if (++waitTicks<=5) return false;
                var point = new BlockPos(RAIL_X,RAIL_Y,DISPATCH+PITCH*5);
                if (substations.stream().allMatch(b -> E235TestPower.voltage(level,b,LINE_VOLTAGE))
                        && TrackGraphHelper.getGraphLocationAt(level,point,Direction.AxisDirection.POSITIVE,new Vec3(0,0,-1))!=null) {
                    phase=Phase.FORMATION;
                    waitTicks=0;
                } else if (waitTicks>500) throw new IllegalStateException("Substation or main line track graph did not initialize");
            }
            case FORMATION -> {
                int z = DISPATCH+(CARS/2-cars)*PITCH;
                var previous = train==null ? null : train.carriages.getLast();
                YamanoteTrainQa.place(level,owner,new BlockPos(RAIL_X,RAIL_Y,z),cars>0 && cars<CARS-1,previous);
                if (train==null) {
                    train=Create.RAILWAYS.trains.values().stream()
                        .filter(t -> E235Formation.isStock(t) && owner.getUUID().equals(t.owner))
                        .findFirst().orElseThrow();
                    train.name=Component.literal("山手線 E235系 トウ12編成");
                }
                if (train.carriages.size()!=++cars) throw new IllegalStateException("Dispatched " + train.carriages.size() + " cars at " + z);
                if (cars==CARS) phase=Phase.GATES;
            }
            case GATES -> {
                int carIndex=gates%CARS;
                var entity=train.carriages.get(carIndex).anyAvailableEntity();
                if (entity==null || entity.getContraption()==null || !E235Power.energized(train)) {
                    if (++waitTicks>600) {
                        long raised = java.util.stream.IntStream.range(0, train.carriages.size())
                            .filter(i -> E235Power.raised(train, i)).count();
                        throw new IllegalStateException("Line power or entity unavailable: car=" + carIndex + " entity=" + entity
                            + " contraption=" + (entity != null && entity.getContraption() != null)
                            + " voltage=" + RailPower.voltage(train) + " wired=" + RailPower.wired(train)
                            + " raised=" + raised);
                    }
                    return false;
                }
                waitTicks=0;
                YamanoteGateQa.install(owner,anchor(PLATFORMS[gates/CARS],carIndex),entity);
                if (++gates==CARS*PLATFORMS.length) phase=Phase.STATIONS;
            }
            case STATIONS -> {
                var consistEnd=train.carriages.getFirst();
                var car=consistEnd.anyAvailableEntity();
                var center=car.toGlobalVector(E235Layout.center(car.getContraption()),1);
                int axle=(int)Math.round(consistEnd.getLeadingPoint().getPosition(train.graph).z-center.z);
                if (axle<=0 || axle>16) throw new IllegalStateException("Wrong outward cab reference axle " + axle);
                var entries=new ArrayList<ScheduleEntry>();
                for (var stop:STOPS) {
                    int lead=stop.z()+stop.arrival().getStepZ()*(PITCH*(CARS/2)+axle);
                    var rail=new BlockPos(RAIL_X,RAIL_Y,lead);
                    var stationPos=rail.west(3).above();
                    TrialLineQa.station(level,rail,stationPos,stop.arrival(),stop.name());
                    // Every platform on the original trial line is at x=10, east of the track at x=8.
                    var station=(StationBlockEntity)level.getBlockEntity(stationPos);
                    station.doorControls.mode=DoorControl.EAST;
                    station.notifyUpdate();
                    entries.add(TrialLineQa.title(stop.destination()));
                    var throttle=new ChangeThrottleInstruction();
                    throttle.getData().putInt("Value",stop.throttle());
                    entries.add(new ScheduleEntry(throttle,List.of()));
                    entries.add(TrialLineQa.entry(stop.name(),24));
                }
                if (!train.doubleEnded || !train.hasForwardConductor() || !train.hasBackwardConductor())
                    throw new IllegalStateException("Missing operating cab in 11-car consist");
                YamanoteTractionQa.limit(level,train);
                train.runtime.setSchedule(new Schedule(entries,true,0),false);
                Create.RAILWAYS.markTracksDirty();
                LoggerFactory.getLogger("E235-Line").info("11-car autonomous service ready: {}",java.util.Arrays.toString(itinerary()));
                phase=Phase.READY;
            }
            case READY -> { return true; }
        }
        return phase==Phase.READY;
    }

    private void wireLine() {
        int feedZ = FIRST + 18 * 69;
        substations.add(E235TestPower.build(level, new BlockPos(RAIL_X, RAIL_Y, feedZ), FIRST - feedZ, LAST - feedZ,
            true, YamanoteLineQa::wireHeight));
        for (int support : new int[] {6, 27, 48, 90, 111, 132, 151}) {
            var rail = new BlockPos(RAIL_X, RAIL_Y, FIRST + 18 * support);
            substations.add(E235TestPower.build(level, rail, 0, 0, true, YamanoteLineQa::wireHeight));
        }
        for (var source : substations) {
            level.setChunkForced(Math.floorDiv(source.getX(), 16), Math.floorDiv(source.getZ(), 16), true);
        }
    }

    private void buildSlice(int z) {
        // Retain the native train entities, moving collectors, station BEs and gate interlocks in solo saves.
        if (z==FIRST || Math.floorMod(z,16)==0) level.setChunkForced(ACTIVE_CHUNK_X,Math.floorDiv(z,16),true);
        var at=new BlockPos(RAIL_X,RAIL_Y,z);
        level.setBlockAndUpdate(at.below(),Blocks.GRAVEL.defaultBlockState());
        level.setBlockAndUpdate(at,AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE,TrackShape.ZO));
        for (int station:PLATFORMS) {
            if (Math.abs(z-station)>144) continue;
            var side=BlockStateProperties.HORIZONTAL_FACING;
            for (int x=10;x<=16;x++) {
                var deck=new BlockPos(x,RAIL_Y+1,z);
                level.setBlock(deck.below(),Blocks.STONE_BRICKS.defaultBlockState(),2);
                level.setBlock(deck,x==10 ? PlatformDoors.EDGE.get().defaultBlockState().setValue(side,Direction.WEST)
                    : Blocks.SMOOTH_STONE.defaultBlockState(),2);
                if (x==11) level.setBlock(deck.above(),PlatformDoors.TACTILE.get().defaultBlockState().setValue(side,Direction.WEST),2);
            }
        }
        YamanoteSceneryQa.slice(level,z);
    }
}
