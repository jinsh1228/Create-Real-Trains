package net.createrealtrain.platform;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.Create;
import com.simibubi.create.content.decoration.slidingDoor.DoorControl;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import net.createrealtrain.E235Interaction;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E235Stock;
import net.createrealtrain.diy.PassengerDoorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class PlatformGameTests {
    @GameTest(template="rail_yard", batch="diy_platform", timeoutTicks=235)
    public static void independentPlatformGate(GameTestHelper h) {
        var world=h.getLevel();
        var floor=h.absolutePos(new BlockPos(3,5,12));
        var anchor=floor.above();
        var signal=anchor.east(3).north();
        var player=FakePlayerFactory.get(world,new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"gate-builder"));
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(anchor.south(2)));
        player.setYRot(Direction.NORTH.toYRot());
        for (int x=0;x<4;x++) world.setBlockAndUpdate(floor.east(x),Blocks.STONE.defaultBlockState());
        var item=PlatformDoors.DIY_GATE_ITEM.get();
        var kit=new ItemStack(item);
        world.setBlockAndUpdate(anchor.east(3).above(),Blocks.GLASS.defaultBlockState());
        h.assertTrue(!click(player,kit,floor).consumesAction() && kit.getCount()==1 && world.isEmptyBlock(anchor),
            "A blocked upper corner must prevent the entire gate placement");
        world.removeBlock(anchor.east(3).above(),false);
        h.assertTrue(click(player,kit,floor).consumesAction() && kit.isEmpty(),"One kit must place the independent gate on ordinary stone");
        class Trial {
            void checkState(boolean open,int step) {
                for (int x=0;x<4;x++) for (int y=0;y<2;y++) {
                    var state=world.getBlockState(anchor.east(x).above(y));
                    h.assertTrue(state.is(PlatformDoors.DIY_GATE.get()) && state.getValue(PassengerDoorBlock.SECTION)==x
                        && state.getValue(PassengerDoorBlock.ROW)==y && state.getValue(PassengerDoorBlock.OPEN)==open
                        && state.getValue(PassengerDoorBlock.STEP)==step,"An individual platform gate section is out of sync: "+state);
                }
            }
            boolean collision(double x,double y) {
                var pos=anchor.east((int)Math.floor(x)).above((int)Math.floor(y));
                var mid=Vec3.atLowerCornerOf(anchor).add(x,y,.5);
                return world.getBlockState(pos).getCollisionShape(world,pos).clip(mid.add(0,0,-.50),mid.add(0,0,.50),pos)!=null;
            }
            void clickPanel() {
                player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
                var pos=anchor.east(3).above();
                var hit=new BlockHitResult(Vec3.atLowerCornerOf(pos).add(.8,.16,.62),Direction.SOUTH,pos,false);
                h.assertTrue(player.gameMode.useItemOn(player,world,ItemStack.EMPTY,InteractionHand.MAIN_HAND,hit).consumesAction(),
                    "A cabinet button must work without a parked train");
            }
            void powerOn() {
                checkState(false,0);
                h.assertTrue(collision(2.02,1.2) && !collision(2.02,1.45),"Closed gate must cover the passage up to its low Yamanote sill");
                world.setBlockAndUpdate(signal,Blocks.REDSTONE_BLOCK.defaultBlockState());
            }
            void opened() {
                checkState(true,8);
                h.assertTrue(!collision(.75,.8) && !collision(3.25,.8) && collision(.72,.8) && collision(3.28,.8),
                    "Two 0.7375-block housings must leave a 2.525-block clear opening");
                world.removeBlock(signal,false);
            }
            void mine() {
                checkState(true,8);
                h.assertTrue(player.gameMode.destroyBlock(anchor.east(2).above()),"The upper section must break normally");
            }
            void checkRecovery() {
                for(int x=0;x<4;x++) for(int y=0;y<2;y++) h.assertTrue(world.isEmptyBlock(anchor.east(x).above(y)),
                    "The dismantled unit left behind part of the gate");
                var bounds=new net.minecraft.world.phys.AABB(anchor).minmax(new net.minecraft.world.phys.AABB(anchor.east(3).above())).inflate(1);
                int items=world.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,bounds).stream()
                    .map(net.minecraft.world.entity.item.ItemEntity::getItem).filter(stack->stack.is(item)).mapToInt(ItemStack::getCount).sum();
                h.assertTrue(items+player.getInventory().countItem(item)==1,"Dismantling a remote gate section must return exactly one kit");
                h.succeed();
            }
        }
        var trial=new Trial();
        h.runAtTickTime(2,trial::powerOn);
        h.runAtTickTime(55,trial::opened);
        h.runAtTickTime(127,()->{trial.checkState(false,0); trial.clickPanel();});
        h.runAtTickTime(181,trial::mine);
        h.runAtTickTime(184,trial::checkRecovery);
    }

    @GameTest(template="rail_yard", batch="platform_deck")
    public static void platformKitFloorAndCamouflage(GameTestHelper h) {
        var level = h.getLevel();
        var rail = h.absolutePos(new BlockPos(5, 3, 27));
        level.setBlockAndUpdate(rail.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(rail, AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, TrackShape.ZO));
        var floor = rail.east(2).above();
        var player = FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "platform-test"));
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(floor.above()));
        player.setYRot(Direction.NORTH.toYRot());
        var kit = new ItemStack(PlatformDoors.KIT.get(), 2);
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        h.assertTrue(click(player, kit, floor) == InteractionResult.FAIL && kit.getCount() == 2,
            "Plain stone alone must preserve the compact platform coping rule");
        level.setBlockAndUpdate(floor, PlatformDoors.EDGE.get().defaultBlockState());
        h.assertTrue(click(player, kit, floor).consumesAction() && kit.getCount() == 1,
            "An original coping anchor must still suffice for the entire bank");
        level.removeBlock(floor.above(), false);

        if (ModList.get().isLoaded("framedblocks")) {
            var cube = frame("framed_cube");
            var slab = frame("framed_slab");
            var top = (BooleanProperty)slab.getBlock().getStateDefinition().getProperty("top");
            var neighbor = floor.south(9);
            level.setBlockAndUpdate(neighbor, cube);
            var neighborEntity = level.getBlockEntity(neighbor);
            level.setBlockAndUpdate(floor, slab.setValue(top, false));
            h.assertTrue(click(player, kit, floor) == InteractionResult.FAIL && kit.getCount() == 1
                && level.isEmptyBlock(floor.above()), "Lower framed slab cannot support a gate at the top of the block");
            for (var state : new BlockState[]{cube, slab.setValue(top, true)}) {
                level.setBlockAndUpdate(floor, state);
                var frameEntity = level.getBlockEntity(floor);
                var empty = frameEntity.saveWithFullMetadata(level.registryAccess()).get("camo");
                var camo = new ItemStack(Blocks.GRANITE);
                h.assertTrue(click(player, camo, floor).consumesAction(), "FramedBlocks must receive a normal camouflage click");
                var skin = frameEntity.saveWithFullMetadata(level.registryAccess()).get("camo");
                h.assertTrue(skin != null && !skin.equals(empty), "Camouflage was not applied to the test frame");
                kit = new ItemStack(PlatformDoors.KIT.get());
                h.assertTrue(click(player, kit, floor).consumesAction() && kit.isEmpty()
                    && level.getBlockEntity(floor.above()) instanceof GateBank, "Normal kit click on skinned frame must install one bank");
                level.removeBlock(floor.above(), false);
                h.assertTrue(level.getBlockEntity(floor) == frameEntity && level.getBlockEntity(neighbor) == neighborEntity
                    && skin.equals(frameEntity.saveWithFullMetadata(level.registryAccess()).get("camo")),
                    "Installing and removing the bank must preserve its framed floor and camouflage");
            }
        }
        h.succeed();
    }

    @GameTest(template="rail_yard", batch="gate_sensor", timeoutTicks=150)
    public static void standBackAndSnow(GameTestHelper h) {
        var level=h.getLevel();
        var rail=h.absolutePos(new BlockPos(5,3,27));
        level.setBlockAndUpdate(rail.below(),Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(rail,AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE,TrackShape.ZO));
        var floor=rail.east(2).above();
        level.setBlockAndUpdate(floor,PlatformDoors.EDGE.get().defaultBlockState());
        var driver=FakePlayerFactory.get(level,new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"sensor-test"));
        driver.setPos(Vec3.atBottomCenterOf(floor.above().east(3)));
        driver.setYRot(Direction.NORTH.toYRot());
        h.assertTrue(click(driver,new ItemStack(PlatformDoors.KIT.get()),floor).consumesAction(),"Missing bank for sensor test");
        var bank=(GateBank)level.getBlockEntity(floor.above());
        var passenger=net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        passenger.setNoAi(true);
        passenger.setPos(bank.center(1));
        level.addFreshEntity(passenger);
        bank.protect(level,0);
        h.assertTrue(!bank.wantsOpen(1),"Closed gates must not open just because a passenger is nearby");
        // In this fixture the train is two blocks west. The passenger's .30 half width
        // touches the inner face at 2.47 model units, without crossing the gate.
        passenger.setPos(bank.center(1).add(-2 + 2.47*E235Layout.COMPACT_SCALE - passenger.getBbWidth()/2,0,0));
        bank.protect(level,2);
        bank.protect(level,0);
        h.assertTrue(!bank.obstructed(1),"A rider against the car door must not trip a platform gate");
        passenger.setPos(bank.center(1).add(.46,0,0));
        bank.protect(level,2);
        bank.protect(level,0);
        h.assertTrue(!bank.obstructed(1),"Standing back on the platform must be clear");
        passenger.setPos(bank.center(1));
        bank.protect(level,2);
        bank.protect(level,0);
        h.assertTrue(bank.wantsOpen(1) && bank.obstructed(1) && bank.detected(1) && !bank.wantsOpen(0),"Reopen only the obstructed bay");
        passenger.discard();
        bank.protect(level,0);
        h.assertTrue(bank.wantsOpen(1) && !bank.detected(1),"Stop warnings during the silent delay before closing");
        h.runAfterDelay(54,()->{
            bank.protect(level,0);
            h.assertTrue(!bank.obstructed(1) && !bank.wantsOpen(1),"Passenger cleared, retry closing");
            var apron=BlockPos.containing(bank.center(2)).east();
            level.setBlockAndUpdate(apron.below(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(apron,Blocks.SNOW.defaultBlockState().setValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS,2));
            bank.protect(level,4);
            bank.protect(level,0);
            h.assertTrue(bank.obstructed(2) && bank.wantsOpen(2),"Deep snow must hold the gate");
            level.removeBlock(apron,false);
            h.runAfterDelay(54,()->{
                bank.protect(level,0);
                h.assertTrue(!bank.obstructed(2) && !bank.wantsOpen(2),"Reclose after snow removal");
                h.succeed();
            });
        });
    }

    private static BlockState frame(String path) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("framedblocks", path))
            .orElseThrow().defaultBlockState();
    }

    private static InteractionResult click(ServerPlayer player, ItemStack stack, BlockPos floor) {
        var level = player.serverLevel();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        double height = level.getBlockState(floor).getShape(level, floor).max(Direction.Axis.Y);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(floor).add(0, height, 0), Direction.UP, floor, false);
        return player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, hit);
    }

    // Vanilla clears nearby entities when a test succeeds. A Create carriage's bounds
    // extend into the adjacent test yard, so the long platform run needs its own batch.
    @GameTest(template="rail_yard",batch="platform_doors",timeoutTicks=490)
    public static void platformAlignmentAndPassage(GameTestHelper h) {
        var level=h.getLevel();
        var track=h.absolutePos(new BlockPos(5,3,27));
        for (int i=-23;i<=23;i++) {
            var p=track.offset(0,0,i);
            level.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(p,AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE,TrackShape.ZO));
        }
        Player driver=h.makeMockPlayer(GameType.SURVIVAL);
        class Trial {
            Train train;
            CarriageContraptionEntity car;
            GateBank near,far;
            net.minecraft.world.entity.npc.Villager passenger;
            double beforeReverse;
            BlockPos anchor, opposite;

            ItemStack use(ItemStack stack, BlockPos top) {
                driver.setItemInHand(InteractionHand.MAIN_HAND,stack);
                var hit=new BlockHitResult(Vec3.atBottomCenterOf(top).add(0,1,0),Direction.UP,top,false);
                stack.useOn(new UseOnContext(driver,InteractionHand.MAIN_HAND,hit));
                return stack;
            }
            void dispatch() {
                driver.setPos(track.getX()+4,track.getY()+1,track.getZ());
                driver.setYRot(180);
                var existing=java.util.Set.copyOf(Create.RAILWAYS.trains.keySet());
                h.assertTrue(use(new ItemStack(E235Stock.CAR.get()),track).isEmpty(),"Survival car item must dispatch");
                train=Create.RAILWAYS.trains.values().stream().filter(t->!existing.contains(t.id) && driver.getUUID().equals(t.owner)).findFirst().orElseThrow();
            }
            void checkStationDoors(DoorControl mode, int expected) {
                StationPassengerDoors.apply(car,mode);
                assertDoors(mode,expected);
            }
            void assertDoors(DoorControl mode, int expected) {
                for (int door=0;door<8;door++)
                    h.assertTrue(E235Layout.doorOpen(car.getContraption(),door)==((expected & 1<<door)!=0),
                        "Station setting " + mode + " door " + door);
            }
            void install() {
                car=train.carriages.getFirst().getDimensional(level.dimension()).entity.get();
                h.assertTrue(car!=null,"Missing spawned carriage");
                var normal = car.applyRotation(new Vec3(1,0,0),1);
                var outward = Direction.getNearest(normal.x,0,normal.z);
                var station = EdgePointType.STATION.create();
                station.setId(java.util.UUID.randomUUID());
                station.blockEntityPos = track.offset(4,0,6);
                station.blockEntityDimension = level.dimension();
                level.setBlockAndUpdate(station.blockEntityPos,AllBlocks.TRACK_STATION.getDefaultState());
                var block = (StationBlockEntity) level.getBlockEntity(station.blockEntityPos);
                block.doorControls.mode = DoorControl.ALL;
                StationPassengerDoors.serve(train,level,station,false);
                assertDoors(DoorControl.ALL,0);
                StationPassengerDoors.serve(train,level,station,true);
                assertDoors(DoorControl.ALL,255);
                E235Interaction.setDoor(car,0,false);
                StationPassengerDoors.serve(train,level,station,true);
                assertDoors(DoorControl.ALL,254);
                block.doorControls.mode = DoorControl.valueOf(outward.name());
                StationPassengerDoors.serve(train,level,station,true);
                assertDoors(block.doorControls.mode,240);
                h.assertTrue(E235Interaction.passengerMask(car) == 240, "The leading and rear door banks change together");
                StationPassengerDoors.serve(train,level,station,false);
                assertDoors(block.doorControls.mode,0);
                h.assertTrue(E235Interaction.passengerMask(car) == 0, "The departure command closes both banks");
                level.removeBlock(station.blockEntityPos,false);
                checkStationDoors(DoorControl.valueOf(outward.getOpposite().name()),15);
                checkStationDoors(DoorControl.NONE,0);
                anchor=PlatformDoors.platformAnchor(car,-1); opposite=PlatformDoors.platformAnchor(car,1);
                h.assertTrue(anchor.getY() == track.getY()+2, "The five-block body still docks at a full-height platform");
                for (var at:new BlockPos[]{anchor,opposite}) {
                    var delta=track.subtract(at);
                    var facing=Direction.getNearest(delta.getX(),0,delta.getZ());
                    var edge=PlatformDoors.EDGE.get().defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,facing);
                    for (int i=-17;i<=17;i++) level.setBlockAndUpdate(at.relative(PlatformDoors.rear(car),i).below(),edge);
                }
                var obstruction=anchor.relative(PlatformDoors.rear(car),11).above();
                level.setBlockAndUpdate(obstruction,Blocks.GLASS.defaultBlockState());
                h.assertTrue(!use(new ItemStack(PlatformDoors.KIT.get()),anchor.below()).isEmpty() && level.getBlockState(anchor).isAir(),"Obstructed kit must not consume or partly place");
                level.removeBlock(obstruction,false);
                h.assertTrue(use(new ItemStack(PlatformDoors.KIT.get()),anchor.below()).isEmpty(),"Left kit not consumed");
                var farClick = opposite.below();
                if (ModList.get().isLoaded("framedblocks")) {
                    // On a parked car the clicked section can be many blocks from the controller.
                    level.setBlockAndUpdate(farClick, Blocks.STONE.defaultBlockState());
                    farClick = farClick.relative(PlatformDoors.rear(car), 8);
                    level.setBlockAndUpdate(farClick, frame("framed_cube"));
                }
                h.assertTrue(use(new ItemStack(PlatformDoors.KIT.get()),farClick).isEmpty(),"Right kit not consumed");
                near=(GateBank)level.getBlockEntity(anchor);
                far=(GateBank)level.getBlockEntity(opposite);
                h.assertTrue(near!=null && far!=null && collides(near,0),"Both banks and closed barrier must exist");
                h.assertTrue(Math.abs(near.half(0)*2 - 2.9*34.6/19.57*E235Layout.COMPACT_SCALE)<1e-5
                    && Math.abs(near.half(1)*2 - 2.0*34.6/19.57*E235Layout.COMPACT_SCALE)<1e-5,"Prototype widened and standard opening widths");
                checkChimes();
                E235Interaction.setDoor(car,0,true);
            }
            void checkChimes() {
                var changes = new PlatformChimes.Changes();
                changes.add(near, 1, 2);
                changes.add(far, 1, 2);
                Vec3 listener = near.center(0).add(0, 1.84, 0);
                var opening = changes.nearest(listener, true);
                var closing = changes.nearest(listener, false);
                h.assertTrue(opening != null && closing != null && !opening.equals(closing),
                    "Swapping two gates in one tick must produce separate opening and closing cues");
                h.assertTrue(!opening.wide() && closing.wide() && opening.position().distanceToSqr(near.center(1).add(0,1.84,0)) < 9
                    && closing.position().distanceToSqr(listener) < 9, "The nearest active gate must select the matching standard or wide cue");
                h.assertTrue(changes.nearest(listener.add(0,30,0), true) == null, "Distant gates must stay inaudible");
                var stopped = new PlatformChimes.Changes();
                stopped.add(near, 0, 1);
                stopped.add(near, 1, 0);
                stopped.add(far, 4, 4);
                h.assertTrue(stopped.nearest(listener,true) == null && stopped.nearest(listener,false) == null,
                    "An unchanged or cancelled motion must not replay a warning");
            }
            boolean collides(GateBank bank,int i) {
                var mid=bank.center(i).add(0,1.34,0);
                var cross=Vec3.atLowerCornerOf(bank.rear().getClockWise().getNormal()).scale(.45);
                var cell=BlockPos.containing(mid);
                return level.getBlockState(cell).getCollisionShape(level,cell).clip(mid.subtract(cross),mid.add(cross),cell)!=null;
            }
            void crewTest() {
                h.assertTrue(near.hasCrewGate(),"Cab end requires a separate crew gate");
                Vec3 latch=Vec3.atBottomCenterOf(anchor).add(Vec3.atLowerCornerOf(near.rear().getNormal()).scale(near.crewCenter()));
                near.button(driver,latch);
                h.assertTrue(near.crewOpen() && E235Layout.doorOpen(car.getContraption(),8),"Crew command must open both doors");
                h.assertTrue(near.crewPosition(level.getGameTime())==0 && near.crewPosition(level.getGameTime()+6)>.45
                    && near.crewPosition(level.getGameTime()+12)==1,"The hinged gate should move through an arc");
            }
            void crewClose() {
                Vec3 latch=Vec3.atBottomCenterOf(anchor).add(Vec3.atLowerCornerOf(near.rear().getNormal()).scale(near.crewCenter()));
                near.button(driver,latch);
                h.assertTrue(!near.crewOpen() && !E235Layout.doorOpen(car.getContraption(),8),"Crew gate must close independently");
            }
            void checkLeft() {
                h.assertTrue(PlatformDoors.link(train,level.getGameTime())==PlatformDoors.Link.OPEN,
                    "A closed bank on the other side must not light the cab pilot");
                h.assertTrue(near.wantsOpen(0) && near.position(0, level.getGameTime()) == 1 && !collides(near,0)
                    && !near.wantsOpen(1),"The wide gate must reach full travel and clear player collision: open="
                    + near.wantsOpen(0) + ", position=" + near.position(0,level.getGameTime()) + ", clear=" + !collides(near,0));
                h.assertTrue(!far.wantsOpen(0) && collides(far,0),"Wrong side must remain closed");
                var restored=new GateBank(anchor,near.getBlockState());
                restored.loadWithComponents(near.saveWithFullMetadata(level.registryAccess()),level.registryAccess());
                h.assertTrue(restored.wantsOpen(0) && restored.half(0)==near.half(0) && restored.center(3).equals(near.center(3)),
                    "Serialized bank must retain widened opening, individual positions and target state");
                var red=far.center(1).add(0,.45,0);
                level.setBlockAndUpdate(BlockPos.containing(red).relative(far.rear().getClockWise()),Blocks.REDSTONE_BLOCK.defaultBlockState());
            }
            void checkRed() {
                h.assertTrue(far.wantsOpen(1) && far.position(1, level.getGameTime()) == 1 && E235Layout.doorOpen(car.getContraption(),5)
                    && !collides(far,1),"Powered standard opening: target=" + far.wantsOpen(1) + ", travel=" + far.position(1,level.getGameTime())
                    + ", car door=" + E235Layout.doorOpen(car.getContraption(),5) + ", collision=" + collides(far,1)
                    + ", tick=" + level.getGameTime());
                placePassenger();
                near.button(driver,near.center(0).add(0,1.35,0));
                h.assertTrue(!E235Layout.doorOpen(car.getContraption(),0),"Manual close must command the matching carriage");
                var red=BlockPos.containing(far.center(1).add(0,.45,0)).relative(far.rear().getClockWise());
                level.removeBlock(red,false);
            }
            void placePassenger() {
                passenger=net.minecraft.world.entity.EntityType.VILLAGER.create(level);
                passenger.setNoAi(true);
                passenger.setNoGravity(true);
                passenger.setPos(near.center(0).add(0,.05,0));
                level.addFreshEntity(passenger);
            }
            void vehicleClosing() {
                long now=level.getGameTime();
                h.assertTrue(near.position(0,now)==1 && far.position(1,now)==1 && !near.detected(0),
                    "Passengers leaving during the vehicle close lead must not be warned");
            }
            void held() {
                long now=level.getGameTime();
                h.assertTrue(near.detected(0) && near.obstructed(0) && near.position(0,now)==1
                        && !E235Layout.doorOpen(car.getContraption(),0) && far.position(1,now)<1,
                    "Only the occupied platform opening waits, vehicle stays closed");
                passenger.discard();
            }
            void clearing() {
                h.assertTrue(near.obstructed(0) && !near.detected(0),"Clear the voice before the retry");
            }
            void enterDuringClose() {
                checkInterlock();
                beforeReverse=near.position(0,level.getGameTime());
                placePassenger();
            }
            void checkReverse() {
                h.assertTrue(near.detected(0) && near.wantsOpen(0) && near.position(0,level.getGameTime())>beforeReverse
                    && !E235Layout.doorOpen(car.getContraption(),0),"A late passenger must reverse this leaf only");
                passenger.discard();
            }
            void stillReopening() {
                h.assertTrue(PlatformDoors.link(train,level.getGameTime())==PlatformDoors.Link.OPEN,
                    "Reopening after obstruction keeps the cab pilot extinguished");
                h.assertTrue(near.obstructed(0) && !near.detected(0) && near.position(0,level.getGameTime())<1
                    && near.wantsOpen(0),"Clearing for one second must not interrupt a long reversal");
                h.assertTrue(E235Interaction.interlocked(train,level.getGameTime()),"No departure during reversal");
            }
            void retry() {
                h.assertTrue(!near.wantsOpen(0) && !near.obstructed(0),"Retry when clear and fully reopened");
                checkInterlock();
            }
            void checkInterlock() {
                long now = level.getGameTime();
                h.assertTrue(PlatformDoors.link(train,now)==PlatformDoors.Link.OPEN,
                    "Moving platform leaves must not report closed");
                h.assertTrue(far.position(1, now) == 0 && near.position(0, now) > 0 && near.position(0, now) < 1,
                    "The 2 m leaf must finish before the widened 2.9 m leaf");
                train.speed = .04;
                E235Interaction.guardDeparture(train,now);
                h.assertTrue(train.speed == 0,"Traction must stay inhibited until the last platform leaf is shut");
            }
            void finish() {
                long now = level.getGameTime();
                h.assertTrue(PlatformDoors.link(train,now)==PlatformDoors.Link.CLOSED,
                    "Once the last leaf locks the cab should receive the all-clear");
                h.assertTrue(near.position(0, now) == 0 && collides(near,0), "Completed manual close must restore collision");
                train.speed = .04;
                E235Interaction.guardDeparture(train,now);
                h.assertTrue(train.speed > 0, "The platform must release traction once its slowest leaf is closed");
                train.speed = 0;
                h.assertTrue(!far.wantsOpen(1) && !E235Layout.doorOpen(car.getContraption(),5) && collides(far,1),"Removing power must close both leaves");
                var saved=near.saveWithFullMetadata(level.registryAccess());
                var shifted=saved.copy();
                for(int i=0;i<4;i++) shifted.putDouble("Position"+i,near.offset(i)+1.3);
                near.loadWithComponents(shifted,level.registryAccess());
                near.button(driver,near.center(0));
                h.assertTrue(!near.wantsOpen(0) && !E235Layout.doorOpen(car.getContraption(),0),"A longitudinal stop error must keep both gates closed");
                checkStationDoors(DoorControl.ALL,240);
                checkStationDoors(DoorControl.NONE,0);
                near.loadWithComponents(saved,level.registryAccess());
                train.speed=.1;
                near.button(driver,near.center(2));
                h.assertTrue(!E235Layout.doorOpen(car.getContraption(),2),"Moving car must reject platform opening");
                train.speed=0;
                int count=driver.getInventory().countItem(PlatformDoors.KIT.get());
                var piece=anchor.relative(near.rear(),8).above();
                var state=level.getBlockState(piece);
                state.getBlock().playerWillDestroy(level,piece,state,driver);
                h.assertTrue(level.getBlockState(anchor).isAir() && level.getBlockState(anchor.relative(near.rear(),-17).above(2)).isAir()
                    && level.getBlockEntity(opposite)==far && driver.getInventory().countItem(PlatformDoors.KIT.get())==count+1,
                    "Dismantling one section must return one kit and preserve the other bank");
                far.button(driver,far.center(1));
                h.assertTrue(far.wantsOpen(1),"Remaining bank must still command the parked car");
                checkStationDoors(DoorControl.ALL,255);
            }
            void leavePlatform() {
                h.assertTrue(far.wantsOpen(0) && far.wantsOpen(2) && far.wantsOpen(3),"Remaining platform bank must follow the station command");
                h.assertTrue(far.position(1,level.getGameTime()) > 0,"The test train must leave during actual platform door travel");
                Create.RAILWAYS.removeTrain(train.id);
                car.discard();
            }
            void checkEmptyPlatform() {
                far.button(driver,far.center(1));
                h.assertTrue(!far.wantsOpen(1) && far.position(1,level.getGameTime()) == 0 && collides(far,1),
                    "Loss of the docked train must reverse and close a moving leaf, then reject opening on an empty platform");
                h.succeed();
            }
        }
        var trial=new Trial();
        h.runAtTickTime(10,trial::dispatch);
        h.runAtTickTime(20,trial::install);
        h.runAtTickTime(44,trial::crewTest);
        h.runAtTickTime(62,trial::crewClose);
        h.runAtTickTime(104,trial::checkLeft);
        h.runAtTickTime(160,trial::checkRed);
        h.runAtTickTime(172,trial::vehicleClosing);
        h.runAtTickTime(186,trial::held);
        h.runAtTickTime(193,trial::clearing);
        h.runAtTickTime(257,trial::enterDuringClose);
        h.runAtTickTime(267,trial::checkReverse);
        h.runAtTickTime(290,trial::stillReopening);
        h.runAtTickTime(324,trial::retry);
        h.runAtTickTime(430,trial::finish);
        h.runAtTickTime(441,trial::leavePlatform);
        h.runAtTickTime(466,trial::checkEmptyPlatform);
    }
}


