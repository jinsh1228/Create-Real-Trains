package net.createrealtrain.integration;

import io.netty.buffer.Unpooled;
import com.simibubi.create.content.trains.entity.Train;
import net.createtraincontrol.announce.*;
import net.createtraincontrol.announce.audio.AudioStore;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import net.createrealtrain.E235Auxiliary;
import net.createrealtrain.integration.DestinationNames.Name;
import net.createrealtrain.integration.PassengerInfo.Stop;
import net.createrealtrain.integration.TrainVisionCycle.*;
import net.createrealtrain.integration.ServiceInformation.Bulletin;
import net.createrealtrain.integration.ServiceInformation.Kind;
import net.createrealtrain.integration.ServiceInformation.Phase;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.createrealtrain.platform.PlatformDoors.Link;
import net.minecraft.network.FriendlyByteBuf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class PassengerGameTests {
    @GameTest(template="rail_yard",batch="e235_vision")
    public static void cabReadings(GameTestHelper h) {
        h.assertTrue(CabReading.pilotLit(0,Link.NONE) && CabReading.pilotLit(0,Link.CLOSED)
            && !CabReading.pilotLit(0,Link.OPEN) && !CabReading.pilotLit(1<<10,Link.CLOSED)
            && !CabReading.pilotLit(1,Link.NONE),"Pilot lamp requires all car and linked platform doors closed");
        var data=new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (int notch=-9;notch<=5;notch++) {
                int motors=0;
                for (int number=1;number<=11;number++)
                    if (CabReading.motorPosition(number,11,true)) motors|=1<<(11-number);
                var cab=new CabReading(notch,4095,831,401,1496,-427,65,876,0x401,motors,
                    CabReading.effort(notch,false,-48,true));
                h.assertTrue(cab.motors()==0b01101101100 && cab.driveAt(0)==0 && cab.driveAt(7)==0
                    && cab.driveAt(8)==(notch==-9?0:Integer.signum(notch)),"INTEROS motor pairs 2/3, 5/6, 8/9");
                CabReading.write(data,cab);
                CabReading.write(data,null);
                h.assertTrue(cab.equals(CabReading.read(data)) && CabReading.read(data)==null && !data.isReadable(),
                    "Cab telemetry and unsigned flags must survive a packet round trip");
            }
            h.assertTrue(CabReading.effort(-8,false,0,true)==0 && CabReading.effort(5,true,47,true)==-1
                && CabReading.effort(5,false,22,true)==1 && CabReading.effort(0,false,58,true)==0
                && !CabReading.motorPosition(2,11,false) && CabReading.motorPosition(4,6,true),
                "Stopped B8, intervention, P5, neutral and custom motors");
            h.assertTrue(CabReading.automaticNotch(0,100,false,false)==0
                && CabReading.automaticNotch(41,100,false,false)==3
                && CabReading.automaticNotch(101,100,false,false)==5
                && CabReading.automaticNotch(17,100,true,false)==-8
                && CabReading.automaticNotch(0,0,false,true)==-8,"ATO power, coasting and service braking");
        } finally {
            data.release();
        }
        h.succeed();
    }

    @GameTest(template="rail_yard",batch="e235_vision")
    public static void announcementsFollowStationClock(GameTestHelper h) {
        var state = new OnboardAnnouncements();
        var lcd = new TrainVisionCycle();
        var station = new java.util.UUID(4, 7);
        String a = "海辺", b = "創造中央", key = "[MX07] 創造中央";
        lcd.update(0, station, true, 0, 0);
        h.assertTrue(state.cue(0, a, 0, b, "", false, lcd.since()).isEmpty(), "No PA while dwelling");
        lcd.update(5, station, false, 1000, 1);
        h.assertTrue(state.cue(5, "", 1, b, key, false, lcd.since()).isEmpty(), "Departure delay");
        for (int tick : new int[] {45, 60}) {
            h.assertTrue(state.cue(tick, "", 1, b, key, false, lcd.since()).equals("next"),
                "A busy PA must keep this station until acknowledged");
        }
        state.consumed("next", lcd.since());
        h.assertTrue(state.cue(65, "", 1, b, key, false, lcd.since()).isEmpty(), "One next announcement");
        lcd.update(250, station, false, 420, 1);
        for (int tick : new int[] {250, 275}) {
            h.assertTrue(state.cue(tick, "", 1, b, key, lcd.approaching(), lcd.since()).equals("arrival"),
                "An arbitrary station follows the LCD arrival even when its voice becomes ready late");
        }
        state.consumed("arrival", lcd.since());
        lcd.update(350, station, false, 260, .1);
        h.assertTrue(state.cue(350, "", .1, b, key, lcd.approaching(), lcd.since()).isEmpty(),
            "Do not repeat during braking or after a custom announcement");
        lcd.update(500, station, true, 0, 0);
        state.cue(500, b, 0, a, "", false, lcd.since());
        state.cue(505, "", .2, a, "MX08", false, 505);
        h.assertTrue(state.cue(545, "", .2, a, "MX08", false, 505).equals("next")
            && state.cue(550, "", .2, a, "MX09", false, 550).isEmpty(), "Discard departure on reroute");
        state.cue(700, b, 0, a, "", false, 700);
        state.cue(705, "", .2, a, "MX08", false, 705);
        h.assertTrue(state.cue(745, "", .2, a, "MX08", false, 705).equals("next")
            && state.cue(750, "", .2, a, "MX08", true, 750).equals("arrival"),
            "Arrival replaces an unplayed departure on short hops");
        h.succeed();
    }

    @GameTest(template="rail_yard",batch="e235_vision")
    public static void visionStages(GameTestHelper h) {
        var timing=new TrainVisionCycle();
        var stop=new java.util.UUID(1,2);
        timing.update(8200,stop,false,750,1);
        timing.update(8440,stop,false,510,1);
        h.assertTrue(timing.approaching() && timing.since()==8440,"Arrival lead time at 72 km/h");
        timing.update(8710,stop,false,185,.15);
        h.assertTrue(timing.approaching() && timing.since()==8440,"Braking restarted the arrival page");
        timing.update(9050,stop,true,0,0);
        timing.update(9310,stop,true,0,0);
        h.assertTrue(!timing.approaching() && timing.since()==9050,"Station dwell clock was not stable");
        timing.update(9480,new java.util.UUID(1,3),false,100,.15);
        h.assertTrue(!timing.approaching() && timing.since()==9480,"Premature approach on a short leg");
        timing.update(9500,null,false,0,.1);
        h.assertTrue(!timing.approaching(),"An unknown station cannot trigger an arrival");
        h.assertTrue(TrainVisionCycle.language(60,Stage.RUNNING,true)==Language.KANA
            && TrainVisionCycle.language(60,Stage.ARRIVING,true)==Language.ENGLISH,"Station name cadence");
        h.succeed();
    }

    @GameTest(template="rail_yard",batch="e235_vision")
    public static void visionPlatforms(GameTestHelper h) {
        try (var in=PassengerGameTests.class.getResourceAsStream("/assets/create_real_trains/train_vision/platforms.json");
             var reader=new java.io.InputStreamReader(java.util.Objects.requireNonNull(in),java.nio.charset.StandardCharsets.UTF_8)) {
            PlatformGuide.load(reader);
            h.assertTrue(PlatformGuide.find("西日暮里","JY08",11).exits().size()==1
                && PlatformGuide.find("田端","",11).exits().size()==2
                && PlatformGuide.find("駒込","",11).exits().size()==2
                && PlatformGuide.find("神田","JY02",11).exits().size()==2,"11-car platform guides");
            h.assertTrue(PlatformGuide.find("西日暮里","MX08",11)==null && PlatformGuide.find("西日暮里","JY08",10)==null
                && PlatformGuide.find("海浜","JY08",11)==null,"Station plans must not leak into other services");
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        h.succeed();
    }

    @GameTest(template="rail_yard",batch="e235_vision")
    public static void visionDoors(GameTestHelper h) {
        var normal=ServiceInformation.OFF;
        h.assertTrue(TrainVisionCycle.side("left",true)==Side.HERE && TrainVisionCycle.side("left",false)==Side.OPPOSITE
            && TrainVisionCycle.side("right",false)==Side.HERE && TrainVisionCycle.side("right",true)==Side.OPPOSITE
            && TrainVisionCycle.side("both",false)==Side.BOTH && TrainVisionCycle.side("none",true)==Side.UNKNOWN,"Opening side");
        for (boolean backwards:new boolean[]{true,false}) for (int i=0;i<11;i++)
            h.assertTrue(TrainVisionCycle.carNumber(i,11,true,backwards)==TrainVisionCycle.carNumber(10-i,11,false,backwards),
                "Car positions on opposite screens");
        h.assertTrue(TrainVisionCycle.content(0,Stage.ARRIVING,Side.HERE,true,true,true,normal)==Content.DOORS
            && TrainVisionCycle.content(240,Stage.ARRIVING,Side.OPPOSITE,true,true,true,normal)==Content.PLATFORM
            && TrainVisionCycle.content(480,Stage.ARRIVING,Side.OPPOSITE,true,true,true,normal)==Content.DOORS
            && TrainVisionCycle.content(240,Stage.ARRIVING,Side.BOTH,false,false,true,normal)==Content.DOORS,
            "Door animation and transfer alternation");
        h.assertTrue(TrainVisionCycle.doorFrame(0)==0 && TrainVisionCycle.doorFrame(39)==7
            && TrainVisionCycle.doorFrame(40)==0,"Opening and replay");
        for (int t=0;t<1000;t+=60) {
            var dwell=TrainVisionCycle.content(t,Stage.STOPPED,Side.HERE,true,true,true,normal);
            h.assertTrue(dwell==Content.TRANSFER || dwell==Content.WIDE,"A door caption persisted after stopping");
            h.assertTrue(TrainVisionCycle.content(t,Stage.ARRIVING,Side.UNKNOWN,false,false,true,normal)==Content.LINEAR,
                "An unspecified platform must not guess a door");
        }
        var forced=new ServiceInformation.Screen(new Bulletin(Kind.DELAY,"本線",8),Phase.ENGLISH);
        h.assertTrue(TrainVisionCycle.content(0,Stage.ARRIVING,Side.HERE,true,true,true,forced)==Content.INFORMATION,
            "Forced bulletin was masked by door guidance");
        h.succeed();
    }

    @GameTest(template="rail_yard")
    public static void timetableInformation(GameTestHelper h) {
        var names=net.createtraincontrol.lcd.train.StationNames.get(h.getLevel().getServer());
        var main=DestinationNames.line(names,"山手線");
        var transfer=DestinationNames.line(names,"中央線");
        h.assertTrue(DestinationNames.station(names,"駒込（快速3）").equals(DestinationNames.station(names,"駒込"))
            && DestinationNames.station(names,"西日暮里（快速6）").en().equals("Nishi-Nippori")
            && DestinationNames.station(names,"星見台（快速3）").ja().equals("星見台（快速3）"),
            "The trial's platform keys never replace passenger station names or affect custom stations");
        var custom=DestinationNames.line(names,"臨海線 | Waterfront Line");
        h.assertTrue(main.text(true).equals("Yamanote Line") && transfer.text(true).equals("Chuo Line")
            && custom.text(true).equals("Waterfront Line") && custom.text(false).equals("臨海線"),"Line language");
        h.assertTrue(ServiceDelays.rank(true,false,"",main,List.of())==3
            && ServiceDelays.rank(false,true,"山手線",main,List.of())==2
            && ServiceDelays.rank(false,true,"中央線",main,List.of(transfer))==1
            && ServiceDelays.rank(false,true,"東海道線",main,List.of(transfer))==0
            && ServiceDelays.rank(false,false,"中央線",main,List.of(transfer))==0,"Network and line matching");
        h.assertTrue(ServiceDelays.minutes(0)==0 && ServiceDelays.minutes(1200)>0,"Timetable clock units");
        var state=new ServiceInformation();
        var report=new Bulletin(Kind.DELAY,"中央線",10,ServiceInformation.Cause.from("signal_malfunction"));
        var first=state.advance(10,Kind.NORMAL,true,report);
        var arriving=state.forDisplay(first.screen(),true);
        h.assertTrue(TrainVisionCycle.content(5,Stage.ARRIVING,Side.HERE,false,false,true,arriving)==Content.DOORS
            && TrainVisionCycle.content(0,Stage.RUNNING,Side.UNKNOWN,true,false,true,arriving)==Content.WIDE
            && TrainVisionCycle.content(480,Stage.RUNNING,Side.UNKNOWN,true,false,true,arriving)==Content.INFORMATION,
            "A network delay cannot hide door guidance or starve the departure map");
        h.assertTrue(state.forDisplay(first.screen(),false).phase()==Phase.JAPANESE,
            "Keep the bilingual update clock outside the approach");
        var updated=new Bulletin(Kind.DELAY,"中央線",11,report.cause());
        var second=state.advance(90,Kind.NORMAL,true,updated);
        h.assertTrue(first.chime() && !second.chime() && second.screen().english(false)
            && second.screen().bulletin().minutes()==11,"A live minute change does not restart the chime or the pages");
        h.assertTrue(report.localized(names).route(main.en(),true).equals("Chuo Line")
            && report.title(false).equals("遅延") && report.delayText("中央線").contains("一部列車に約10分の遅れ"),
            "Announcement must refer to the affected line");
        state.receive(new Bulletin(Kind.SUSPEND,"湾岸線",0));
        h.assertTrue(state.advance(110,Kind.NORMAL,true,updated).screen().bulletin().kind()==Kind.SUSPEND,
            "Operator announcement takes precedence");
        state.receive(ServiceInformation.NONE);
        h.assertTrue(state.advance(115,Kind.NORMAL,true,ServiceInformation.NONE).screen()==ServiceInformation.OFF,
            "Recovered operation clears the card");
        h.succeed();
    }

    @GameTest(template="rail_yard")
    public static void serviceInformation(GameTestHelper h) {
        var state=new ServiceInformation();
        var delay=new Bulletin(Kind.DELAY,"中央線|Chuo Line",10);
        state.receive(delay);
        h.assertTrue(state.advance(0,Kind.NORMAL,false).screen()==ServiceInformation.OFF,"Emergency/dark override");
        var first=state.advance(5,Kind.NORMAL,true);
        h.assertTrue(state.forDisplay(first.screen(),true).phase()==Phase.JAPANESE,
            "Operator bulletins still override an arriving page");
        h.assertTrue(first.chime() && first.screen().phase()==Phase.JAPANESE && first.screen().visible(1)
            && !first.screen().english(true) && delay.route("X",false).equals("中央線"),"Initial update and first page");
        for (int t=10;t<75;t+=5) {
            state.receive(delay);
            h.assertTrue(!state.advance(t,Kind.NORMAL,true).chime(),"Repeated bulletin");
        }
        var en=state.advance(75,Kind.NORMAL,true);
        h.assertTrue(!en.chime() && en.screen().english(false) && delay.route("X",true).equals("Chuo Line"),"English page");
        h.assertTrue(!state.advance(145,Kind.NORMAL,true).screen().visible(1),"Return to normal page rotation");
        state.receive(new Bulletin(Kind.DELAY,delay.line(),15));
        h.assertTrue(state.advance(150,Kind.NORMAL,true).chime(),"Changed delay");
        state.receive(new Bulletin(Kind.SUSPEND,delay.line(),0));
        var latest=state.advance(155,Kind.NORMAL,true);
        h.assertTrue(!latest.chime() && latest.screen().bulletin().kind()==Kind.SUSPEND,"Overlap protection");
        h.assertTrue(!state.advance(210,Kind.SIGNAL,true).chime() && !state.advance(305,Kind.SIGNAL,true).chime()
            && state.advance(310,Kind.SIGNAL,true).chime(),"Sustained signal stop");
        h.assertTrue(!state.advance(405,Kind.NORMAL,true).chime(),"Do not replay an older bulletin");
        state.receive(new Bulletin(Kind.RESUME,delay.line(),0));
        h.assertTrue(state.advance(410,Kind.NORMAL,true).chime()
            && state.advance(550,Kind.NORMAL,true).screen()==ServiceInformation.OFF,"Resume expires");
        h.assertTrue(!state.advance(560,Kind.POWER,false).chime() && state.advance(570,Kind.POWER,true).chime()
            && !state.advance(890,Kind.POWER,true).chime(),"One power notification");
        h.succeed();
    }

    @GameTest(template="rail_yard")
    public static void onboardAnnouncementLibrary(GameTestHelper h) {
        var server=h.getLevel().getServer();
        var clips=E235PaLibrary.clips;
        var programs=E235PaLibrary.programs;
        h.assertTrue(clips.size()==109 && programs.size()==34,"Incomplete onboard PA library");
        for (var clip:clips.values()) {
            h.assertTrue(clip.seconds()>0 && AudioStore.file(server,clip.id()).isPresent(),"Missing "+clip.name());
        }
        h.assertTrue(clips.keySet().stream().filter(k->k.startsWith("ja_")).count()==61
            && clips.keySet().stream().filter(k->k.startsWith("en_")).count()==48,"Missing PA language clips");
        h.assertTrue(programs.get("seats").steps().contains(new E235PaLibrary.Step("en_offer",840))
            && programs.get("stay").steps().contains(new E235PaLibrary.Step("en_stay",700))
            && programs.get("emergency").steps().contains(new E235PaLibrary.Step("en_emergency",220)),
            "Approved PA pauses");
        var a=clips.get("ja_next");
        var b=clips.get("ja_for");
        var e=clips.get("en_next");
        var words=List.of(new Word(Var.STATION,"創造中央",a.id()),new Word(Var.STATION,"en:創造中央",e.id()),
            new Word(Var.STATION,"海辺",b.id()),new Word(Var.LINE,"湾岸線",b.id()),
            new Word(Var.LINE,"北線",a.id()),new Word(Var.STATION,"number:JY01",a.id()));
        var slots=E235PaLibrary.slots(words,"創造中央","海辺","湾岸線","北線","JY01");
        h.assertTrue(slots.get("@ja_A2").equals(a.id()) && slots.get("@en_A").equals(e.id())
            && slots.get("@en_B").equals(b.id()),"CTCS station dictionary and language fallback");
        for (var program:programs.values()) {
            var seq=E235PaLibrary.compose(program,slots,k->AudioStore.find(server,k).orElseThrow());
            var resolved=Script.resolve(seq.parts(),Var.Values.NONE,Map.of(),k->1f,s->java.util.Optional.empty());
            h.assertTrue(seq.ticks()>0 && resolved.parts().size()==seq.parts().size()
                && seq.parts().size()<=64,"Unplayable CTCS sequence "+program.title());
        }
        var arrival = E235PaLibrary.compose(YamanotePa.approach("arrival_left"), slots,
            k -> AudioStore.find(server,k).orElseThrow());
        var arrivalWords = arrival.parts().stream().filter(p -> p.type()==Part.Type.FILE).map(Part::audio).toList();
        h.assertTrue(arrivalWords.contains(a.id()) && arrivalWords.contains(e.id())
            && arrivalWords.contains(clips.get("ja_left").id()) && arrivalWords.contains(clips.get("en_left").id())
            && !arrivalWords.contains(clips.get("en_jo").id()) && !arrivalWords.contains(clips.get("en_jy").id()),
            "Arbitrary stations keep Japanese and English recordings and announce the configured side without a foreign prefix");
        var after=E235PaLibrary.compose(programs.get("after"),slots,k->AudioStore.find(server,k).orElseThrow());
        var ids=after.parts().stream().filter(p->p.type()==Part.Type.FILE).map(Part::audio).toList();
        h.assertTrue(ids.get(0).equals(a.id()) && ids.get(2).equals(b.id()) && ids.get(5).equals(e.id())
            && ids.get(7).equals(b.id()),"Stop after A will be B");
        boolean missing=false;
        try { E235PaLibrary.compose(programs.get("next"),Map.of(),k->null); }
        catch(IllegalArgumentException ex) { missing=true; }
        h.assertTrue(missing,"Cannot broadcast a blank station name");
        for (var station:List.of("西日暮里","田端（駒込方面）","田端（西日暮里方面）","駒込","駒込（快速3）","西日暮里（快速6）")) {
            var trial=E235PaLibrary.onboardSlots(server,List.of(),new String[]{station,"","","",""});
            String name=trial.get("@ja_A");
            h.assertTrue(!name.isBlank() && name.equals(trial.get("@ja_A2"))
                && trial.get("@en_A").equals(AtosLibrary.clip("en_jy"+YamanotePa.code(station)).id())
                && !name.equals(trial.get("@en_A")),"Trial station word pair "+station);
            for (var step:List.of("arrival","arrival_left","arrival_right")) {
                var script=YamanotePa.approach(step);
                var seq=E235PaLibrary.compose(script,trial,k->AudioStore.find(server,k).orElseThrow());
                var files=seq.parts().stream().filter(p->p.type()==Part.Type.FILE).map(Part::audio).toList();
                h.assertTrue(files.size()==(step.equals("arrival")?5:7) && files.getFirst().equals(clips.get("ja_soon").id())
                    && files.contains(trial.get("@en_A")) && !files.contains(clips.get("en_jo").id()),"Trial approach "+step);
                for (String side:List.of("left","right")) for (String lang:List.of("ja_","en_"))
                    h.assertTrue(files.contains(clips.get(lang+side).id())==step.endsWith(side),"Wrong door side "+step);
            }
        }
        var jy = List.of("東京", "神田", "秋葉原", "御徒町", "上野", "鶯谷", "日暮里", "西日暮里", "田端", "駒込",
            "巣鴨", "大塚", "池袋", "目白", "高田馬場", "新大久保", "新宿", "代々木", "原宿", "渋谷",
            "恵比寿", "目黒", "五反田", "大崎", "品川", "高輪ゲートウェイ", "田町", "浜松町", "新橋", "有楽町");
        for (int i = 0; i < jy.size(); i++) {
            String code = String.format(java.util.Locale.ROOT, "%02d", i + 1);
            String station = jy.get(i);
            var pair = E235PaLibrary.onboardSlots(server, List.of(), new String[]{station, "JY" + code, "", "", ""});
            String ja = pair.get("@ja_A");
            h.assertTrue(ja != null && !ja.isBlank() && ja.equals(pair.get("@ja_A2")) && ja.equals(pair.get("@ja_B"))
                && pair.get("@en_A").equals(AtosLibrary.clip("en_jy" + code).id())
                && pair.get("@en_A").equals(pair.get("@en_B")), "Offline station names JY" + code);
            h.assertTrue(ja.equals(AtosLibrary.clip("f_jy" + code).id()) == (i < 7 || i > 9),
                "Keep the three dedicated onboard names ahead of the platform fallback " + station);
        }
        var edits = E235PaLibrary.onboardSlots(server, List.of(new Word(Var.STATION, "新宿", a.id()),
            new Word(Var.STATION, "2:新宿", b.id()), new Word(Var.STATION, "en:新宿", e.id())),
            new String[]{"新宿", "", "", "", ""});
        h.assertTrue(a.id().equals(edits.get("@ja_A")) && b.id().equals(edits.get("@ja_A2"))
            && e.id().equals(edits.get("@en_A")), "Offline JY fallback never replaces a custom recording");
        var custom=E235PaLibrary.onboardSlots(server,List.of(new Word(Var.STATION,"駒込",a.id())),
            new String[]{"駒込","","","",""});
        h.assertTrue(custom.get("@ja_A").equals(a.id()) && YamanotePa.code("田端（快速通過線3）").isEmpty(),
            "Dictionary recording overrides trial, through track is not a stop");
        var state=new OnboardAnnouncements();
        h.assertTrue(!state.due(0,"A",0,"B") && !state.due(5,"",.2,"B")
            && state.due(45,"",.25,"B") && !state.due(95,"",.25,"B")
            && !state.due(105,"",0,"B") && !state.due(160,"",.25,"B"),"One announcement per departure");
        h.succeed();
    }

    public static void playTrack(GameTestHelper h, Train train) {
        var live=ServiceDelays.forTrain(h.getLevel().getServer(),train,DestinationNames.line(null,"山手線"),List.of());
        h.assertTrue(live.kind()==Kind.NORMAL || live.kind()==Kind.DELAY,"Timetable delay lookup on assembled E235");
        var state=new OnboardAnnouncements();
        String played=state.play(h.getLevel().getServer(),train,"track",new String[]{"","","","",""});
        h.assertTrue(played.contains("転線"),"CTCS interior playback on a real E235");
        boolean suppressed=false;
        try { state.play(h.getLevel().getServer(),train,"track",new String[]{"","","","",""}); }
        catch(IllegalArgumentException e) { suppressed=true; }
        h.assertTrue(suppressed,"Repeated announcement must not overlap");
    }

    @GameTest(template="rail_yard")
    public static void customStationAndService(GameTestHelper h) {
        var a=new Stop(new Name("創造中央","Sozo Central"),3,PassengerInfo.code("[mx 07] 創造中央"));
        var b=new Stop(new Name("北埠頭","North Pier"),10,PassengerInfo.code("MX08"));
        var c=new Stop(new Name("空港第２ターミナル","Airport Terminal 2"),17,PassengerInfo.code("airport.2"));
        h.assertTrue(a.code().equals("MX07") && b.code().equals("MX08") && c.code().isEmpty(),"Player's station IDs");
        var card=new ServiceInformation.Screen(new ServiceInformation.Bulletin(ServiceInformation.Kind.DELAY,
            "港線|Harbor Line",15,ServiceInformation.Cause.SIGNAL),ServiceInformation.Phase.ENGLISH);
        var info=new PassengerInfo(new Name("湾岸線","Bayside Line"),0x135d8c,"快速",0x153c77,761,true,true,315680L,true,false,card,
            "left","そうぞうちゅうおう",List.of(a,b,c),List.of(new Name("海岸線","Coast Line")),
            List.of(StationTransfers.Entry.parse("海岸線|Coast Line|CK|#104AA4")),new Name("内回り","Inner loop"),2,E235Auxiliary.Supply.RESERVE,0x11956ac);
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            info.write(buf);
            h.assertTrue(info.equals(PassengerInfo.read(buf)) && !buf.isReadable(),"Passenger packet lost service or station data");
        } finally { buf.release(); }
        var shuttle=new ArrayList<>(List.of(a,b,c,b,a));
        h.assertTrue(!PassengerInfo.journey(shuttle,true,null) && shuttle.equals(List.of(a,b,c)),
            "A repeating shuttle cannot be a loop");
        var end=new ArrayList<>(List.of(c,b,a));
        h.assertTrue(!PassengerInfo.journey(end,false,b.name()) && end.equals(List.of(c)),"Next stop is terminal");
        var line=new ArrayList<>(List.of(a,b,c));
        h.assertTrue(!PassengerInfo.journey(line,false,null),"Unique calls do not imply a loop");
        h.assertTrue(PassengerInfo.journey(line,true,null),"Requested loop with distinct calls");
        var ring=PassengerInfo.Ring.parse("湾岸環状線|Bay Loop|#008B91|外回り");
        h.assertTrue(ring.line().en().equals("Bay Loop") && ring.heading().en().equals("Outer loop")
            && ring.color()==0x008b91,"Bilingual loop route independent of vehicle colour");
        var set=new net.minecraft.nbt.CompoundTag();
        h.assertTrue(PassengerInfo.configureLoop(set,true,"湾岸環状線|Bay Loop|#008B91|内回り")
            && !PassengerInfo.configureLoop(set,false,"bad|line|123")
            && set.getBoolean(PassengerInfo.LOOP),"Invalid edit should leave current ring intact");
        var prefs=new StationTransfers();
        var station="創造中央";
        var key="[MX07] 創造中央";
        var automatic=List.of(StationTransfers.Entry.parse("海岸線|Coast Line|CK|#104AA4"));
        prefs.change(station,"add","北浜線|Kitahama Line|KH|#3d85a1");
        h.assertTrue(prefs.rule(key,station).resolve(automatic,ring.line()).size()==2,"Shared station name");
        prefs.change(key,"set","空港線|Airport Line|AP|#96563d");
        prefs.change(key,"add","湾岸環状線|Bay Loop|BL|#008B91");
        var root=prefs.save(new net.minecraft.nbt.CompoundTag(),h.getLevel().registryAccess());
        var saved=StationTransfers.load(root,h.getLevel().registryAccess());
        var shown=saved.rule(key,station).resolve(automatic,ring.line());
        h.assertTrue(shown.size()==1 && shown.getFirst().mark().equals("AP") && shown.getFirst().color()==0x96563d,
            "Platform override survives save, omits own line and replaces auto transfers");
        saved.change(key,"hide","");
        h.assertTrue(saved.rule(key,station).resolve(automatic,ring.line()).isEmpty(),"Hide transfers");
        saved.change(key,"auto","");
        h.assertTrue(saved.rule(key,station).equals(prefs.rule("",station)),"Restore station defaults");
        h.assertTrue(TrainVisionCycle.transferPage(0,12)==0 && TrainVisionCycle.transferPage(80,12)==1
            && TrainVisionCycle.transferPage(239,12)==2 && TrainVisionCycle.transferPage(240,12)==0
            && TrainVisionCycle.transferPage(160,4)==0,"Cycle every group in twelve seconds");
        h.succeed();
    }
}
