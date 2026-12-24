package net.createrealtrain.integration;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import com.simibubi.create.content.trains.schedule.Schedule;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.createrealtrain.E235Power;
import net.createrealtrain.E235SpeedCommand;
import net.createrealtrain.E235Layout;
import com.simibubi.create.content.contraptions.actors.trainControls.ControlsHandler;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createtraincontrol.announce.BroadcastRule;
import net.createtraincontrol.announce.BroadcastRules;
import net.createtraincontrol.announce.Part;
import net.createtraincontrol.announce.TrainBroadcasts;
import net.createtraincontrol.announce.audio.AudioStore;
import net.createtraincontrol.registry.CTAnnounce;
import net.createtraincontrol.client.mascon.MasconClient;
import net.createtraincontrol.train.TrainBrakeRelease;
import net.createtraincontrol.train.TrainMascon;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.createrealtrain.audio.e235.E235DriveSynth;
import net.createrealtrain.audio.spatial.ApprovedPass;
import net.createrealtrain.platform.YamanoteGateQa;
import net.createtraincontrol.client.sound.VvvfAudio;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import net.neoforged.neoforge.client.event.sound.PlayStreamingSourceEvent;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.lwjgl.glfw.GLFW;
import org.slf4j.LoggerFactory;

/** ./gradlew -PvehicleQa -PaudioQa runClient. New disposable world; observe actual OpenAL sources. */
@EventBusSubscriber(modid="createrealtrain", value=Dist.CLIENT)
public final class E235AudioQa {
    private static final boolean ENABLED = Boolean.getBoolean("createrealtrain.audioQa");
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger("E235-Audio-QA");
    private static final ConcurrentHashMap<String,Integer> sources = new ConcurrentHashMap<>();
    private static final AtomicInteger drives = new AtomicInteger();
    private static volatile ApprovedPass passTrack;
    private static YamanoteLineQa line;
    private static net.minecraft.world.entity.npc.Villager passenger, rider;
    private static volatile boolean gateSelective;
    private static volatile long warningStart = -1;
    private static volatile SoundInstance warning;
    private static volatile boolean warningHeld;
    private static volatile SoundInstance announcement;
    private static double initialZ;
    private static volatile double followed;
    private static volatile boolean overspeedSound,duplicateRelease;
    private static volatile int releaseBeforeDeparture;
    private static boolean earlyPass;
    private static volatile boolean checkingSlow;
    private static volatile boolean cabSession;
    private static final boolean NATIVE_KEYS = "1".equals(System.getenv("CRT_QA_NATIVE_KEYS"));
    private static final boolean FAST_RUN = "1".equals(System.getenv("CRT_QA_160"));
    private static final boolean CITY_RUN = "1".equals(System.getenv("CRT_QA_90"));
    private static volatile float passRate, maxDriveVolume;
    private static volatile SoundInstance driveSound;
    private static final int[] KEYS = {GLFW.GLFW_KEY_KP_1,GLFW.GLFW_KEY_KP_2,GLFW.GLFW_KEY_H,GLFW.GLFW_KEY_J};
    private static boolean created, saved, built, terminus, marked;
    private static volatile boolean trackside;
    private static volatile int cab = -1;
    private static volatile boolean done;
    private static volatile int time;
    private static int controls, dwell, timeout, departure;
    private static double peak;
    private static volatile int platformPlays, onboardPlays, platformTick = -1;
    private static int closedAt = -1;
    private static boolean heardOpen, lowContact, highContact, separateContacts;

    // Only in this disposable test world. A different station and a non-boarding listener must stay silent.
    private static void configurePa(net.minecraft.server.level.ServerLevel level) {
        var server = level.getServer();
        var clip = AudioStore.list(server).stream().filter(c -> c.name().equals(PlatformAnnouncement.NAME))
            .findFirst().orElseThrow();
        var departureRule = new BroadcastRule(UUID.randomUUID(), BroadcastRule.Kind.DEPARTURE,"駒込","","",
            List.of(Part.file(clip.id())), 100,48,BroadcastRule.Trigger.ARRIVAL,0,false);
        if (departureRule.forStation("西日暮里") || departureRule.forStation("田端（駒込方面）")
                || clip.seconds()<2.6 || clip.seconds()>3.1) throw new IllegalStateException("Wrong PA configuration");
        var speaker = CTAnnounce.PLATFORM_SPEAKER.get().defaultBlockState();
        level.setBlockAndUpdate(new net.minecraft.core.BlockPos(14,-56,2505),speaker);
        level.setBlockAndUpdate(new net.minecraft.core.BlockPos(14,-56,-124),speaker);
        var rules = BroadcastRules.get(server);
        // Use the approved emergency announcement only as a passenger PA test signal.
        try (var input=E235AudioQa.class.getResourceAsStream("/assets/createrealtrain/sounds/e235_emergency.ogg")) {
            var sample=AudioStore.put(server,"Cabin-QA.ogg",input.readAllBytes());
            var cabin = new BroadcastRule(UUID.randomUUID(),BroadcastRule.Kind.INTERIOR,"駒込","","",
                List.of(Part.file(sample.id())),85,32,BroadcastRule.Trigger.AFTER_DEPARTURE,7,false);
            rules.replace(List.of(departureRule,cabin),rules.words());
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        TrainBroadcasts.rulesChanged(server);
        LOG.info("CTCS QA registered {} s; selected 駒込 only",clip.seconds());
    }

    @SubscribeEvent public static void staticSound(PlaySoundSourceEvent event) {
        if (!ENABLED) return;
        var id = event.getSound().getLocation();
        if (id.getNamespace().equals("createrealtrain")) {
            sources.merge(id.getPath(),1,Integer::sum);
            if (id.getPath().startsWith("e235.joint_")) {
                var hit=event.getSound();
                LOG.info("Joint source {} tick={} ms={} z={} level={}",id.getPath(),time,
                    net.minecraft.Util.getMillis(),hit.getZ(),hit.getVolume());
            }
            if (id.getPath().equals("e235_emergency")) {
                initialZ = Double.NaN;
                announcement = event.getSound();
            }
            if (id.getPath().equals("e235_brake_release")) LOG.info("Sound {} at tick {}",id,time);
            if (id.getPath().equals("platform_stand_back_loop")) {
                if (warningStart<0) warningStart=net.minecraft.Util.getMillis();
                warning=event.getSound();
                LOG.info("Platform warning loop started at tick {}",time);
            }
            if (checkingSlow && java.util.Set.of("e235.nose","e235.rolling_fast","e235.motor_fast","e235.wind").contains(id.getPath()))
                overspeedSound = true;
        }
    }

    @SubscribeEvent public static void stream(PlayStreamingSourceEvent event) {
        if (!ENABLED) return;
        var sound = event.getSound();
        var id = sound.getLocation();
        if (id.getNamespace().equals("createrealtrain")) sources.merge(id.getPath(),1,Integer::sum);
        if (sound.getClass().getName().equals("net.createtraincontrol.announce.audio.ClipSound")) {
            LOG.info("CTCS QA source at t={} xyz={} {} {} dwell={}",time,sound.getX(),sound.getY(),sound.getZ(),dwell);
            if (Math.abs(sound.getZ()-2505.5)<1 && Math.abs(sound.getX()-14.5)<1) {
                platformPlays++;
                platformTick=time;
            } else if (time>=468 && time<643 && sound.getZ()>300 && sound.getZ()<850) onboardPlays++;
            else sources.merge("unexpected_ctcs",1,Integer::sum);
        }
        for (var field : sound.getClass().getDeclaredFields()) {
            if (field.getType() != E235DriveSynth.class && field.getType() != ApprovedPass.class) continue;
            try {
                field.setAccessible(true);
                var source = field.get(sound);
                if (source instanceof ApprovedPass track) {
                    passTrack=track;
                    passRate=sound.getPitch();
                    LOG.info("Pass QA start t={} pitch={} gain={}",time,passRate,sound.getVolume());
                }
                if (source instanceof E235DriveSynth) {
                    driveSound=sound;
                    drives.incrementAndGet();
                }
            } catch (ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
        }
        if (!id.getNamespace().equals("minecraft")) LOG.info("stream {} via {} drives={}",id,sound.getClass(),drives);
    }

    @SubscribeEvent public static void server(ServerTickEvent.Post event) {
        if (!ENABLED || !created || done || event.getServer().getPlayerList().getPlayers().isEmpty()) return;
        var level=event.getServer().overworld();
        var player=event.getServer().getPlayerList().getPlayers().getFirst();
        if (line==null) {
            var owner=FakePlayerFactory.get(level,new GameProfile(UUID.randomUUID(),"AudioQA"));
            owner.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
            line=new YamanoteLineQa(level,owner);
            player.setGameMode(GameType.SPECTATOR);
            player.connection.teleport(14,-59,530,90,0);
        }
        if (!built) {
            if (!line.build()) return;
            built=true;
            line.train().runtime.paused=true;
            LOG.info("Ready, powered={} trial={}", E235Power.energized(line.train()), E235SpeedCommand.set(level,line.train(),true));
        }
        var train=line.train();
        var first=train.carriages.getFirst().anyAvailableEntity();
        ++time;
        // Exercise both compressor edges through CTCS's reservoir governor.
        // Let the newly loaded cars around the trackside listener reach the client first.
        // Create can return the listener to the cab for a tick after dismounting.
        // Move the spectator again after that position correction, before the pressure cycle.
        if (time>=187 && time<215 && Math.abs(player.getZ()-452)>2) {
            player.stopRiding();
            player.connection.teleport(14,-59,452,90,0);
        }
        if (time>=219 && time<=296)
            net.createtraincontrol.train.TrainTraction.state(train).air.mainReservoir(time==296?880:725);
        if (time==235 || time==270 || time==304) {
            var state=net.createtraincontrol.train.TrainTraction.state(train);
            LOG.info("Pump QA tick={} reservoir={} running={} listener={} car={}", time,state.air.mainReservoir(),
                state.air.compressorRunning(),player.position(),train.carriages.get(3).anyAvailableEntity().position());
        }
        if (time == 1) {
            configurePa(level);
            player.setGameMode(GameType.CREATIVE);
            var desk=E235Layout.controlPosition(first.getContraption());
            var seat=first.toGlobalVector(desk.getCenter(),1);
            player.connection.teleport(seat.x,seat.y,seat.z,180,0);
            first.addSittingPassenger(player,first.getContraption().getSeats().size()-1);
            if (!first.startControlling(desk,player)) throw new IllegalStateException("Cannot operate test cab");
            first.setControllingPlayer(player.getUUID());
            cab=first.getId();
        }
        // Exercise the two manual callbacks while the listener is in range of the cab and the next car.
        if (time == 153) TrainBrakeRelease.manual(train,-9,-8);
        if (time == 160) {
            duplicateRelease = sources.containsKey("e235_brake_release");
            TrainBrakeRelease.manual(train,-8,0);
        }
        if (time == 173) {
            releaseBeforeDeparture=sources.getOrDefault("e235_brake_release",0);
            cabSession = TrainMascon.session(train)!=null;
            LOG.info("Cab session={} manual releases={} early={}",cabSession,releaseBeforeDeparture,duplicateRelease);
            cab=-1;
            TrainMascon.remove(train.id);
            first.setControllingPlayer(null);
            player.stopRiding();
            player.setGameMode(GameType.SPECTATOR);
            player.connection.teleport(14,-59,452,90,0);
        }
        if (time==325) player.connection.teleport(14,-59,478,90,0);
        if (time==340 || time==385) {
            player.setGameMode(GameType.CREATIVE);
            net.createrealtrain.YamanoteTrainQa.toggleCollector(train,player);
            player.setGameMode(GameType.SPECTATOR);
        }
        if (time==302 || time==410) LOG.info("At t={} compressors={} sources={}",time,
            net.createtraincontrol.train.TrainTraction.state(train).compressors, sources);
        if (time<420) return;
        if (time==420) {
            player.connection.teleport(14,-59,530,90,0);
            train.runtime.setSchedule(new Schedule(List.of(TrialLineQa.entry("駒込",6),
                TrialLineQa.entry("西日暮里",12)),false,0),false);
            train.throttle=FAST_RUN ? 1 : CITY_RUN ? .5625 : .75;
            com.simibubi.create.Create.RAILWAYS.markTracksDirty();
        }
        double speed=Math.abs(train.speed)*72;
        peak=Math.max(peak,speed);
        double z=train.carriages.getFirst().getLeadingPoint().getPosition(train.graph).z;
        if (z>1170 && z<1540 && time%4==0) {
            boolean high=false,low=false;
            for (int index:new int[]{2,5,8}) {
                var car=train.carriages.get(index).anyAvailableEntity();
                if (car==null) continue;
                float height=E235Power.collectorHeight(car);
                var pos=car.toGlobalVector(E235Layout.point(car.getContraption(),0,height,11),1);
                boolean onHigh=pos.z>1250 && pos.z<1350;
                boolean onLow=pos.z<1200 || pos.z>1400;
                if (onHigh && Math.abs(pos.y+53)<.035) high=true;
                if (onLow && Math.abs(pos.y+54)<.035) low=true;
                if (time%40==0) LOG.info("PS33 QA car={} z={} y={} h={} powered={}",11-index,pos.z,pos.y,height,E235Power.energized(train));
            }
            highContact|=high;
            lowContact|=low;
            separateContacts|=high && low;
        }
        if (time%150==0) LOG.info("t={} v={} z={} peak={} voices={} frames={} brakes={} sources={}",
            time,speed,z,peak,drives,VvvfAudio.STREAM_FRAMES,VvvfAudio.BRAKE_FRAMES,sources);
        if(time==468) {
            player.setGameMode(GameType.CREATIVE);
            var seat=first.toGlobalVector(E235Layout.center(first.getContraption()),1);
            player.connection.teleport(seat.x,seat.y+1.5,seat.z,180,0);
            first.addSittingPassenger(player,0);
        }
        if(time==497) net.createrealtrain.YamanoteTrainQa.announce(train);
        if(time==643) {
            player.stopRiding();
            player.setGameMode(GameType.SPECTATOR);
            player.connection.teleport(13.5,-59,817,90,0);
            checkingSlow=true;
        }
        if (z>845 && !trackside) {
            checkingSlow=false;
            earlyPass=passTrack!=null;
            LOG.info("Low speed check {} km/h: fast layers={}, pass={}, PA followed={}m",speed,overspeedSound,earlyPass,followed);
            trackside=true;
            player.connection.teleport(13.5,-59,1440,90,0);
        } else if (z>2000 && !terminus) {
            terminus=true;
            player.connection.teleport(13.5,-59,2505,90,0);
        }
        if (terminus && train.getCurrentStation()!=null && speed<.1) {
            dwell++;
            if (platformTick>0) {
                boolean open=false;
                for (int id=0; id<8; id++) open |= E235Layout.doorOpen(first.getContraption(),id);
                if (open) heardOpen=true;
                if (!open && closedAt<0) closedAt=time;
            }
            if (dwell==50) {
                var bank=line.platform("駒込").get(1);
                rider=YamanoteGateQa.insideDoor(level,bank);
                passenger=YamanoteGateQa.passenger(level,bank);
            }
        }
        // Keep the obstruction for 2.75 seconds from the first audible syllable. Server
        // ticks may run in bursts while the 11-car station chunks and sounds are loading.
        if (passenger!=null && warningStart>=0 && net.minecraft.Util.getMillis()-warningStart>=2750) {
            gateSelective = rider.isAlive() && YamanoteGateQa.onlyFirstObstruction(level,line.platform("駒込").get(1));
            passenger.discard();
            passenger=null;
            LOG.info("Platform warning played, passenger cleared at dwell={}, selective={}",dwell,gateSelective);
        }
        if (rider!=null && dwell>0 && speed>0) {
            rider.discard();
            rider=null;
        }
        if ((dwell>0 && speed>1 && ++departure>40) || dwell>550 || time>4200) done=true;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        var mc=Minecraft.getInstance();
        if (saved && mc.level==null && mc.getSingleplayerServer()==null) { mc.stop(); return; }
        if (!created && mc.screen instanceof TitleScreen && mc.getOverlay()==null) {
            created=true;
            mc.options.pauseOnLostFocus=false;
            mc.createWorldOpenFlows().createFreshLevel("e235-audio-"+System.currentTimeMillis(),
                new LevelSettings("E235 audio QA",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,
                    new GameRules(),WorldDataConfiguration.DEFAULT),new WorldOptions(235L,false,false),
                access->access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                    .value().createWorldDimensions(),mc.screen);
        }
        if (mc.level==null || mc.player==null || saved) return;
        if (driveSound!=null) maxDriveVolume=Math.max(maxDriveVolume,driveSound.getVolume());
        if (trackside && !marked && mc.screen==null && time>1500) {
            marked=true;
            for(int i=0;i<2;i++) KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_KP_3));
        }
        if (announcement!=null && mc.getSoundManager().isActive(announcement)
                && Math.abs(mc.player.getZ()-announcement.getZ())<3) {
            if (!Double.isFinite(initialZ)) initialZ=announcement.getZ();
            followed=Math.max(followed,Math.abs(announcement.getZ()-initialZ));
        }
        int id=cab;
        if (id>=0 && mc.level.getEntity(id) instanceof CarriageContraptionEntity body && body.getContraption()!=null) {
            if (++controls==1) {
                GLFW.glfwFocusWindow(mc.getWindow().getWindow());
                ControlsHandler.startControlling(body, E235Layout.controlPosition(body.getContraption()));
            }
            // Trigger the exterior PA manually. The second press must be ignored while busy.
            if (controls == 19 || controls == 31 || controls == 105) {
                int key = controls == 105 ? GLFW.GLFW_KEY_KP_7 : GLFW.GLFW_KEY_KP_6;
                MasconClient.captureKey(key,0,GLFW.GLFW_PRESS);
                MasconClient.captureKey(key,0,GLFW.GLFW_RELEASE);
            }
            // Wait out the 24-tick release tail. Faster repeats share a live source and
            // therefore would not each produce a new OpenAL stream event.
            if (controls>=12 && controls<164) {
                int index=(controls-12)/38;
                int offset=(controls-12)%38;
                if (offset==0 || offset==10) {
                    LOG.info("CAB KEY {} {} focus={} controls={}",KEYS[index],offset==0?"down":"up",
                        mc.isWindowActive(),ControlsHandler.getContraption()==body);
                    if (!NATIVE_KEYS) MasconClient.captureKey(KEYS[index],0,offset==0?GLFW.GLFW_PRESS:GLFW.GLFW_RELEASE);
                }
            }
        } else if (id<0 && controls>0 && ControlsHandler.getContraption()!=null) {
            ControlsHandler.stopControlling();
        }
        if (warning!=null && warning.isLooping() && net.minecraft.Util.getMillis()-warningStart>2400
                && mc.getSoundManager().isActive(warning)) warningHeld=true;
        if (!done && ++timeout<5500) return;
        boolean pass=cabSession && peak>88 && dwell>0 && drives.get()>0 && VvvfAudio.STREAM_FRAMES.get()>0
            && sources.getOrDefault("platform_stand_back_loop",0)==1 && warningHeld && gateSelective && departure>40
            && !sources.containsKey("platform_stand_back") && !mc.getSoundManager().isActive(warning)
            && !overspeedSound && !earlyPass && !duplicateRelease && releaseBeforeDeparture==1
            && sources.getOrDefault("e235_emergency",0)==1 && followed>16
            && sources.getOrDefault("e235_departure_ja",0)==1
            && !sources.containsKey("e235_departure_metan") && !sources.containsKey("unexpected_ctcs")
            && platformPlays==1 && onboardPlays==1 && heardOpen && closedAt-platformTick>35
            && lowContact && highContact && separateContacts
            && (FAST_RUN ? peak>145 && passRate>1.17 : CITY_RUN ? peak<92 && Math.abs(passRate-.75)<.02
                : Math.abs(passRate-1)<.02)
            && sources.getOrDefault("e235.pass_rapid_11",0)==1 && passTrack!=null && passTrack.fullyRead()
            && maxDriveVolume>.5f
            && VvvfAudio.BRAKE_FRAMES.get()>0 && sources.containsKey("e235.stop")
            && sources.getOrDefault("e235_brake_release",0)==2 && sources.containsKey("platform_close")
            && sources.containsKey("car_door_open") && sources.containsKey("car_door_close")
            && sources.containsKey("e235.brake_apply") && sources.containsKey("e235.brake_rub")
            && sources.containsKey("e235.compressor_start") && sources.containsKey("e235.compressor_loop")
            && sources.containsKey("e235.compressor_end") && sources.containsKey("e235.pantograph_up")
            && sources.containsKey("e235.pantograph_down")
            && sources.getOrDefault("e235.horn_normal",0)==2 && sources.getOrDefault("e235.horn_emergency",0)==2
            && sources.containsKey("e235.joint_balanced")
            && sources.keySet().stream().anyMatch(k->k.startsWith("e235.joint_shibuya_"));
        LOG.info("AUDIO QA {} peak={} drives={} passComplete={} frames={} brakes={} sources={}",pass?"PASS":"FAIL",peak,drives,
            passTrack!=null && passTrack.fullyRead(),
            VvvfAudio.STREAM_FRAMES,VvvfAudio.BRAKE_FRAMES,sources);
        LOG.info("CTCS QA platform={} cabin={} open={} time to close={} ticks",platformPlays,onboardPlays,heardOpen,closedAt-platformTick);
        LOG.info("PS33 QA low={} high={} simultaneous={}",lowContact,highContact,separateContacts);
        LOG.info("Pass QA max drive volume={} initial pitch={}",maxDriveVolume,passRate);
        done=saved=true;
        mc.level.disconnect();
        mc.disconnect();
    }
}
