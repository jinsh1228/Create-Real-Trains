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
}
