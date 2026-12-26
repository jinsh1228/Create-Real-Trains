package net.createrealtrain;

import com.mojang.authlib.GameProfile;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.Create;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;
import net.createtraincontrol.train.MasconInputPacket;
import net.createtraincontrol.train.TrainMascon;
import net.createtraincontrol.train.TrainTraction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.LoggerFactory;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class Seibu2071GameTests {
    @GameTest(template="formation_yard",batch="seibu_2071",timeoutTicks=565)
    public static void eightCarKiyoseTrainRunsOnTheWire(GameTestHelper h) {
        var world=h.getLevel();
        var first=h.absolutePos(new BlockPos(5,3,22));
        var addedTickets=new ArrayList<ChunkPos>();
        int trackChunk=first.getX()>>4;
        for (int z=(first.getZ()-128)>>4;z<=(first.getZ()+231)>>4;z++) {
            var chunk=new ChunkPos(trackChunk,z);
            if (!world.getForcedChunks().contains(chunk.toLong()) && world.setChunkForced(chunk.x,chunk.z,true))
                addedTickets.add(chunk);
        }
        for (int z=-122;z<=224;z++) {
            var rail=first.south(z);
            for (int x=-2;x<=2;x++) for (int y=0;y<=6;y++) {
                var pos=rail.offset(x,y,0);
                if (world.getBlockState(pos).is(Blocks.BARRIER)) world.removeBlock(pos,false);
            }
            world.setBlockAndUpdate(rail.below(),Blocks.SMOOTH_STONE.defaultBlockState());
            world.setBlockAndUpdate(rail,AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE,TrackShape.ZO));
        }
        var battery=E235TestPower.build(world,first,-119,222,true);
        var driver=new Driver(world);
        driver.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        class Trial {
            Train train;
            CarriageContraptionEntity cab;
            BlockPos desk;
            double startedAt;

            void place() {
                h.assertTrue(E235TestPower.voltage(world,battery,E235TestPower.LIVE_VOLTAGE),"Physical catenary test supply");
                driver.setPos(first.getX()+4,first.getY()+1,first.getZ());
                driver.setYRot(180);
                var before=Set.copyOf(Create.RAILWAYS.trains.keySet());
                var kit=new ItemStack(E235Stock.SEIBU_CAB.get());
                driver.setItemInHand(InteractionHand.MAIN_HAND,kit);
                kit.useOn(new UseOnContext(driver,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(first),Direction.UP,first,false)));
                train=Create.RAILWAYS.trains.values().stream().filter(t->!before.contains(t.id) && t.owner.equals(driver.getUUID()))
                    .findFirst().orElseThrow();
                h.assertTrue(kit.isEmpty() && Seibu2071.is(train),"Seibu kit must consume one craft and dispatch a native cab");
            }

            void append(boolean last) {
                var rear=train.carriages.getLast().anyAvailableEntity();
                int length=train.carriages.size();
                h.assertTrue(rear!=null,"Carriage " + length + " must be tracked during coupling");
                var kit=new ItemStack(last ? E235Stock.SEIBU_CAB.get() : E235Stock.SEIBU_MOTOR.get());
                driver.message="";
                E235FormationGameTests.clickEnd(h,rear,driver,kit);
                h.assertTrue(kit.isEmpty(),"Could not couple carriage " + (length+1) + " " + driver.message);
            }

            void inspect() {
                cab=train.carriages.getFirst().anyAvailableEntity();
                h.assertTrue(train.doubleEnded && train.carriages.stream().map(Seibu2071::number).toList().equals(Seibu2071.NUMBERS),
                    "8 vehicles in their 2071F positions");
                h.assertTrue(java.util.stream.IntStream.range(0, train.carriages.size())
                        .filter(index -> E235Power.raised(train, index)).boxed().toList().equals(java.util.List.of(1, 3, 5)),
                    "PT7116 collectors belong to 2171, 2271 and 2371");
                h.assertTrue(E235Power.setCar(train, driver, 7, false) && !E235Power.raised(train, 1)
                        && E235Power.raised(train, 3) && E235Power.raised(train, 5)
                        && !E235Power.setCar(train, driver, 8, true),
                    "Isolate one present pickup, leave adjacent cars unchanged and reject cab cars");
                h.assertTrue(E235Power.setCar(train, driver, 7, true), "Restore isolated PT7116");
                var assembly=TrainTraction.state(train).assembly;
                h.assertTrue(assembly.valid() && assembly.ratedElectric()==3_120_000
                        && assembly.cars().stream().allMatch(c->c.gto()+c.igbt()+c.sic()==0),
                    "6M2T electrical rating uses 24 DC motors");
                var c=cab.getContraption();
                var reload=Contraption.fromNBT(world,c.writeNBT(world.registryAccess(),false),false);
                h.assertTrue(Seibu2071.number(reload)==2071 && c.getSeats().size()==46,
                    "Seibu surface palette, seat anchors and car number survive native NBT");
                double z=E235Layout.passengerDoorZ(c,4);
                var outside=cab.toGlobalVector(E235Layout.point(c,3.55,3.35,z),1);
                var inside=cab.toGlobalVector(E235Layout.point(c,1.35,3.35,z),1);
                h.assertTrue(E235Shell.firstHit(world,outside,inside)!=null,"Closed Seibu leaf blocks rays at the actual doorway");
                E235Interaction.setDoor(cab,4,true);
                E235Interaction.setDoor(cab,Seibu2071.FRONT_DOOR,true);
                h.assertTrue(E235Layout.doorOpen(c,Seibu2071.FRONT_DOOR),"Front gangway leaf has an independent control");
            }

            void boardAndClose() {
                var c=cab.getContraption();
                double z=E235Layout.passengerDoorZ(c,4);
                var outside=cab.toGlobalVector(E235Layout.point(c,3.55,3.35,z),1);
                var inside=cab.toGlobalVector(E235Layout.point(c,1.35,3.35,z),1);
                h.assertTrue(E235Shell.firstHit(world,outside,inside)==null,"Open cylinder-driven leaf clears the entrance");
                E235Interaction.setDoor(cab,4,false);
                E235Interaction.setDoor(cab,Seibu2071.FRONT_DOOR,false);
                desk=E235Layout.controlPosition(c);
                driver.setPos(cab.toGlobalVector(desk.getCenter(),1));
                h.assertTrue(cab.startControlling(desk,driver),"Seibu cab starts native controls");
                cab.setControllingPlayer(driver.getUUID());
                startedAt=cab.getZ();
            }

            void takePower(int sequence) {
                driver.setPos(cab.toGlobalVector(desk.getCenter(),1));
                if (sequence==260) {
                    h.assertTrue(E235Power.energized(train),"Stopped pantographs must contact the live wire " + reading());
                    h.assertTrue(TrainMascon.authorized(driver,cab,desk),"CRT must accept the driver in the powered cab");
                }
                int notch=Math.min(5,(sequence-260)/5);
                TrainMascon.receive(driver,new MasconInputPacket(cab.getId(),desk,notch,1,false,sequence,false));
                if (sequence==310) h.assertTrue(TrainMascon.session(train)!=null && TrainMascon.session(train).notch()==5,
                    "CRT must retain the driving session " + reading());
            }

            void finish() {
                h.assertTrue(Math.abs(train.speed)*72>18 && Math.abs(cab.getZ()-startedAt)>25 && !train.derailed
                        && E235Power.energized(train),"The complete consist must take power in the CRT driving session " + reading());
                double cap=TrainTraction.state(train).assembly.performance().nominalSpeed()*72;
                h.assertTrue(Math.abs(cap-Seibu2071.MAX_SPEED)<.2,"Seibu stock keeps its own 105 km/h speed limit, got " + cap);
                LoggerFactory.getLogger(Seibu2071GameTests.class).info("2071F traction verified {}", reading());
                TrainMascon.remove(train.id);
                cab.setControllingPlayer(null);
                for (var chunk:addedTickets) world.setChunkForced(chunk.x,chunk.z,false);
                h.succeed();
            }

            String reading() {
                var traction=TrainTraction.state(train);
                return "speed=" + 72*train.speed + " travel=" + Math.abs(cab.getZ()-startedAt)
                    + " feeder=" + net.createtraincontrol.power.RailPower.voltage(train) + " traction=" + traction.voltage + " watts=" + traction.mechanicalWatts
                    + " stall=" + train.carriageWaitingForChunks
                    + " release=" + traction.release.holding() + " driver=" + cab.getControllingPlayer().isPresent();
            }
        }
        var trial=new Trial();
        h.runAtTickTime(26,trial::place);
        for (int i=0;i<7;i++) {
            boolean last=i==6;
            h.runAtTickTime(43+15*i,()->trial.append(last));
        }
        h.runAtTickTime(160,trial::inspect);
        h.runAtTickTime(215,trial::boardAndClose);
        for (int i=260;i<542;i++) {
            int sequence=i;
            h.runAtTickTime(i,()->trial.takePower(sequence));
        }
        h.runAtTickTime(543,trial::finish);
    }

    private static final class Driver extends FakePlayer {
        String message="";

        Driver(ServerLevel world) {
            super(world,new GameProfile(UUID.randomUUID(),"Seibu2071-QA"));
        }

        @Override
        public void displayClientMessage(Component message,boolean actionBar) {
            this.message=message.getString();
        }
    }
}
