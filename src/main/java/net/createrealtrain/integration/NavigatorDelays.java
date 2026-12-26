package net.createrealtrain.integration;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import net.createtraincontrol.compat.Mods;
import net.createtraincontrol.lcd.compat.PassengerNavigator;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.createrealtrain.integration.DestinationNames.Name;
import net.createrealtrain.integration.ServiceInformation.Bulletin;
import net.createrealtrain.integration.ServiceInformation.Cause;
import net.createrealtrain.integration.ServiceInformation.Kind;
import net.minecraft.server.MinecraftServer;

/** Sample the Navigator disruption list once a second, never once per car or client. */
final class NavigatorDelays {
    private record Report(UUID train, String line, int minutes, Cause cause) {}
    private record Frame(int tick, List<Report> reports) {}
    private static final Map<MinecraftServer,Frame> frames=new WeakHashMap<>();
    private NavigatorDelays() {}

    static int minutes(long ticks) {
        return Mods.NAVIGATOR ? PassengerNavigator.minutes(ticks) : (int) Math.clamp(Math.round(ticks * .06), 0, 1440);
    }

    private static Frame read(int tick) {
        try {
            return new Frame(tick, PassengerNavigator.reports().stream()
                .map(r -> new Report(r.train(), r.line(), r.minutes(), Cause.from(r.cause()))).toList());
        } catch (LinkageError e) {
            return new Frame(tick, List.of());
        }
    }

    static int rank(boolean own, boolean sameGraph, String line, Name self, Collection<Name> transfers) {
        if (own) return 3;
        if (!sameGraph || line.isBlank()) return 0;
        String ja=DestinationNames.line(null,line).ja();
        if (ja.equals(self.ja())) return 2;
        return transfers.stream().anyMatch(t->t.ja().equals(ja)) ? 1 : 0;
    }

    static Bulletin forTrain(MinecraftServer server, Train train, Name self, Collection<Name> transfers) {
        if (!Mods.NAVIGATOR) {
            return ServiceInformation.NONE;
        }
        Frame frame=frames.get(server);
        int tick=server.getTickCount();
        if (frame==null || tick-frame.tick>=20 || tick<frame.tick) {
            frame=read(tick);
            frames.put(server,frame);
        }
        int priority=0;
        Report best=null;
        for (var report:frame.reports) {
            Train other=Create.RAILWAYS.trains.get(report.train);
            int score=rank(train.id.equals(report.train),other!=null && train.graph!=null && train.graph==other.graph,
                report.line,self,transfers);
            if (score==0 || score<priority) continue;
            if (score==priority && (report.minutes<best.minutes ||
                    report.minutes==best.minutes && report.train.compareTo(best.train)>=0)) continue;
            best=report;
            priority=score;
        }
        if (best==null) return ServiceInformation.NONE;
        return new Bulletin(Kind.DELAY,priority==3?"":best.line,best.minutes,best.cause);
    }
}
