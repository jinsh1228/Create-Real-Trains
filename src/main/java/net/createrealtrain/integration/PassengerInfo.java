package net.createrealtrain.integration;

import com.google.gson.JsonObject;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import net.createtraincontrol.lcd.train.PassengerData;
import net.createtraincontrol.timetable.Timetable;
import net.createtraincontrol.lcd.train.StationDoors;
import net.createtraincontrol.lcd.train.StationNames;
import net.createtraincontrol.train.dispatch.DispatchPlans;
import net.createrealtrain.E235Emergency;
import net.createrealtrain.E235Auxiliary;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;

/** Timetable order is authoritative, including short turns, repeated stops and arbitrary station names. */
public record PassengerInfo(DestinationNames.Name lineName,int color,String service,int serviceColor,int minutes,boolean backwards,boolean approaching,long displaySince,boolean emergency,boolean loop,ServiceInformation.Screen information,
                     String side,String kana,List<Stop> stops,List<DestinationNames.Name> transfers,
                     List<StationTransfers.Entry> connections,DestinationNames.Name loopHeading,int ad,E235Auxiliary.Supply supply,int finish) {
    PassengerInfo withFinish(int stripe) {
        if (stripe == finish) return this;
        return new PassengerInfo(lineName, color, service, serviceColor, minutes, backwards, approaching, displaySince,
            emergency, loop, information, side, kana, stops, transfers, connections, loopHeading, ad, supply, stripe);
    }

    String line() { return lineName.ja(); }
    String line(boolean english) { return lineName.text(english); }
    record Stop(DestinationNames.Name name,int eta,String code) {}
    public static final String LOOP="E235LcdLoop";
    private static final String ROUTE="E235LcdRoute";
    static final DestinationNames.Name EMPTY=new DestinationNames.Name("","");
    record Ring(DestinationNames.Name line,int color,DestinationNames.Name heading) {
        static Ring parse(String raw) {
            if (raw.isBlank()) return new Ring(EMPTY,-1,EMPTY);
            var fields=raw.split("\\|",-1);
            if (fields.length>5) throw new IllegalArgumentException();
            var name=StationTransfers.field(fields,0);
            if (name.isEmpty()) throw new IllegalArgumentException();
            String heading=StationTransfers.field(fields,3),english=StationTransfers.field(fields,4);
            if (heading.isBlank() && !english.isBlank()) throw new IllegalArgumentException();
            if (english.isBlank()) english=switch (heading) {
                case "内回り" -> "Inner loop";
                case "外回り" -> "Outer loop";
                default -> "";
            };
            return new Ring(DestinationNames.line(null,name+"|"+StationTransfers.field(fields,1)),
                StationTransfers.rgb(StationTransfers.field(fields,2)),new DestinationNames.Name(heading,english));
        }
    }

    public static boolean configureLoop(net.minecraft.nbt.CompoundTag settings,boolean ring,String route) {
        try { Ring.parse(route); } catch (IllegalArgumentException invalid) { return false; }
        settings.putBoolean(LOOP,ring);
        if (route.isBlank()) settings.remove(ROUTE);
        else settings.putString(ROUTE,route);
        return true;
    }

    private static final java.util.regex.Pattern NUMBER=java.util.regex.Pattern.compile(
        "^\\[?([A-Za-z]{1,3})[ -]?([0-9]{1,3})(?:\\]|[ _.-]|$)");
    static String code(String key) {
        var m=NUMBER.matcher(key);
        return m.find() ? m.group(1).toUpperCase(java.util.Locale.ROOT)+m.group(2) : "";
    }
    private static int rgb(String value,int fallback) {
        return value.matches("#[a-fA-F0-9]{6}([a-fA-F0-9]{2})?") ? Integer.parseInt(value.substring(1,7),16) : fallback;
    }

    static int routeColor(int override,String configured,Integer section,String line,int paint) {
        if (override>=0) return override;
        // A train may be borrowed from another line or repainted. Its livery is the last resort.
        int fallback=section!=null ? section & 0xffffff :
            line.equals("山手線") || line.equals("山手快速線") ? net.createrealtrain.E235Variant.YAMANOTE : paint;
        return rgb(configured,fallback);
    }

    // Cyclic is also how Create repeats A-B-C-B. The return journey must never
    // be advertised as an onward connection on the outbound train.
    static boolean journey(ArrayList<Stop> stops,boolean requestLoop,DestinationNames.Name previous) {
        if (requestLoop && stops.size()>2 && stops.getFirst().name.equals(stops.getLast().name)) stops.removeLast();
        if (requestLoop && stops.size()>=3 && stops.size()<MAX_STOPS &&
                stops.stream().map(Stop::name).distinct().count()==stops.size()) return true;
        for (int i=1;i<stops.size();i++) {
            var before=i==1 ? previous : stops.get(i-2).name;
            if (stops.get(i).name.equals(before)) {
                stops.subList(i,stops.size()).clear();
                break;
            }
        }
        return false;
    }
    static final int MAX_STOPS=32;
    public static final String AD="E235Advertising";
    private static String limit(String s) { return s.substring(0,s.offsetByCodePoints(0,Math.min(48,s.codePointCount(0,s.length())))); }
    private static String text(JsonObject obj,String key) {
        return obj!=null && obj.get(key) instanceof com.google.gson.JsonPrimitive p ? limit(p.getAsString()) : "";
    }

    static PassengerInfo read(FriendlyByteBuf buf) {
        var line=DestinationNames.Name.read(buf);
        int color=buf.readInt();
        String service=buf.readUtf(96);
        int serviceColor=buf.readInt(),minutes=buf.readVarInt();
        boolean backwards=buf.readBoolean(), approaching=buf.readBoolean();
        long displaySince=buf.readVarLong();
        boolean emergency=buf.readBoolean(), loop=buf.readBoolean();
        var information=ServiceInformation.Screen.read(buf);
        String side=buf.readUtf(8), kana=buf.readUtf(96);
        List<Stop> stops=buf.readList(b -> new Stop(DestinationNames.Name.read(b),b.readVarInt(),b.readUtf(6)));
        var transfers=buf.readList(DestinationNames.Name::read);
        var connections=buf.readList(StationTransfers.Entry::read);
        var heading=DestinationNames.Name.read(buf);
        return new PassengerInfo(line,color,service,serviceColor,minutes,backwards,approaching,displaySince,emergency,loop,information,side,kana,stops,transfers,connections,heading,buf.readUnsignedByte(),
            buf.readEnum(E235Auxiliary.Supply.class),buf.readVarInt());
    }

    void write(FriendlyByteBuf buf) {
        lineName.write(buf); buf.writeInt(color);
        buf.writeUtf(service,96).writeInt(serviceColor);
        buf.writeVarInt(minutes);
        buf.writeBoolean(backwards).writeBoolean(approaching);
        buf.writeVarLong(displaySince);
        buf.writeBoolean(emergency).writeBoolean(loop);
        information.write(buf);
        buf.writeUtf(side,8); buf.writeUtf(kana,96);
        buf.writeCollection(stops,(b,s) -> { s.name.write(b); b.writeVarInt(s.eta); b.writeUtf(s.code,6); });
        buf.writeCollection(transfers,(b,s) -> s.write(b));
        buf.writeCollection(connections,(b,s) -> s.write(b));
        loopHeading.write(buf);
        buf.writeByte(ad); buf.writeEnum(supply); buf.writeVarInt(finish);
    }

    static PassengerInfo of(Train train, MinecraftServer server, DestinationNames.Route route, boolean backwards, String nextKey,
                            TrainVisionCycle cycle) {
        var serviceInfo=PassengerData.train(train.id);
        var line=serviceInfo.get("line") instanceof JsonObject value ? value : null;
        String title=text(line,"name"), rgb=text(line,"color");
        var category=serviceInfo.get("service") instanceof JsonObject value ? value : null;
        var settings=train.carriages.getFirst().leadingBogey().bogeyData;
        if (title.isBlank()) {
            title=limit(train.name.getString());
            // The default vehicle name identifies the model, not the player's railway.
            if (title.equals("E235-12 山手線")) title="";
        }
        var clock=net.createtraincontrol.screen.ClockSnapshot.world(server.overworld().getDayTime());
        int minutes=clock.hour()*60+clock.minute();
        var known=StationNames.get(server);
        var doors=StationDoors.get(server);
        var current=DispatchPlans.atTechnicalStop(train)?null:train.getCurrentStation();
        if (current!=null && Timetable.station(current.name).hidden()) current=null;
        var dest=DispatchPlans.technicalStop(train,train.runtime.currentEntry)?null:train.navigation.destination;
        boolean standing=current!=null && Math.abs(train.speed)<.002;
        var focus=standing ? current : dest;
        var control=focus==null ? null : doors.at(focus,train.graph);
        String side=text(control,"side");
        String focusKey=focus==null ? nextKey : focus.name;
        String kana=limit(known.of(focusKey).kana());
        if (kana.isBlank()) kana=limit(known.of(DestinationNames.stationBase(focusKey)).kana());
        var stops=new ArrayList<Stop>();
        if (standing) stops.add(new Stop(route.current(),0,code(current.name)));
        if (!route.next().ja().isBlank() && !Timetable.station(nextKey).hidden() && (!standing || !route.current().equals(route.next())))
            stops.add(new Stop(route.next(),-1,code(nextKey)));
        var schedule=train.runtime.getSchedule();
        int departure=standing ? train.runtime.currentEntry : -1;
        boolean loop=settings.getBoolean(LOOP) && schedule!=null && schedule.cyclic && !train.runtime.completed;
        if (schedule!=null && !train.runtime.completed) {
            var journey = Timetable.journey(train.id).orElse(null);
            var estimates = new java.util.HashMap<Integer, Timetable.Stop>();
            if (journey != null) for (var visit : journey.stops()) estimates.put(visit.entryIndex(), visit);
            int size=schedule.entries.size();
            if (size>256) loop=false;
            DestinationNames.Name previous=null;
            // The colour of a running leg belongs to its departure, not the next station.
            if (!standing) for (int k=1;k<=Math.min(size,256);k++) {
                int raw=train.runtime.currentEntry-k;
                if (raw<0 && !schedule.cyclic) break;
                if (DispatchPlans.technicalStop(train,Math.floorMod(raw,size))) continue;
                if (schedule.entries.get(Math.floorMod(raw,size)).instruction instanceof DestinationInstruction prior) {
                    departure=Math.floorMod(raw,size);
                    previous=DestinationNames.station(known,prior.getFilter());
                    break;
                }
            }
            for (int k=0;k<Math.min(size,256) && stops.size()<MAX_STOPS;k++) {
                int raw=train.runtime.currentEntry+k;
                if (!schedule.cyclic && raw>=size) break;
                int index=Math.floorMod(raw,size);
                if (!(schedule.entries.get(index).instruction instanceof DestinationInstruction instruction)
                        || DispatchPlans.technicalStop(train,index)) continue;
                boolean terminus=DispatchPlans.arrivalOnly(train,index) || DispatchPlans.turnback(train,index);
                var call=estimates.get(index);
                String key=call != null && call.station().isKnown() ? call.station().name() : instruction.getFilter();
                if (key.contains("*") || key.contains("?")) {
                    var station=doors.uniqueStation(train.graph,instruction);
                    if (station==null) { loop=false; continue; }
                    key=station.name;
                }
                if (call != null ? call.station().hidden() : Timetable.station(key).hidden()) continue;
                var station=DestinationNames.station(known,key);
                if (station.ja().isBlank() || standing && k==0 && route.current().equals(station)) continue;
                int eta=call == null || call.state() == Timetable.State.PASSED || train.runtime.paused
                    || call.realtime().arrival() < 0 ? -1 : (int)Math.ceil(Math.max(0,call.realtime().arrival()-Timetable.now())/1200.0);
                if (stops.isEmpty() || !stops.getLast().name.equals(station)) {
                    stops.add(new Stop(station,eta,code(key)));
                } else if (stops.getLast().eta() < 0 && eta >= 0) {
                    stops.set(stops.size()-1,new Stop(station,eta,stops.getLast().code()));
                }
                if (terminus) { loop=false; break; }
            }
            loop=journey(stops,loop,previous);
            // Honour an explicit short turn even if the same schedule continues
            // beyond it as a different working.
            if (!loop && train.runtime.currentTitle!=null && !train.runtime.currentTitle.isBlank()) {
                int first=standing?1:0;
                for (int i=first;i<stops.size();i++) if (stops.get(i).name.equals(route.terminal())) {
                    stops.subList(i+1,stops.size()).clear();
                    break;
                }
            }
        }
        var ring=Ring.parse(loop ? settings.getString(ROUTE) : "");
        boolean custom=!ring.line.ja().isBlank();
        if (custom) title=ring.line.ja();
        // Detect scheduled services first. Display-only overrides are applied after audio selection.
        var automatic=new ArrayList<StationTransfers.Entry>();
        var changes=new LinkedHashSet<DestinationNames.Name>();
        // Query the shared stop index. A transfer to a different platform of this station also counts.
        if (focus!=null) {
            var here=Timetable.station(focus.name);
            var platforms=here.hasTag() ? Timetable.tag(here.tagId())
                .map(tag -> tag.platforms().keySet()).orElse(java.util.Set.of(focus.name)) : java.util.Set.of(focus.name);
            lookup: for (var platform:platforms) for (var visit:Timetable.visits(platform)) {
                var other=Create.RAILWAYS.trains.get(visit.train().trainId());
                if (other==null || other==train || other.graph!=train.graph || other.runtime.completed
                        || !platform.equals(visit.stop().station().name())
                        || !visit.train().isOperating() || visit.stop().station().hidden()
                        || !net.createtraincontrol.train.dispatch.RailServices.passenger(other.id, visit.stop().entryIndex())
                        || DispatchPlans.technicalStop(other,visit.stop().entryIndex())
                        || DispatchPlans.arrivalOnly(other,visit.stop().entryIndex())) continue;
                var outgoing=visit.stop().line();
                String transfer=limit(outgoing.isKnown() ? outgoing.name() : other.name.getString());
                if (transfer.isBlank() || transfer.equals("E235-12 山手線") || title.equals(transfer)) continue;
                var name=DestinationNames.line(known,transfer);
                if (changes.add(name)) automatic.add(new StationTransfers.Entry(name,"",
                    outgoing.color() >>> 24 == 0 ? -1 : outgoing.color() & 0xffffff));
                if (changes.size()==StationTransfers.LIMIT) break lookup;
            }
        }
        int finish=net.createrealtrain.E235Variant.finish(train);
        // A timetable can run a shuttle or be absent on either series.
        boolean e235=net.createrealtrain.E235Formation.isE235(train);
        Integer section=e235 && departure>=0 && schedule!=null && !train.runtime.completed
            ? net.createtraincontrol.train.dispatch.RailServices.outgoingColor(train,departure) : null;
        var supply=E235Auxiliary.supply(train);
        var status=train.derailed ? ServiceInformation.Kind.INTERRUPTED
            : supply==E235Auxiliary.Supply.RESERVE ? ServiceInformation.Kind.POWER
            : train.navigation.waitingForSignal!=null && Math.abs(train.speed)<.001 && !standing ? ServiceInformation.Kind.SIGNAL
            : ServiceInformation.Kind.NORMAL;
        boolean emergency=E235Emergency.shown(train);
        if (title.isBlank() && DestinationNames.isLine(route.terminal())) title=route.terminal().ja();
        var lineName=custom ? ring.line : DestinationNames.line(known,title);
        int color=e235 ? routeColor(ring.color,rgb,section,lineName.ja(),net.createrealtrain.E235Variant.lineColor(finish))
            : ring.color>=0 ? ring.color : rgb(rgb,loop ? 0x5bb947 : 0x1956ac);
        if (e235 && lineName.ja().equals("山手線")) {
            for (int j=0;j<stops.size();j++) {
                Stop stop=stops.get(j);
                if (!stop.code().isBlank()) continue;
                String jy=YamanotePa.code(stop.name().ja());
                if (jy.length()==2) stops.set(j,new Stop(stop.name(),stop.eta(),"JY"+jy));
            }
        }
        changes.remove(lineName);
        String stationKey=focus==null ? nextKey : focus.name;
        String stationName=(standing ? route.current() : route.next()).ja();
        var rule=StationTransfers.get(server).rule(stationKey,stationName);
        var connections=rule.resolve(automatic,lineName);
        long tick=server.overworld().getGameTime();
        cycle.update(tick,focus==null ? null : focus.id,standing,train.navigation.distanceToDestination,Math.abs(train.speed));
        var information=e235 ? ServiceInformation.tick(train,tick,status,
            !emergency && supply!=E235Auxiliary.Supply.DARK,
            ServiceDelays.forTrain(server,train,lineName,changes),known,cycle.approaching()) : ServiceInformation.OFF;
        return new PassengerInfo(lineName,color,text(category,"name"),rgb(text(category,"color"),color),minutes,
            backwards,cycle.approaching(),cycle.since(),
            emergency,loop,information,side,kana,List.copyOf(stops),List.copyOf(changes),connections,ring.heading,
            settings.getInt(AD),supply,finish);
    }
}
