package net.createtraincontrol.timetable;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.EdgePointType;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** One server-side service clock and indexed snapshot shared by operations, PA and LCDs.
 * All event times are in monotonic world game ticks. Daylight affects clock formatting only. */
public final class Timetable {
    public record Line(UUID id,String name,int color,List<UUID> trainIds) {
        public static final Line NONE=new Line(null,"",0,List.of());
        public Line {trainIds=List.copyOf(trainIds);}
        public boolean isKnown(){return id!=null;}
    }
    public record Category(UUID id,String name,int color) {
        public static final Category NONE=new Category(null,"",0);
        public boolean isKnown(){return id!=null;}
    }
    public record Station(String name,String displayName,UUID tagId,String platform,boolean hidden) {
        public static final Station NONE=new Station("","",null,"",false);
        public static Station of(String raw) {return station(raw);}
        public boolean isKnown(){return !name.isBlank();}
        public boolean hasTag(){return tagId!=null;}
    }
    public record Tag(UUID id,String name,Map<String,String> platforms,boolean hidden) {
        public Tag {platforms=Map.copyOf(platforms);}
    }
    public enum Status { AT_STATION, EN_ROUTE, WAITING_FOR_SIGNAL, STALLED, IDLE }
    public record Position(Vec3 position,ResourceLocation dimension,Set<ResourceLocation> dimensions,
                           double speed,double distanceToNextStop) {}
    public record TrainView(UUID trainId,String trainName,int carriageCount,Line line,Category category,
                            Station destination,Station currentStation,boolean atStation,Position position,
                            long delay,boolean cancelled,String cause,UUID ownerId,Status status) {
        public boolean hasLine(){return line.isKnown();}
        public boolean hasCategory(){return category.isKnown();}
        public boolean isOperating(){return !cancelled && status!=Status.IDLE;}
    }
    public enum State { PASSED, CURRENT, UPCOMING }
    public record Times(long arrival,long departure) {
        public static final Times UNKNOWN=new Times(-1,-1);
        public boolean isKnown(){return arrival>=0 && departure>=arrival;}
        Times shift(long ticks){return new Times(arrival+ticks,departure+ticks);}
    }
    public record Stop(int entryIndex,String stationFilter,Station station,Station scheduledStation,Times realtime,
                       Times scheduled,int legDurationTicks,State state,Line line,Category category,Station destination) {}
    public record Journey(boolean cyclic,List<Stop> stops) {
        public Journey {stops=List.copyOf(stops);}
        public Optional<Stop> currentStop(){return stops.stream().filter(s->s.state()==State.CURRENT).findFirst();}
        public Optional<Stop> nextStop(){
            // The list stays in schedule order for the controller. An earlier entry
            // in a cyclic schedule may already be projected into the following lap.
            int start=0;
            for (int i=0;i<stops.size();i++) if (stops.get(i).state==State.CURRENT) {start=i+1;break;}
            for (int i=0;i<stops.size();i++) {
                int index=start+i;
                if (index>=stops.size() && !cyclic) break;
                Stop stop=stops.get(index%stops.size());
                if (stop.state==State.UPCOMING) return Optional.of(stop);
            }
            return Optional.empty();
        }
    }
    public record Visit(TrainView train,Journey journey,Stop stop) {}
    private record Index(Map<UUID,TrainView> trains,Map<UUID,Journey> journeys,Map<UUID,Line> lines,
                         Map<String,List<Visit>> visits,Set<String> stations) {
        static final Index EMPTY=new Index(Map.of(),Map.of(),Map.of(),Map.of(),Set.of());
    }

    private static volatile Index view=Index.EMPTY;
    private static volatile Map<String,Station> aliases=Map.of();
    private static final Map<UUID,RunningTimes> running=new HashMap<>();
    private static MinecraftServer owner;
    static ServiceBook book=new ServiceBook();
    private static long tick,dayOffset;
    private Timetable() {}

    public static void register(){
        var bus=NeoForge.EVENT_BUS;
        bus.addListener((ServerStartedEvent e)->refresh(e.getServer()));
        bus.addListener((ServerStoppedEvent e)->clear());
        bus.addListener(EventPriority.HIGH,(ServerTickEvent.Post e)->{
            var server=e.getServer();
            if (server.tickRateManager().runsNormally() && server.overworld().getGameTime()%5==0) refresh(server);
        });
        bus.addListener(TimetableCommands::register);
        bus.addListener(PassengerRoutes::register);
    }

    public static boolean active(){return owner!=null;}
    public static long now(){return tick;}
    public static String clock(long at){
        int minutes=Math.floorMod(at+dayOffset+6000,24000)*60/1000;
        return String.format(Locale.ROOT,"%02d:%02d",minutes/60,minutes%60);
    }
    public static int minutes(long duration){return Math.clamp(Math.round(duration*.06),0,1440);}
    public static Optional<TrainView> train(UUID id){return id==null?Optional.empty():Optional.ofNullable(view.trains.get(id));}
    public static Optional<Journey> journey(UUID id){return id==null?Optional.empty():Optional.ofNullable(view.journeys.get(id));}
    public static Optional<Line> line(UUID id){
        return id==null?Optional.empty():Optional.ofNullable(view.lines.getOrDefault(id,book.lines.get(id)));
    }
    public static Optional<Category> category(UUID id){return Optional.ofNullable(book.categories.get(id));}
    public static Optional<Tag> tag(UUID id){return Optional.ofNullable(book.tags.get(id));}
    public static Collection<TrainView> trains(){return view.trains.values();}
    public static Collection<Line> lines(){return view.lines.keySet().equals(book.lines.keySet())?view.lines.values():List.copyOf(book.lines.values());}
    public static Collection<Category> categories(){return List.copyOf(book.categories.values());}
    public static Collection<Tag> stationTags(){return List.copyOf(book.tags.values());}
    public static Collection<String> knownStations(){return view.stations;}
    public static Station station(String raw){
        if (raw==null || raw.isBlank()) return Station.NONE;
        Station s=aliases.get(raw);
        return s!=null?s:new Station(raw,raw,null,"",book.hiddenStations.contains(raw));
    }
    public static List<Visit> visits(String raw){return raw==null?List.of():view.visits.getOrDefault(raw,List.of());}
    public static void putLine(Line line){
        book.lines.put(Objects.requireNonNull(line.id),new Line(line.id,line.name,line.color,List.of()));
        for (var id:line.trainIds) {
            var old=book.assignment(id);
            assign(id,line.id,old.category(),old.destination());
        }
        book.setDirty();
    }
    public static void removeCategory(UUID id){book.categories.remove(id);book.setDirty();}
    public static void putCategory(Category category){book.categories.put(Objects.requireNonNull(category.id),category);book.setDirty();}
    public static void putTag(Tag tag){
        Objects.requireNonNull(tag.id);
        // A physical platform has exactly one public group. Moving it cannot leave
        // stale departures on the previous group's board.
        book.tags.replaceAll((id,old)->{
            if (id.equals(tag.id) || Collections.disjoint(old.platforms.keySet(),tag.platforms.keySet())) return old;
            var kept=new LinkedHashMap<>(old.platforms);
            kept.keySet().removeAll(tag.platforms.keySet());
            return new Tag(id,old.name,kept,old.hidden);
        });
        book.tags.put(tag.id,tag);
        indexTags();
        book.setDirty();
    }
    public static void removeTag(UUID id){book.tags.remove(id);indexTags();book.setDirty();}
    public static void hideStation(String name){book.hiddenStations.add(name);indexTags();book.setDirty();}
    public static void hideTrain(String name){book.hiddenTrains.add(name);book.setDirty();}
    public static void removeLine(UUID id){book.lines.remove(id);book.setDirty();}
    public static void unassign(UUID id){book.assignments.remove(id);book.setDirty();}
    public static boolean hiddenTrain(String name){return book.hiddenTrains.contains(name);}
    public static void assign(UUID train,UUID line,UUID category,String destination){
        book.assignments.put(train,new ServiceBook.Assignment(line,category,Objects.requireNonNullElse(destination,"")));
        book.setDirty();
    }
    private static void indexTags(){
        Map<String,Station> map=new HashMap<>();
        for (var tag:book.tags.values()) tag.platforms.forEach((raw,platform)->
            map.put(raw,new Station(raw,tag.name,tag.id,platform,tag.hidden || book.hiddenStations.contains(raw))));
        aliases=Map.copyOf(map);
    }
    public static long delay(UUID id){return train(id).map(TrainView::delay).orElse(0L);}
    public static void resetDelay(UUID id){var run=running.get(id);if(run!=null) run.reset=true;}
    public static boolean timed(UUID id){return book.plans.containsKey(id) && running.containsKey(id) && running.get(id).valid;}
    public static Optional<Times> scheduled(UUID id,int entry){
        if (!timed(id)) return Optional.empty();
        return running.get(id).scheduled(book.plans.get(id),entry);
    }
    public static void setTimes(UUID id,long firstTick,int period,Map<Integer,Times> offsets){
        var train=Create.RAILWAYS.trains.get(id);
        if(train==null || train.runtime.schedule==null) throw new IllegalArgumentException("No schedule");
        var plan=ServiceBook.plan(train,firstTick,period,offsets);
        book.plans.put(id,plan);
        running.remove(id);
        book.setDirty();
    }
    public static void clearTimes(UUID train){book.plans.remove(train);running.remove(train);book.setDirty();}

    public static void clear(){
        owner=null; tick=dayOffset=0; book=new ServiceBook();
        running.clear(); aliases=Map.of(); view=Index.EMPTY;
        PassengerRoutes.clear();
        LegacyJourneys.clear();
    }

    public static void refresh(MinecraftServer server){
        if (server!=owner) {
            clear();
            owner=server;
            book=ServiceBook.get(server);
            LegacyJourneys.load(server);
            if (!book.imported) {
                LegacyTimetable.importInto(server);
                book.imported=true;
                book.setDirty();
            }
            indexTags();
        }
        tick=server.overworld().getGameTime();
        dayOffset=server.overworld().getDayTime()-tick;
        var journeys=new HashMap<UUID,Journey>();
        var trains=new LinkedHashMap<UUID,TrainView>();
        var members=new HashMap<UUID,List<UUID>>();
        var byStation=new HashMap<String,List<Visit>>();
        var known=new TreeSet<String>();
        // This table is also the cold-start distance hint. Never search the track graph
        // per train or per leg just to generate a display prediction.
        var locations=new HashMap<UUID,Map<String,BlockPos>>();
        for (var graph:Create.RAILWAYS.trackNetworks.values()) {
            var points=new HashMap<String,BlockPos>();
            for (var station:graph.getPoints(EdgePointType.STATION)) {
                known.add(station.name);
                var pos=station.getBlockEntityPos();
                points.putIfAbsent(station.name,pos);
            }
            locations.put(graph.id,points);
        }
        running.keySet().retainAll(Create.RAILWAYS.trains.keySet());
        for (var train:Create.RAILWAYS.trains.values()) {
            LegacyPenalty.observe(train);
            var run=running.computeIfAbsent(train.id,unused->new RunningTimes());
            var trip=run.update(train,book,tick,train.graph==null ? Map.of() : locations.getOrDefault(train.graph.id,Map.of()));
            var service=trip.train();
            trains.put(train.id,service);
            if (service.hasLine()) members.computeIfAbsent(service.line.id,ignored->new ArrayList<>()).add(train.id);
            Journey journey=trip.journey();
            if (journey.stops.isEmpty()) continue;
            journeys.put(train.id,journey);
            if (hiddenTrain(service.trainName)) continue;
            for (var stop:journey.stops) {
                if (stop.station.hidden || stop.state==State.PASSED || !stop.station.isKnown()) continue;
                Visit visit=new Visit(service,journey,stop);
                byStation.computeIfAbsent(stop.station.name,k->new ArrayList<>()).add(visit);
                if (!stop.station.name.equals(stop.scheduledStation.name) && stop.scheduledStation.isKnown()
                    && !stop.scheduledStation.hidden)
                    byStation.computeIfAbsent(stop.scheduledStation.name,k->new ArrayList<>()).add(visit);
            }
        }
        var lines=new LinkedHashMap<UUID,Line>();
        for (var l:book.lines.values()) lines.put(l.id,new Line(l.id,l.name,l.color,members.getOrDefault(l.id,List.of())));
        byStation.replaceAll((k,items)->{
            items.sort(Comparator.comparingLong((Visit v)->v.stop.realtime.arrival).thenComparing(v->v.train.trainId));
            return List.copyOf(items);
        });
        view=new Index(Collections.unmodifiableMap(trains),Map.copyOf(journeys),Collections.unmodifiableMap(lines),
                Map.copyOf(byStation),Collections.unmodifiableSet(known));
    }
}
