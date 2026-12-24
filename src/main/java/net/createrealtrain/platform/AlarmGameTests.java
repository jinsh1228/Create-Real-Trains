package net.createrealtrain.platform;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import com.simibubi.create.content.trains.track.TrackMaterial;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.UUID;
import net.createtraincontrol.train.TrainMascon;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class AlarmGameTests {
    @GameTest(template="rail_yard", batch="platform_scout")
    public static void unscheduledTrainChecksTrackDirection(GameTestHelper h) {
        var world=h.getLevel();
        var graph=new TrackGraph();
        var start=Vec3.atCenterOf(h.absolutePos(new BlockPos(3,24,5)));
        var up=new Vec3(0,1,0);
        var a=new TrackNodeLocation.DiscoveredLocation(world,start).withNormal(up).materialA(TrackMaterial.ANDESITE);
        var b=new TrackNodeLocation.DiscoveredLocation(world,start.add(0,0,120)).withNormal(up).materialA(TrackMaterial.ANDESITE);
        graph.createNodeIfAbsent(a);
        graph.createNodeIfAbsent(b);
        graph.connectNodes(world,a,b,null);
        var station=EdgePointType.STATION.create();
        station.setId(UUID.randomUUID());
        station.setLocation(net.createmod.catnip.data.Couple.create(a,b),90);
        graph.addPoint(EdgePointType.STATION,station);
        var bogey=new CarriageBogey(AllBlocks.SMALL_BOGEY.get(),false,new CompoundTag());
        var car=new Carriage(bogey,null,0);
        var train=new Train(UUID.randomUUID(),UUID.randomUUID(),graph,List.of(car),List.of(),true,0);
        for (var point:List.of(car.getLeadingPoint(),car.getTrailingPoint())) {
            point.node1=graph.locateNode(a);
            point.node2=graph.locateNode(b);
            point.edge=graph.getConnectionsFrom(point.node1).get(point.node2);
            point.position=25;
        }
        var alarm=java.util.Set.of(station.id);
        train.speed=.65;
        h.assertTrue(station.id.equals(PlatformBrake.ahead(train,alarm)),"manual approach finds station on the track");
        h.assertTrue(car.getLeadingPoint().position==25,"survey must not move a wheel");
        train.speed=-.65;
        h.assertTrue(PlatformBrake.ahead(train,alarm)==null,"moving away must not trigger");
        car.getTrailingPoint().position=105;
        h.assertTrue(PlatformBrake.ahead(train,alarm)==null,"wrong face of the station must not trigger");
        h.succeed();
    }

    @GameTest(template="rail_yard", batch="platform_sos", timeoutTicks=90)
    public static void platformAlarmCircuit(GameTestHelper h) {
        var world=h.getLevel();
        var pos=h.absolutePos(new BlockPos(4,6,8));
        var other=pos.east(3);
        var lens=pos.east(6);
        world.setBlockAndUpdate(pos,PlatformAlarm.BUTTON.get().defaultBlockState());
        world.setBlockAndUpdate(other,PlatformAlarm.BUTTON.get().defaultBlockState());
        world.setBlockAndUpdate(lens,PlatformAlarm.SIGNAL.get().defaultBlockState());
        var a=(AlarmUnit)world.getBlockEntity(pos);
        var b=(AlarmUnit)world.getBlockEntity(other);
        var lamp=(AlarmUnit)world.getBlockEntity(lens);
        var id=UUID.randomUUID();
        h.assertTrue(a.bind(world,id) && b.bind(world,id) && lamp.bind(world,id),"bind both buttons and signal");
        world.setBlockAndUpdate(pos.south(),Blocks.REDSTONE_BLOCK.defaultBlockState());
        world.removeBlock(pos.south(),false);
        lamp.tick(world);
        h.assertTrue(AlarmState.stations().contains(id),"rear pulse must latch");
        h.assertTrue(world.getSignal(pos,Direction.SOUTH)==15 && world.getSignal(pos,Direction.NORTH)==0,"front output only");
        h.assertTrue(world.getBlockState(lens).getValue(AlarmBlock.ACTIVE),"signal on");
        h.assertTrue(!a.bind(world,UUID.randomUUID()),"cannot reassign active button");
        var saved=AlarmState.get(world.getServer()).save(new CompoundTag(),world.registryAccess());
        var first=world.getBlockState(lens).getValue(AlarmBlock.LIT);
        h.runAfterDelay(12,()->{
            lamp.tick(world);
            h.assertTrue(first!=world.getBlockState(lens).getValue(AlarmBlock.LIT),"12 tick flash");
            h.assertTrue(world.getBlockState(lens).getValue(AlarmBlock.ACTIVE),"continuous buzzer between flashes");
            AlarmState.load(saved,world.registryAccess()).publish();
            h.assertTrue(AlarmState.stations().contains(id),"alarm survives world save");
            b.latch(world,true);
            a.latch(world,false);
            h.assertTrue(AlarmState.stations().contains(id),"other button keeps alarm active");
            world.removeBlock(other,false);
            lamp.tick(world);
            h.assertTrue(!AlarmState.stations().contains(id) && !world.getBlockState(lens).getValue(AlarmBlock.ACTIVE),"last reset stops signal");
            h.succeed();
        });
    }

    @GameTest(template="rail_yard", batch="platform_brake")
    public static void platformAlarmBrakesOnlyBoundStation(GameTestHelper h) {
        var world=h.getLevel();
        var pos=h.absolutePos(new BlockPos(4,6,8));
        var station=EdgePointType.STATION.create();
        var neighbor=EdgePointType.STATION.create();
        station.setId(UUID.randomUUID());
        neighbor.setId(UUID.randomUUID());
        station.name=neighbor.name="Same name";
        var graph=new TrackGraph(UUID.randomUUID());
        var bogey=new CarriageBogey(AllBlocks.SMALL_BOGEY.get(),false,new CompoundTag());
        var car=new Carriage(bogey,null,0);
        var train=new Train(UUID.randomUUID(),UUID.randomUUID(),graph,List.of(car),List.of(),true,0);
        var data=AlarmState.get(world.getServer());
        data.set(world,pos,station.id);
        try {
            h.assertTrue(PlatformBrake.stationAlarm(station.id) && !PlatformBrake.stationAlarm(neighbor.id),
                "Only the bound platform holds its inbound announcements, even before the train enters braking range");
            train.speed=1;
            train.navigation.distanceToDestination=90;
            train.navigation.destination=neighbor;
            PlatformBrake.survey(train);
            h.assertTrue(!PlatformBrake.active(train),"same name on a different platform must be unaffected");
            train.navigation.destination=station;
            train.navigation.distanceToDestination=4000;
            PlatformBrake.survey(train);
            h.assertTrue(!PlatformBrake.active(train),"distant train stays in service");
            train.navigation.distanceToDestination=160;
            PlatformBrake.survey(train);
            h.assertTrue(PlatformBrake.active(train) && TrainMascon.emergency(train),"emergency input reaches CTCS");
            for (int tick=0;tick<380;tick++) {
                double before=train.speed;
                train.speed+=.002;
                PlatformBrake.apply(train,before);
                h.assertTrue(train.speed>=0 && train.speed<=before,"never accelerate or reverse during emergency braking");
            }
            h.assertTrue(train.speed==0 && train.targetSpeed==0,"held stationary under power");
            data.set(world,pos,null);
            PlatformBrake.survey(train);
            h.assertTrue(!PlatformBrake.stationAlarm(station.id),"Last reset permits fresh inbound announcements");
            h.assertTrue(!PlatformBrake.active(train) && !TrainMascon.emergency(train),"last reset releases emergency demand");
            train.navigation.destinationBehindTrain=true;
            train.speed=-.8;
            data.set(world,pos,station.id);
            PlatformBrake.survey(train);
            PlatformBrake.apply(train,-.8);
            h.assertTrue(train.speed>-.8 && train.speed<0,"reverse approach brakes in travel direction");
            h.succeed();
        } finally {
            data.set(world,pos,null);
            PlatformBrake.survey(train);
        }
    }
}
