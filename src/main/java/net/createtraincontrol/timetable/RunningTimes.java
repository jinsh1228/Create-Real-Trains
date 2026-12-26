package net.createtraincontrol.timetable;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.simibubi.create.content.trains.schedule.condition.TimedWaitCondition;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.station.GlobalStation;
import java.util.*;
import java.util.regex.Pattern;
import net.createmod.catnip.data.Glob;
import net.createtraincontrol.train.TrainPerformance;
import net.createtraincontrol.timetable.Timetable.*;
import net.createtraincontrol.train.dispatch.DispatchPlans;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.createtraincontrol.train.TrainTraction;
import net.minecraft.world.phys.Vec3;

/** Mutable state only for one live train. Stop selectors are entry indexed, including repeated station visits. */
final class RunningTimes {
    record Trip(TrainView train,Journey journey) {}
    private record Call(int entry,String selector,Station station,Line line,Category category,boolean hidden,int waitTicks) {}
    private Schedule previous;
    private int lastEntry=-1;
    private long arrival=-1, origin, scheduledArrival=-1;
    private long previousDeparture=-1;
    private long lastDeparture=-1;
    private boolean wasAtStop, expired;
    private int previousOriginEntry=-1;
    boolean reset,valid;

    Optional<Times> scheduled(ServiceBook.Plan plan,int entry) {
        Times times=plan.times().get(entry);
        if (!valid || times==null) return Optional.empty();
        long start=origin;
        if (entry==previousOriginEntry && !wasAtStop) start-=plan.interval();
        return Optional.of(times.shift(start));
    }

    static int dwell(ScheduleEntry entry) {
        int minimum=Integer.MAX_VALUE;
        for (var group:entry.conditions) {
            int ticks=0;
            for (var condition:group) if (condition instanceof TimedWaitCondition timed)
                ticks=Math.clamp((long)ticks+timed.totalWaitTicks(),0,1_728_000);
            minimum=Math.min(minimum,ticks);
        }
        return minimum==Integer.MAX_VALUE?0:minimum;
    }

    static String matchStation(String selector, Set<String> stations) {
        if (!selector.contains("*")) return stations.contains(selector) ? selector : null;
        var pattern=Pattern.compile(Glob.toRegexPattern(selector,""));
        String found=null;
        for (String name:stations) {
            if (!pattern.matcher(name).matches()) continue;
            if (found!=null) return ""; // ambiguous until Create selects a platform
            found=name;
        }
        return found;
    }

    private static Station station(Train train,int entry,DestinationInstruction instruction,Set<String> stations) {
        UUID id=DispatchPlans.stopAt(train,entry);
        if (id!=null && train.graph!=null) {
            GlobalStation scheduled=train.graph.getPoint(EdgePointType.STATION,id);
            if (scheduled!=null) return Station.of(scheduled.name);
        }
        if (instruction instanceof PrioritizedDestinationInstruction priority) {
            for (String filter:priority.getFilters()) {
                var found=matchStation(filter,stations);
                if (found!=null) return Station.of(found);
            }
        }
        String name=instruction.getFilter();
        if (name.contains("*")) return Station.of(matchStation(name,stations));
        return Station.of(name);
    }

    private static List<Call> calls(Train train,ServiceBook book,ServiceBook.Assignment assignment,Set<String> stations) {
        var schedule=train.runtime.schedule;
        if (schedule==null || schedule.entries.isEmpty()) return List.of();
        Line line=book.lines.getOrDefault(assignment.line(),Line.NONE);
        Category category=book.categories.getOrDefault(assignment.category(),Category.NONE);
        boolean hidden=false;
        List<Call> calls=new ArrayList<>();
        for (int i=0;i<schedule.entries.size();i++) {
            var entry=schedule.entries.get(i);
            if (entry.instruction instanceof TravelSectionInstruction s) {
                line=book.lines.getOrDefault(s.line(),Line.NONE);
                category=book.categories.getOrDefault(s.category(),Category.NONE);
                hidden=!s.usable();
                if (s.includePreviousStation() && !calls.isEmpty()) {
                    var last=calls.removeLast();
                    calls.add(new Call(last.entry,last.selector,last.station,line,category,
                        hidden || DispatchPlans.technicalStop(train,last.entry),last.waitTicks));
                }
            } else if (entry.instruction instanceof DestinationInstruction d) {
                calls.add(new Call(i,d.getFilter(),station(train,i,d,stations),line,category,
                        hidden || DispatchPlans.technicalStop(train,i),dwell(entry)));
            }
        }
        return calls;
    }

    private static Position position(Train train) {
        Set<ResourceLocation> occupied=new HashSet<>();
        Vec3 anchor=null;
        ResourceLocation dimension=null;
        for (var key:train.getPresentDimensions()) {
            occupied.add(key.location());
            if (dimension!=null) continue;
            dimension=key.location();
            if (!train.carriages.isEmpty()) {
                var leader=train.currentlyBackwards?train.carriages.getLast():train.carriages.getFirst();
                var car=leader.getDimensionalIfPresent(key);
                if (car!=null) anchor=car.positionAnchor;
            }
            // A carriage can be registered before it has a position anchor. Create's
            // getPositionInDimension would dereference a null anchor in that interval.
            if (anchor==null) for (var unit:train.carriages) {
                var car=unit.getDimensionalIfPresent(key);
                if (car!=null && car.positionAnchor!=null) {anchor=car.positionAnchor;break;}
            }
        }
        return new Position(anchor,dimension,Set.copyOf(occupied),train.speed,
                train.navigation.destination==null?-1:train.navigation.distanceToDestination);
    }

    // Metres, ticks and blocks/tick. Measured times always take priority. If CRT has
    // assembled the train, integrate its existing acceleration curve over 32 speed bands.
    // Stop in the band where the remaining distance is just enough for service braking.
    static int estimate(double distance,double speed) {
        return estimate(distance,speed,null);
    }

    static int estimate(double distance,double speed,TrainPerformance performance) {
        if (!(distance>0)) return 0;
        double brake=.95/400;
        double limit=Math.max(.1,speed);
        if (performance==null || performance.ratedWatts()<=0 || performance.nominalSpeed()<=0) {
            double acceleration=.85/400;
            double peak=Math.min(limit,Math.sqrt(2*distance/(1/acceleration+1/brake)));
            double ramp=peak*(1/acceleration+1/brake);
            return Math.max(1,(int)Math.ceil(ramp+Math.max(0,distance-peak*ramp/2)/peak));
        }
        limit=Math.min(limit,performance.nominalSpeed());
        double v=0, elapsed=0, remaining=distance;
        for (int step=1;step<=32;step++) {
            double next=step*limit/32;
            double a=performance.accelerationAt(performance.ratedWatts(),(v+next)*.5);
            if (!(a>0)) break;
            double duration=(next-v)/a;
            double length=duration*(next+v)*.5;
            if (length+next*next/(2*brake)>=remaining) {
                double peak=Math.sqrt((2*remaining+v*v/a)/(1/a+1/brake));
                return Math.max(1,(int)Math.ceil(elapsed+(peak-v)/a+peak/brake));
            }
            remaining-=length;
            elapsed+=duration;
            v=next;
        }
        if (v==0) return estimate(distance,speed);
        return Math.max(1,(int)Math.ceil(elapsed+remaining/v+v/(2*brake)));
    }

    private static int duration(Train train,int entry,boolean current,BlockPos from,BlockPos to,double cruise,TrainPerformance performance,
                                int previous, String origin, String destination){
        var runtime=train.runtime;
        int measured=runtime.predictionTicks!=null && entry<runtime.predictionTicks.size()?runtime.predictionTicks.get(entry):-1;
        if (measured>0) return measured;
        int historical=LegacyJourneys.ticks(train.id,previous,entry,origin,destination);
        if (historical>0) return historical;
        if (current && train.navigation.distanceStartedAt>0 && train.navigation.destination!=null)
            return estimate(train.navigation.distanceStartedAt,cruise,performance);
        if (from!=null && to!=null && !from.equals(to)) return estimate(Math.sqrt(from.distSqr(to)),cruise,performance);
        return 600; // Unknown destination or unloaded graph. First measured trip supersedes this.

    }

    // Mix the measured leg duration with a distance estimate. Waiting for a signal must
    // push the forecast forward instead of counting down an already expired travel time.
    static long remaining(int duration,int elapsed,double length,double distance,double speed) {
        if (length<=0 || distance<0) return Math.max(0,duration-elapsed);
        double fraction=Math.clamp(distance/length,0,1);
        double mean=length/Math.max(1,duration);
        double v=Math.max(.05,Math.max(mean*.4,Math.abs(speed)));
        double predicted=duration*fraction*.7+distance/v*.3;
        return Math.max(1,Math.round(predicted));
    }

    Trip update(Train train,ServiceBook book,long tick, Map<String,BlockPos> locations) {
        var rt=train.runtime;
        var schedule=rt.schedule;
        var assignment=book.assignment(train.id);
        var plan=book.plans.get(train.id);
        var calls=calls(train,book,assignment,locations.keySet());
        int n=calls.size(), cursor=0;
        while(cursor<n && calls.get(cursor).entry<rt.currentEntry) cursor++;
        boolean cyclic=schedule!=null && schedule.cyclic;
        if (cursor==n) cursor=cyclic?0:Math.max(0,n-1);
        var actual=train.getCurrentStation();
        // Create can advance the schedule entry while CRT is still holding the departure.
        // Keep showing the platform until leaveStation actually releases it.
        if (actual!=null && n>0 && train.navigation.destination==null && rt.state==ScheduleRuntime.State.PRE_TRANSIT) {
            int prior=Math.floorMod(cursor-1,n);
            if ((cursor>0 || cyclic) && calls.get(prior).station.name().equals(actual.name)
                && !calls.get(cursor).station.name().equals(actual.name)) cursor=prior;
        }
        int entry=n==0?-1:calls.get(cursor).entry;
        var current=actual==null?Station.NONE:Station.of(actual.name);
        boolean at=actual!=null && train.navigation.destination==null;
        boolean docked=at && (rt.state==ScheduleRuntime.State.POST_TRANSIT && entry==rt.currentEntry
                || n>0 && calls.get(cursor).station.name().equals(actual.name));
        boolean fresh=previous!=schedule || lastEntry<0;
        boolean changed=fresh || lastEntry!=entry;
        if (fresh) expired=false;
        else if (plan!=null && plan.interval()==0 && lastEntry>entry) expired=true;
        valid=plan!=null && n>0 && !expired;
        if (valid) for (var e:plan.selectors().entrySet()) {
            int i=e.getKey();
            if (i>=schedule.entries.size() || !(schedule.entries.get(i).instruction instanceof DestinationInstruction d)
                    || !e.getValue().equals(d.getFilter())) {valid=false;break;}
        }
        if (changed) previousOriginEntry=-1;
        if (valid) {
            if (fresh) {
                origin=plan.start();
                if (plan.interval()>0 && tick>origin) origin+=(tick-origin)/plan.interval()*plan.interval();
            } else if (lastEntry>entry && cyclic) {
                origin+=plan.interval();
                previousOriginEntry=lastEntry;
            }
        }
        if (fresh) {lastDeparture=-1;previousDeparture=-1;}
        if (changed || reset) {
            previousDeparture=reset?-1:lastDeparture;
            scheduledArrival=-1;
            arrival=-1;
            reset=false;
        }
        if (docked && arrival<0) arrival=tick;
        if (!docked) arrival=-1;
        lastEntry=entry;
        previous=schedule;
        wasAtStop=docked;
        var times=new Stop[n];
        long expected=tick, baseline=previousDeparture, delay=0;
        Station terminal=Station.of(assignment.destination());
        if (!terminal.isKnown()) for(int i=n-1;i>=0;i--) {
            var c=calls.get(i);
            if (!c.hidden && !c.station.hidden()) {terminal=c.station;break;}
        }
        double cruise=train.carriages.isEmpty()?1.0:TrainTraction.speed(train,1f);
        var traction=train.carriages.isEmpty()?null:TrainTraction.state(train);
        var performance=traction==null || !traction.managed || traction.assembly==null?null:traction.assembly.performance();
        if (cruise<=0) cruise=performance==null?1.0:performance.nominalSpeed();
        for(int j=0;j<n;j++) {
            int i=(cursor+j)%n;
            var call=calls.get(i);
            String from=i==0 && !cyclic ? current.name() : calls.get((i+n-1)%n).station.name();
            int prior=i==0 && !cyclic?-1:calls.get((i+n-1)%n).entry;
            Station station=call.station;
            if(j==0) {
                if(docked) station=current;
                else if(train.navigation.destination!=null) station=Station.of(train.navigation.destination.name);
            }
            int duration=duration(train,call.entry,j==0,locations.get(from),locations.get(station.name()),cruise,performance,
                prior,from,station.name());
            if(call.hidden && !station.hidden())
                station=new Station(station.name(),station.displayName(),station.tagId(),station.platform(),true);
            long eta=j==0 ? (docked?arrival:tick+remaining(duration,rt.ticksInTransit,
                    train.navigation.destination==null?0:train.navigation.distanceStartedAt,
                    train.navigation.distanceToDestination,train.speed)) : expected+duration;
            if (j==0 && scheduledArrival<0) scheduledArrival=baseline<0?eta:baseline+duration;
            Times published=j==0?new Times(scheduledArrival,scheduledArrival+call.waitTicks)
                    :new Times(baseline+duration,baseline+duration+call.waitTicks);
            Times fixed=valid?plan.times().get(call.entry):null;
            if(fixed!=null) published=fixed.shift(origin+(i<cursor && cyclic?plan.interval():0));
            long depart=Math.max(tick,eta+call.waitTicks);
            if (fixed!=null) depart=Math.max(depart,published.departure());
            if (j==0) {
                lastDeparture=published.departure();
                delay=Math.max(0,Math.max(eta-published.arrival(),depart-published.departure()));
            }
            expected=depart;
            baseline=published.departure();
            State state=rt.completed || i<cursor && !cyclic?State.PASSED:j==0?State.CURRENT:State.UPCOMING;
            times[i]=new Stop(call.entry,call.selector,station,call.station,new Times(eta,depart),published,
                    duration,state,call.line,call.category,terminal);
        }
        var journey=new Journey(cyclic,List.of(times));
        var line=n==0?book.lines.getOrDefault(assignment.line(),Line.NONE):calls.get(cursor).line;
        var category=n==0?book.categories.getOrDefault(assignment.category(),Category.NONE):calls.get(cursor).category;
        boolean cancelled=rt.completed || train.invalid || train.derailed;
        Status state=cancelled || rt.paused || n==0?Status.IDLE:
                train.speedBeforeStall!=null?Status.STALLED:
                train.navigation.waitingForSignal!=null?Status.WAITING_FOR_SIGNAL:at?Status.AT_STATION:Status.EN_ROUTE;
        String cause=state==Status.WAITING_FOR_SIGNAL?"signal":state==Status.STALLED?"stalled":"";
        var view=new TrainView(train.id,train.name.getString(),train.carriages.size(),line,category,terminal,
                current,at,position(train),delay,cancelled,cause,train.owner,state);
        return new Trip(view,journey);
    }
}
