package net.createrealtrain.integration;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import de.mrjulsen.crn.api.core.RailwayBackendApi;
import de.mrjulsen.mcdragonlib.util.time.DLTime;
import de.mrjulsen.mcdragonlib.util.time.VanillaTimeSystem;
import java.util.ArrayList;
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
        // Same clock and time system as the Navigator / CTCS time shown in the header.
        double value=DLTime.fromGameTicks(ticks,VanillaTimeSystem.INSTANCE)
            .toGameMinutes(DLTime.defaultTimeSystem());
        return (int)Math.clamp(Math.round(value),0,1440);
    }

    private static Frame read(int tick) {
        if (!RailwayBackendApi.isActive()) return new Frame(tick,List.of());
        List<Report> reports=new ArrayList<>();
        for (var report:RailwayBackendApi.getDisruptions()) {
            // A single cancelled run does not imply a line-wide suspension.
            if (!report.delayed() || report.cancelled() || report.currentDelay()<=0) continue;
            String line=RailwayBackendApi.getTrain(report.trainId()).filter(t->t.hasLine())
                .map(t->t.line().name()).orElse("");
            var cause=report.primaryCause().map(c->c.causeId())
                .filter(id->id.getNamespace().equals("createrailwaysnavigator"))
                .map(id->Cause.from(id.getPath())).orElse(Cause.UNKNOWN);
            reports.add(new Report(report.trainId(),line,minutes(report.currentDelay()),cause));
        }
        return new Frame(tick,List.copyOf(reports));
    }

    static int rank(boolean own, boolean sameGraph, String line, Name self, Collection<Name> transfers) {
        if (own) return 3;
        if (!sameGraph || line.isBlank()) return 0;
        String ja=DestinationNames.line(null,line).ja();
        if (ja.equals(self.ja())) return 2;
        return transfers.stream().anyMatch(t->t.ja().equals(ja)) ? 1 : 0;
    }

    static Bulletin forTrain(MinecraftServer server, Train train, Name self, Collection<Name> transfers) {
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
