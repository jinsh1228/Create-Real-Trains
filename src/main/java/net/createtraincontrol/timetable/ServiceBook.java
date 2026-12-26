package net.createtraincontrol.timetable;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import java.util.*;
import net.createtraincontrol.timetable.Timetable.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** The editable part of the timetable. Keep snapshots, vehicle positions and ETAs out of world saves. */
final class ServiceBook extends SavedData {
    private static final Gson JSON=new GsonBuilder().disableHtmlEscaping().create();
    record Assignment(UUID line,UUID category,String destination) {
        static final Assignment NONE=new Assignment(null,null,"");
    }
    record Plan(long start,int interval,Map<Integer,Times> times,Map<Integer,String> selectors) {}
    private record Data(Map<UUID,Line> lines,Map<UUID,Category> categories,Map<UUID,Tag> stations,
                        Map<UUID,Assignment> assigned,Map<UUID,Plan> plans,Set<String> hiddenStations,Set<String> hiddenTrains) {}
    final Map<UUID,Line> lines=new LinkedHashMap<>();
    final Map<UUID,Category> categories=new LinkedHashMap<>();
    final Map<UUID,Tag> tags=new LinkedHashMap<>();
    final Map<UUID,Assignment> assignments=new HashMap<>();
    final Map<UUID,Plan> plans=new HashMap<>();
    final Set<String> hiddenStations=new HashSet<>(), hiddenTrains=new HashSet<>();
    boolean imported;

    static ServiceBook get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
            new Factory<>(ServiceBook::new,ServiceBook::load),"crt_timetable");
    }
    Assignment assignment(UUID id){return assignments.getOrDefault(id,Assignment.NONE);}
    static Plan plan(Train train,long start,int period,Map<Integer,Times> offsets){
        if (start<0 || period<0 || offsets.isEmpty()) throw new IllegalArgumentException("Invalid timetable origin");
        var entries=train.runtime.schedule.entries;
        var names=new TreeMap<Integer,String>();
        long last=-1;
        for (var e:new TreeMap<>(offsets).entrySet()) {
            int i=e.getKey();
            if (i<0 || i>=entries.size() || !(entries.get(i).instruction instanceof DestinationInstruction d))
                throw new IllegalArgumentException("Unknown stop entry "+i);
            Times t=e.getValue();
            if (!t.isKnown() || t.arrival()<last || t.departure()>Integer.MAX_VALUE || period>0 && t.departure()>period)
                throw new IllegalArgumentException("Non-monotonic time at entry "+i);
            last=t.departure();
            names.put(i,d.getFilter());
        }
        return new Plan(start,period,Map.copyOf(offsets),Map.copyOf(names));
    }
    static ServiceBook load(CompoundTag tag,HolderLookup.Provider lookup) {
        ServiceBook b=new ServiceBook();
        var data=JSON.fromJson(new String(tag.getByteArray("Services"),java.nio.charset.StandardCharsets.UTF_8),Data.class);
        if (data!=null) {
            b.lines.putAll(data.lines);
            b.categories.putAll(data.categories);
            b.tags.putAll(data.stations);
            b.assignments.putAll(data.assigned);
            b.plans.putAll(data.plans);
            b.hiddenStations.addAll(data.hiddenStations);
            b.hiddenTrains.addAll(data.hiddenTrains);
        }
        b.imported=tag.getBoolean("Imported");
        return b;
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider lookup) {
        tag.putBoolean("Imported",imported);
        var data=new Data(lines,categories,tags,assignments,plans,hiddenStations,hiddenTrains);
        tag.putByteArray("Services",JSON.toJson(data).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return tag;
    }
}
