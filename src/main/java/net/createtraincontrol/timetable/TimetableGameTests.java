package net.createtraincontrol.timetable;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.timetable.Timetable.*;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimetableGameTests {
    private static Schedule cyclic(String... stops) {
        var schedule=new Schedule();
        schedule.cyclic=true;
        for(String name:stops) {
            var destination=new DestinationInstruction();
            destination.getData().putString("Text",name);
            schedule.entries.add(new ScheduleEntry(destination,List.of()));
        }
        return schedule;
    }

    @GameTest(template="test_empty")
    public static void assignedServiceRetainsItsTimesAndInvalidatesChangedStops(GameTestHelper h) {
        var server=h.getLevel().getServer();
        var train=new Train(UUID.randomUUID(),UUID.randomUUID(),new TrackGraph(),List.of(),List.of(),false,0);
        UUID id=train.id, line=UUID.randomUUID(), category=UUID.randomUUID(), group=UUID.randomUUID();
        String a="West "+id, b="East "+id;
        var schedule=cyclic(a,b,a);
        train.runtime.setSchedule(schedule,false);
        long start=server.overworld().getGameTime()+200;
        Create.RAILWAYS.trains.put(id,train);
        try {
            Timetable.putTag(new Tag(group,"Shared",Map.of(a,"2"),false));
            Timetable.putLine(new Line(line,"Test loop",0xff123456,List.of()));
            Timetable.putCategory(new Category(category,"Rapid",0xff667788));
            Timetable.assign(id,line,category,b);
            Timetable.setTimes(id,start,2400,TimetableCommands.offsets("0:0:8 1:40:55 2:95:100"));
            Timetable.refresh(server);
            h.assertTrue(Timetable.timed(id) && Timetable.line(line).orElseThrow().trainIds().contains(id),
                "Explicit assignment missing");
            h.assertTrue(!Timetable.knownStations().contains(a),
                "Platform metadata without a physical station must not create a route suggestion");
            h.assertTrue(Timetable.visits(a).size()==2 && Timetable.visits(a).getFirst().stop().entryIndex()==0,
                "Two calls at one station must remain separate");
            var stored=Timetable.book.save(new CompoundTag(),server.registryAccess());
            var book=ServiceBook.load(stored,server.registryAccess());
            h.assertTrue(book.plans.get(id).times().get(1).departure()==1100 && book.tags.get(group).platforms().get(a).equals("2")
                && book.assignment(id).category().equals(category) && book.assignment(id).line().equals(line),
                "Saved timetable must preserve offsets, memberships and platform names");
            train.runtime.currentEntry=1;
            Timetable.refresh(server);
            h.assertTrue(Timetable.journey(id).orElseThrow().nextStop().orElseThrow().entryIndex()==2,
                "Mid-loop next stop must precede the first stop of the following lap");
            train.runtime.currentEntry=2;
            Timetable.refresh(server);
            h.assertTrue(Timetable.visits(b).getFirst().stop().scheduled().arrival()==start+2400+800,
                "A previous stop on the loop must be shown at its next visit");
            train.runtime.currentEntry=0;
            Timetable.refresh(server);
            h.assertTrue(Timetable.scheduled(id,0).orElseThrow().departure()==start+2400+160,
                "The first call in the next lap must advance exactly one period");
            train.runtime.schedule.entries.get(1).instruction.getData().putString("Text","Retargeted");
            Timetable.refresh(server);
            h.assertTrue(!Timetable.timed(id) && Timetable.scheduled(id,1).isEmpty() && Timetable.visits(b).isEmpty(),
                "Schedule edits must not inherit the old hold or leave ghost visits");
        } finally {
            Timetable.clearTimes(id);
            Timetable.unassign(id);
            Timetable.removeCategory(category);
            Timetable.removeLine(line);
            Timetable.removeTag(group);
            Create.RAILWAYS.trains.remove(id);
            Timetable.refresh(server);
        }
        h.succeed();
    }
    @GameTest(template="test_empty",batch="crt_transfer_load")
    public static void sixtyFourTrainsAreIndexedOncePerStop(GameTestHelper h) {
        var server=h.getLevel().getServer();
        var graph=new TrackGraph();
        String[] names=new String[30];
        String prefix="Timetable QA "+UUID.randomUUID()+" ";
        for (int n=0;n<names.length;n++) names[n]=prefix+n;
        var trains=new java.util.ArrayList<Train>();
        try {
            for(int i=0;i<64;i++){
                var train=new Train(UUID.randomUUID(),UUID.randomUUID(),graph,List.of(),List.of(),false,0);
                trains.add(train);
                train.runtime.setSchedule(cyclic(names),false);
                train.runtime.currentEntry=i%names.length;
                Create.RAILWAYS.trains.put(train.id,train);
            }
            Timetable.refresh(server);
            for(String name:names){
                var visits=Timetable.visits(name);
                h.assertTrue(visits.size()==64 && visits.stream().map(v->v.train().trainId()).distinct().count()==64,
                    "Every train must have a unique advertised visit at "+name);
                long last=-1;
                for(var v:visits){
                    h.assertTrue(v.journey()==Timetable.journey(v.train().trainId()).orElseThrow(),
                        "Station index must reference the same journey as dispatch");
                    h.assertTrue(last<=v.stop().realtime().arrival(),"Calls must be in predicted arrival order");
                    last=v.stop().realtime().arrival();
                }
            }
            if(Boolean.getBoolean("createtraincontrol.profileTimetable")) {
                long[] ns=new long[100];
                for(int i=-20;i<ns.length;i++){
                    long start=System.nanoTime();
                    Timetable.refresh(server);
                    for(var train:trains) Timetable.visits(names[train.runtime.currentEntry]).size();
                    if(i>=0) ns[i]=System.nanoTime()-start;
                }
                java.util.Arrays.sort(ns);
                com.mojang.logging.LogUtils.getLogger().info(
                    "CRT TIMETABLE 64 trains x 30 stops: snapshot + 64 lookups median {} ms p95 {} ms",ns[49]/1e6,ns[94]/1e6);
            }
        } finally {
            for(var train:trains) Create.RAILWAYS.trains.remove(train.id);
            Timetable.refresh(server);
        }
        h.assertTrue(Timetable.visits(names[0]).isEmpty(),"Removed trains must have no stale departures");
        h.succeed();
    }

}
