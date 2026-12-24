package net.createrealtrain.integration;

import com.mojang.authlib.GameProfile;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createtraincontrol.train.MasconInputPacket;
import net.createtraincontrol.train.TrainAssemblyData;
import net.createtraincontrol.train.TrainMascon;
import net.createtraincontrol.train.TrainTraction;
import net.createrealtrain.E235Interaction;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E235Power;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.LoggerFactory;

/** Replay an ordinary physical CFS mascon session on an unmodified 0.2.7 test save. */
@EventBusSubscriber(modid="createrealtrain")
public final class E235MasconQa {
    private static CarriageContraptionEntity cab;
    private static ServerPlayer driver;
    private static BlockPos desk;
    private static int age;
    private static long moving;
    private static double peak;
    private static final org.slf4j.Logger LOG=LoggerFactory.getLogger("E235-Cab-QA");

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        if (!Boolean.getBoolean("createrealtrain.masconQa") || age<0) return;
        var server=e.getServer();
        var world=server.overworld();
        try {
            var train=Create.RAILWAYS.trains.values().stream().filter(t -> t.carriages.size()==11).findFirst().orElse(null);
            if (train==null) return;
            if (cab==null) {
                if (train.carriages.stream().anyMatch(c -> c.anyAvailableEntity()==null)) return;
                if (!E235Power.energized(train) || train.getCurrentStation()==null) return;
                cab=train.carriages.getFirst().anyAvailableEntity();
                desk=E235Layout.controlPosition(cab.getContraption());
                driver=FakePlayerFactory.get(world,new GameProfile(train.owner,"E235Debug"));
                driver.setPos(cab.toGlobalVector(desk.getCenter(),1));
                if (!cab.startControlling(desk,driver)) throw new IllegalStateException("Cannot operate the cab");
                cab.setControllingPlayer(driver.getUUID());
                for (var car:train.carriages) for (int i=0;i<8;i++)
                    E235Interaction.setDoor(car.anyAvailableEntity(),i,false);
                server.tickRateManager().setTickRate(100);
                LOG.info("Beginning native cab test, actual schedule throttle {} and service ceiling {}",train.throttle,
                    TrainAssemblyData.get(world).getOrCapture(world,train).performance().nominalSpeed()*72);
            }
            age++;
            if (age>6000) throw new IllegalStateException("P5 did not reach 160: "+peak);
            driver.setPos(cab.toGlobalVector(desk.getCenter(),1));
            TrainMascon.receive(driver,new MasconInputPacket(cab.getId(),desk,age<140 ? 0 : Math.min(5,(age-140)/5+1),1,false,age,false));
            var session=TrainMascon.session(train);
            if (session==null && age>20) throw new IllegalStateException("Native driver session lost");
            if (train.navigation.destination!=null || !train.runtime.paused) throw new IllegalStateException("Auto-navigation is driving");
            double speed=Math.abs(train.speed)*72;
            if (moving==0 && speed>.01) moving=world.getGameTime();
            peak=Math.max(speed,peak);
            if (age%200==0) LOG.info("age={} notch={} speed={} powerLimit={} target={} vLive={} z={}",
                age,session==null ? -99 : session.notch(),speed,train.maxSpeed()*72,train.targetSpeed*72,
                E235Power.energized(train),cab.getZ());
            if (peak>=159.9) {
                if (Math.abs(train.throttle-.73)>.001 || Math.abs(TrainAssemblyData.get(world).getOrCapture(world,train).performance().nominalSpeed()*72-90)>.01)
                    throw new IllegalStateException("Manual changed service settings");
                int ticks=(int)(world.getGameTime()-moving);
                double actual=peak;
                TrainMascon.remove(train.id);
                cab.setControllingPlayer(null);
                TrainTraction.update(world,train);
                double restored=TrainTraction.state(train).assembly.performance().nominalSpeed()*72;
                if (Math.abs(restored-90)>.01) throw new IllegalStateException("Manual curve did not release");
                LOG.info("E235 MANUAL PASS notch=P5 forward={} ticks={} reusedThrottle={} restoredService={}",actual,ticks,train.throttle,restored);
                age=-1;
                server.tickRateManager().setTickRate(20);
                server.halt(false);
            }
        } catch (RuntimeException failure) {
            LOG.error("E235 MANUAL FAIL",failure);
            age=-1;
            server.halt(false);
        }
    }
}
