package net.createrealtrain.integration;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.createrealtrain.E235Auxiliary;
import net.createrealtrain.E235Emergency;
import net.createrealtrain.E235Formation;
import net.createrealtrain.audio.DepartureRequest;
import net.createtraincontrol.announce.BroadcastRule;
import net.createtraincontrol.announce.BroadcastRules;
import net.createtraincontrol.announce.Var;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

final class OnboardAnnouncements {
    private static final Map<Train,OnboardAnnouncements> states=new WeakHashMap<>();
    private static final UUID CHANNEL=UUID.fromString("64f293ad-e235-4a3d-b871-c72e46fdbd44");
    private String station="";
    private int departure=-1;
    private int busyUntil;
    private String pendingDeparture = "";
    private long announcedApproach = Long.MIN_VALUE;
    private int retryAt;
    private final String[] names={"","","","",""};
    private String line="", terminal="";

    static void commands(RegisterCommandsEvent event) {
        var program=Commands.argument("program",StringArgumentType.word())
            .suggests((ctx,builder)->SharedSuggestionProvider.suggest(E235PaLibrary.programs.keySet(),builder))
            .executes(ctx->manual(ctx.getSource(),StringArgumentType.getString(ctx,"program"),""))
            .then(Commands.argument("words",StringArgumentType.greedyString())
                .executes(ctx->manual(ctx.getSource(),StringArgumentType.getString(ctx,"program"),StringArgumentType.getString(ctx,"words"))));
        event.getDispatcher().register(Commands.literal("e235").then(Commands.literal("pa").then(program)));
    }

    private static int manual(CommandSourceStack source,String id,String words) {
        var player=source.getPlayer();
        if (player==null) return 0;
        CarriageContraptionEntity cab=player.getVehicle() instanceof CarriageContraptionEntity ride ? ride : null;
        if (cab==null || !DepartureRequest.inCab(player,cab)) {
            cab=player.serverLevel().getEntitiesOfClass(CarriageContraptionEntity.class,
                player.getBoundingBox().inflate(32),car->DepartureRequest.inCab(player,car)).stream().findFirst().orElse(null);
        }
        if (cab==null) {
            source.sendFailure(Component.literal("E235系の乗務員席か運転台から操作してください"));
            return 0;
        }
        var train=cab.getCarriage().train;
        var state=states.computeIfAbsent(train,t->new OnboardAnnouncements());
        var values=state.names.clone();
        if (id.equals("welcome") || id.equals("rapid")) {
            values[0]=state.terminal;
            values[2]=state.line;
        }
        if (!words.isBlank()) {
            var override=words.split("\\|",-1);
            if (override.length>5) {
                source.sendFailure(Component.literal("指定順　駅A | 駅B | 路線1 | 路線2 | 駅番号"));
                return 0;
            }
            if (!override[0].isBlank()) values[4]="";
            for (int i=0;i<override.length;i++) if (!override[i].isBlank()) values[i]=override[i].strip();
        }
        try {
            var title=state.play(source.getServer(),train,id,values);
            source.sendSuccess(()->Component.literal("車内放送　"+title),false);
            return 1;
        } catch (IllegalArgumentException e) {
            source.sendFailure(Component.literal(e.getMessage()));
            return 0;
        }
    }

    // Sampled once per consist using the same non-technical stops as the passenger displays.
    static void tick(MinecraftServer server,Train train,DestinationNames.Route route,PassengerInfo info,String nextKey) {
        if (!E235Formation.isE235(train) || E235PaLibrary.programs.isEmpty()) return;
        var state=states.computeIfAbsent(train,t->new OnboardAnnouncements());
        var next=route.next().ja();
        var stops=info.stops();
        String second="";
        for (int i=0;i+1<stops.size();i++) if (stops.get(i).name().equals(route.next())) {
            second=stops.get(i+1).name().ja();
            break;
        }
        var transfers=info.transfers();
        state.terminal=route.terminal().ja();
        state.line=info.line();
        state.names[0]=next;
        state.names[1]=second;
        state.names[2]=transfers.isEmpty() ? info.line() : transfers.get(0).ja();
        state.names[3]=transfers.size()>1 ? transfers.get(1).ja() : "";
        state.names[4]=PassengerInfo.code(nextKey);
        int tick=server.getTickCount();
        boolean scheduled = train.runtime.getSchedule() != null && !train.runtime.completed && !train.runtime.paused
            && !train.derailed && train.navigation.destination != null && nextKey.equals(train.navigation.destination.name);
        String cue = state.cue(tick, route.current().ja(), Math.abs(train.speed), next,
            scheduled ? nextKey : "", info.approaching(), info.displaySince());
        if (cue.isEmpty() || tick < state.retryAt || !available(server, train, state.busyUntil)
                || !net.createtraincontrol.train.TrainTraction.supplied(train)) return;
        var phase = cue.equals("arrival") ? BroadcastRule.Kind.INTERIOR_ARRIVING : BroadcastRule.Kind.INTERIOR;
        for (var rule : BroadcastRules.snapshot()) {
            if (rule.kind() == phase && !rule.parts().isEmpty() && rule.forStation(nextKey)) {
                state.consumed(cue, info.displaySince());
                return;
            }
        }
        var words=BroadcastRules.wordSnapshot();
        if (E235PaLibrary.word(words,Var.STATION,next).isEmpty()
                && (!E235PaLibrary.word(words,Var.STATION,nextKey).isEmpty()
                    || StationVoices.station(server,nextKey)!=null)) state.names[0]=nextKey;
        String id=cue+switch(info.side()) { case "left" -> "_left"; case "right" -> "_right"; default -> ""; };
        // The numbered versions of next_left/right contain the Yamanote code prefix.
        var values=state.names.clone();
        if (!values[4].startsWith("JY")) values[4]="";
        try {
            state.play(server,train,id,values);
            state.consumed(cue, info.displaySince());
            com.mojang.logging.LogUtils.getLogger().debug("E235 onboard {} to {} on {}",id,nextKey,train.id);
        } catch (IllegalArgumentException missing) {
            // A custom station recording may still be generating. Retry only within the same LCD phase.
            state.retryAt = tick + 40;
            com.mojang.logging.LogUtils.getLogger().debug("Waiting for E235 PA to {}: {}",nextKey,missing.getMessage());
        }
    }

    /** Keep only the current leg. Approaching replaces a delayed departure, even on very short runs.
     * The caller acknowledges a cue only after playback starts or a configured custom rule takes it. */
    String cue(int tick, String current, double speed, String next, String target, boolean approaching, long since) {
        boolean leaving = due(tick, current, speed, next);
        if (target.isBlank() || next.isBlank() || !current.isBlank() && speed < .002) {
            pendingDeparture = "";
            retryAt = 0;
            return "";
        }
        if (approaching) {
            pendingDeparture = "";
            return speed >= .006 && since != announcedApproach ? "arrival" : "";
        }
        if (!pendingDeparture.equals(target)) pendingDeparture = "";
        if (leaving) pendingDeparture = target;
        return speed >= .006 && !pendingDeparture.isBlank() ? "next" : "";
    }

    void consumed(String cue, long since) {
        if (cue.equals("arrival")) announcedApproach = since;
        pendingDeparture = "";
        retryAt = 0;
    }

    boolean due(int tick,String current,double speed,String next) {
        if (!current.isBlank() && speed<.002) {
            station=current;
            departure=-1;
        }
        if (station.isEmpty() || speed<.006) return false;
        if (departure<0) departure=tick;
        if (tick-departure<40) return false;
        boolean announce=!next.isBlank() && !next.equals(station);
        station="";
        return announce;
    }

    private static boolean available(MinecraftServer server,Train train,int until) {
        return server.getTickCount()>=until && !E235Emergency.shown(train)
            && E235Auxiliary.supply(train)!=E235Auxiliary.Supply.DARK;
    }

    String play(MinecraftServer server,Train train,String id,String[] values) {
        var program=switch(id) {
            case "arrival","arrival_left","arrival_right" -> YamanotePa.approach(id);
            default -> E235PaLibrary.programs.get(id);
        };
        if (program==null) throw new IllegalArgumentException("放送が見つかりません　"+id);
        if (!available(server,train,busyUntil)) throw new IllegalArgumentException("放送中または電源が入っていません");
        var sequence=E235PaLibrary.resolve(server,program,values);
        var rule=new BroadcastRule(CHANNEL,BroadcastRule.Kind.INTERIOR,"","","",sequence.parts(),
            100,32,BroadcastRule.Trigger.AFTER_DEPARTURE,0,false);
        net.createtraincontrol.announce.TrainBroadcasts.playInterior(server,train,net.createtraincontrol.announce.TrainBroadcasts.labels(train),
            train.navigation.destination,rule);
        busyUntil=server.getTickCount()+sequence.ticks();
        return program.title();
    }
}
