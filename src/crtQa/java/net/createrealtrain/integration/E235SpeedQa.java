package net.createrealtrain.integration;

import com.simibubi.create.Create;
import net.createtraincontrol.train.TrainAssemblyData;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E235Power;
import net.createrealtrain.E235SpeedCommand;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.LoggerFactory;

/** Runs against a copy of the released 0.2.7 world. */
@EventBusSubscriber(modid = "createrealtrain")
public final class E235SpeedQa {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger("E235-Speed-QA");
    private static int phase;
    private static long started;
    private static double outward, inward;

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        if (!Boolean.getBoolean("createrealtrain.speedQa") || phase < 0) return;
        var server=e.getServer();
        try {
            var world=server.overworld();
            var train=Create.RAILWAYS.trains.values().stream().filter(t -> t.carriages.size()==11).findFirst().orElse(null);
            if (train==null) return;
            var stop=train.getCurrentStation();
            double speed=Math.abs(train.speed)*72;
            if (phase==0) {
                for (var c : train.carriages) {
                    var entity=c.anyAvailableEntity();
                    if (entity==null || entity.getContraption()==null) return;
                    if (entity.getContraption().getBlocks().values().stream().anyMatch(b ->
                        BuiltInRegistries.BLOCK.getKey(b.state().getBlock()).getPath().matches("underfloor_(sic_vvvf|ats)")))
                        throw new IllegalStateException("Legacy machine still in visible contraption");
                }
                var recapture=net.createtraincontrol.train.TrainAssembly.capture(world,train);
                if (!recapture.soundProfile().equals("mitsubishi_sic") || recapture.cars().stream().mapToInt(c->c.ats()).sum()!=2
                        || recapture.cars().stream().mapToInt(c->c.sic()).sum()!=9)
                    throw new IllegalStateException("Native onboard equipment missing after legacy migration");
                if (stop==null || !stop.name.equals("西日暮里")) return;
                if (!"speed_express".equals(E235SpeedCommand.set(world,train,true)))
                    throw new IllegalStateException("Route was not recognized");
                server.tickRateManager().setTickRate(100);
                started=world.getGameTime();
                phase=1;
            }
            if (world.getGameTime()-started>24000) throw new IllegalStateException("Trial timed out");
            if (world.getGameTime()%500==0) LOG.info("phase={} stop={} speed={} target={} max={} live={}",phase,
                stop==null ? "-" : stop.name, speed,train.targetSpeed*72,train.maxSpeed()*72,E235Power.energized(train));
            if (phase==1) {
                outward=Math.max(outward,speed);
                if (stop!=null && stop.name.equals("駒込")) phase=2;
            } else if (phase==2) {
                inward=Math.max(inward,speed);
                if (stop!=null && stop.name.equals("西日暮里")) {
                    if (outward<159.9 || inward<159.9 || Math.max(outward,inward)>160.1)
                        throw new IllegalStateException("Measured speed "+outward+" / "+inward);
                    E235SpeedCommand.set(world,train,false);
                    var normal=TrainAssemblyData.get(world).getOrCapture(world,train);
                    if (Math.abs(normal.performance().nominalSpeed()*72-90)>.01 || train.runtime.getSchedule().entries.size()!=12)
                        throw new IllegalStateException("Original route/speeds did not restore");
                    LOG.info("E235 SPEED PASS outbound={} inbound={}, 11 cars, 90 km/h local timetable restored",outward,inward);
                    phase=-1;
                    server.tickRateManager().setTickRate(20);
                    server.halt(false);
                }
            }
        } catch (RuntimeException failure) {
            LOG.error("E235 SPEED FAIL",failure);
            phase=-1;
            server.halt(false);
        }
    }
}
