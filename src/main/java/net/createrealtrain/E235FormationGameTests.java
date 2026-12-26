package net.createrealtrain;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.Create;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.DimensionPalette;
import com.simibubi.create.content.trains.signal.SignalBlockEntity;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import net.createtraincontrol.train.TrainTraction;
import net.createrealtrain.audio.DepartureRequest;
import net.createrealtrain.mixin.E235CarriageAccess;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class E235FormationGameTests {
    @GameTest(template="rail_yard",batch="e235_door_tracking")
    public static void passengerDoorsOnRetracking(GameTestHelper h) {
        var open = E235DoorCycle.Stroke.settled(true);
        var staleClose = new E235DoorCycle.Stroke(false, 1, 100);
        for (boolean pneumatic : new boolean[]{false, true}) {
            for (int i=0; i<8; i++) {
                var corrected = E235DoorCycle.Stroke.passenger(open, false, false);
                h.assertTrue(corrected.position(i, 102, pneumatic)==0 && !corrected.unlocked(102, pneumatic),
                    "A state correction must not replay a close from the fully open position");
                var closing = E235DoorCycle.Stroke.passenger(staleClose, false, false);
                float gap = closing.position(i, 120, pneumatic);
                h.assertTrue(gap>0 && gap<1 && closing.unlocked(120, pneumatic) && closing.lit(120, pneumatic),
                    "Stopped trains retain their timed closing stroke and door lights");
                for (var duringRun : List.of(E235DoorCycle.Stroke.passenger(null, true, true),
                        E235DoorCycle.Stroke.passenger(open, true, true),
                        E235DoorCycle.Stroke.passenger(staleClose, false, true))) {
                    h.assertTrue(duringRun.position(i,102,pneumatic)==0 && !duringRun.lit(102,pneumatic)
                            && !duringRun.unlocked(102,pneumatic), "No gap or door lamp while rolling");
                    h.assertTrue(E235DoorCycle.Stroke.passenger(duringRun, false, false).position(i,110,pneumatic)==0,
                        "A cancelled stroke must not reappear at the next stop");
                }
                h.assertTrue(E235DoorCycle.Stroke.passenger(null, true, false).position(i,102,pneumatic)==1,
                    "Start tracking an open train at the platform without replaying the opening");
            }
        }
        h.succeed();
    }

    @GameTest(template="formation_yard",batch="e235_ps33",timeoutTicks=50)
    public static void ps33FollowsOnlyItsOwnContactWire(GameTestHelper h) {
        Vec3 a=new Vec3(-.4,7.92,1), b=new Vec3(.4,9.32,21);
        double y=CatenaryContact.intersect(a,b);
        h.assertTrue(Math.abs(y-(8.62-.07*.127))<1e-6 && Math.abs(y-CatenaryContact.intersect(b,a))<1e-6,
            "slope follows lower strip in either direction");
        h.assertTrue(CatenaryContact.intersect(new Vec3(0,9.32,0),new Vec3(0,9.32,22))==9.32,
            "high contact wire was clipped");
        h.assertTrue(Math.abs(CatenaryContact.intersect(a.add(0,350,0),b.add(0,350,0))-y-350)<1e-6,
            "even an extreme overhead wire must touch the lower strip");
        var base=new Vec3(0,6.67,10.38);
        for (double height : new double[]{CatenaryContact.DOWN,8.62,CatenaryContact.FREE,15,40,400}) {
            var wrist=new Vec3(0,height-.125,CatenaryContact.HEAD);
            var elbow=CatenaryContact.elbow(base,wrist);
            h.assertTrue(elbow.y>base.y && elbow.y<wrist.y && elbow.z>wrist.z,"PS33H knee must stay bent at "+height);
            if (height<=CatenaryContact.FREE) h.assertTrue(Math.abs(elbow.distanceTo(base)-2.76)<1e-6
                && Math.abs(elbow.distanceTo(wrist)-2.14)<1e-6,"ordinary PS33H linkage lengths changed");
        }
        h.assertTrue(!Double.isFinite(CatenaryContact.intersect(a.add(2,0,0),b.add(2,0,0)))
            && !Double.isFinite(CatenaryContact.intersect(a.add(0,-3,0),b.add(0,-3,0)))
            && !Double.isFinite(CatenaryContact.intersect(a,a))
            && !Double.isFinite(CatenaryContact.intersect(a,b.add(0,0,-12))),"neighbour or disconnected span");
        h.succeed();
    }

    @GameTest(template="formation_yard",batch="e235_saha",timeoutTicks=140)
    public static void sahaHasItsOwnDoorPositionsAndNoTraction(GameTestHelper h) {
        var world=h.getLevel();
        var first=h.absolutePos(new BlockPos(5,3,23));
        for (int n=-21;n<106;n++) {
            var rail=first.south(n);
            world.setBlockAndUpdate(rail.below(),Blocks.SMOOTH_STONE.defaultBlockState());
            world.setBlockAndUpdate(rail,AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE,TrackShape.ZO));
        }
        var driver=h.makeMockPlayer(GameType.SURVIVAL);
        h.runAtTickTime(18,()->{
            driver.setPos(first.getX()+4,first.getY()+1,first.getZ());
            driver.setYRot(180);
            var before=Set.copyOf(Create.RAILWAYS.trains.keySet());
            var kit=new ItemStack(E235Stock.CAR.get());
            driver.setItemInHand(InteractionHand.MAIN_HAND,kit);
            kit.useOn(new UseOnContext(driver,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(first),Direction.UP,first,false)));
            var train=Create.RAILWAYS.trains.values().stream().filter(t->!before.contains(t.id) && driver.getUUID().equals(t.owner))
                .findFirst().orElseThrow();
            h.runAtTickTime(34,()->{
                var trailer=new ItemStack(E235Stock.TRAILER.get());
                clickEnd(h,train.carriages.getFirst().anyAvailableEntity(),driver,trailer);
                h.assertTrue(trailer.isEmpty() && train.carriages.size()==2 && !train.doubleEnded,"SaHa must couple as an intermediate carriage");
            });
            h.runAtTickTime(54,()->{
                var car=train.carriages.getLast().anyAvailableEntity();
                var c=car.getContraption();
                h.assertTrue(E235Layout.isTrailer(c) && c.getSeats().size()==48 && E235Layout.passengerDoorZ(c,0)==-11.85,
                        "The 10th car uses its short seat banks and inward first door position");
                var restored=Contraption.fromNBT(world,c.writeNBT(world.registryAccess(),false),false);
                h.assertTrue(E235Layout.isTrailer(restored) && E235Layout.passengerDoorZ(restored,4)==-11.85,
                        "SaHa NBT must preserve the asymmetrical door placement");
                h.assertTrue(TrainTraction.state(train).assembly.ratedElectric()==0,"Two unpowered cars have no motors");
                var motor=new ItemStack(E235Stock.MOTOR.get());
                clickEnd(h,car,driver,motor);
                h.assertTrue(motor.isEmpty() && TrainTraction.state(train).assembly.ratedElectric()==500_000,
                        "The SaHa passes through traction from an adjacent motor coach");
                h.succeed();
            });
        });
    }

    @GameTest(template="formation_yard",batch="e235_formation",timeoutTicks=510)
    public static void threeCarsCoupleDriveAndSeparate(GameTestHelper h) {
        driveTrip(h,6);
    }

    @GameTest(template="formation_yard",batch="e235_high_wire",timeoutTicks=510)
    public static void ps33DrivesFromHighCatenary(GameTestHelper h) {
        int top=h.getLevel().getMaxBuildHeight()-1;
        driveTrip(h,top-h.absolutePos(new BlockPos(5,3,23)).getY());
    }

    private static void driveTrip(GameTestHelper h,int wireHeight) {
        ServerLevel world=h.getLevel();
        BlockPos first=h.absolutePos(new BlockPos(5,3,23));
        for (int n=-21;n<106;n++) {
            BlockPos p=first.offset(0,0,n);
            world.setBlockAndUpdate(p.below(),Blocks.SMOOTH_STONE.defaultBlockState());
            world.setBlockAndUpdate(p,AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE,TrackShape.ZO));
            world.setBlockAndUpdate(p.offset(3,1,0),Blocks.SMOOTH_STONE.defaultBlockState());
        }
        boolean physical = wireHeight == 6;
        var supply = physical ? first.offset(-4,0,40)
            : E235TestPower.build(world, first, -20, 102, false, z -> wireHeight);
        var driver=h.makeMockPlayer(GameType.SURVIVAL);
        class Trip {
            Train train;
            CarriageContraptionEntity lead,mid,tail;
            double initialLead,initialTail;
            BlockPos signalRail,signalBlock;
            boolean atsApplied;
            Vec3 chairAtBoarding;

            void dispatch() {
                driver.setPos(first.getX()+4,first.getY()+1,first.getZ());
                driver.setYRot(180);
                var cab=new ItemStack(E235Stock.CAR.get());
                driver.setItemInHand(InteractionHand.MAIN_HAND,cab);
                var existing=Set.copyOf(Create.RAILWAYS.trains.keySet());
                cab.useOn(new UseOnContext(driver,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(first),Direction.UP,first,false)));
                var added=Create.RAILWAYS.trains.values().stream().filter(t->!existing.contains(t.id) && driver.getUUID().equals(t.owner)).toList();
                h.assertTrue(added.size()==1,"Cab placement should create exactly one native train on the clear track");
                train=added.getFirst();
                h.assertTrue(cab.isEmpty(),"Cab placement consumes exactly one item");
            }
            void addMotor() {
                lead=train.carriages.getFirst().anyAvailableEntity();
                var motor=new ItemStack(E235Stock.MOTOR.get());
                var obstruction=first.offset(0,3,E235Layout.CAR_PITCH);
                world.setBlockAndUpdate(obstruction,Blocks.STONE.defaultBlockState());
                clickEnd(h,lead,driver,motor);
                h.assertTrue(!motor.isEmpty() && train.carriages.size()==1,"Blocked coupling must preserve both train and stock");
                world.removeBlock(obstruction,false);
                clickEnd(h,lead,driver,motor);
                h.assertTrue(motor.isEmpty() && train.carriages.size()==2,"Motor coach attaches at the in-world coupler");
            }
            void closeFormation() {
                mid=train.carriages.getLast().anyAvailableEntity();
                h.assertTrue(E235Layout.isCoach(mid.getContraption()) && mid.getContraption().getSeats().size()==51,"MoHa has its own 51 passenger seats");
                h.assertTrue(E235Layout.passengerDoorZ(mid.getContraption(),0)==-13.04,"Motor coach must have its own doorway geometry");
                var cab=new ItemStack(E235Stock.CAR.get());
                clickEnd(h,mid,driver,cab);
                h.assertTrue(cab.isEmpty() && train.doubleEnded && train.carriages.size()==3,"An opposite-facing cab completes the numeric consist");
            }
            void inspect() {
                tail=train.carriages.getLast().anyAvailableEntity();
                h.assertTrue(E235Layout.isReversed(tail.getContraption()),"Tail cab must face away from the other cars");
                h.assertTrue(train.carriageSpacing.equals(List.of(E235Formation.GAP,E235Formation.GAP)) && train==Create.RAILWAYS.trains.get(train.id),"Keep train identity and native spring spacing");
                E235Interaction.setDoor(mid,4,true);
                E235Interaction.setDoor(mid,10,true);
                E235Interaction.setDoor(tail,9,true);
                E235Interaction.setDoor(tail,10,true);
                var dimensions=new DimensionPalette();
                var backup=Train.read(train.write(dimensions,world.registryAccess()),world.registryAccess(),Create.RAILWAYS.trackNetworks,dimensions);
                h.assertTrue(backup.id.equals(train.id) && backup.carriages.size()==3 && backup.doubleEnded && backup.carriageSpacing.equals(train.carriageSpacing),
                    "Real Create train save must round-trip all three cars and their direction");
                var stored=backup.carriages.get(1);
                var data=((E235CarriageAccess)stored).createrealtrain$savedEntity().getCompound("Contraption");
                h.assertTrue(E235Layout.doorOpen(Contraption.fromNBT(world,data,false),10),
                    "Saved motor coach must retain its open corridor before the departure guard");
                h.assertTrue(E235Layout.doorOpen(Contraption.fromNBT(world,data,false),4) && E235Interaction.closeStoredDoors(stored)
                    && !E235Layout.doorOpen(Contraption.fromNBT(world,data,false),4),"Interlock secures the saved motor coach even outside loaded chunks");
                long at=world.getGameTime();
                h.assertTrue(CabDoors.state(stored,at)==CabDoors.OPEN
                    && CabDoors.state(stored,at+E235DoorCycle.CONTACT_TICKS)==CabDoors.LOCKING
                    && CabDoors.state(stored,at+E235DoorCycle.LOCK_TICKS)==CabDoors.CLOSED,
                    "Door indications on an unloaded car must distinguish contact and lock");
                E235DoorCycle.motion(stored,4).putBoolean("Open",true);
                h.assertTrue(CabDoors.state(stored,at+100)==CabDoors.CLOSED,
                    "An old opening command may not override a saved closed door mask");
                h.assertTrue(E235Layout.doorOpen(Contraption.fromNBT(world,data,false),10),
                    "Securing a saved exterior door must leave the connected gangway open");
                var savedCab=backup.carriages.getLast();
                E235Interaction.closeStoredDoors(savedCab);
                var partition=Contraption.fromNBT(world,((E235CarriageAccess)savedCab).createrealtrain$savedEntity().getCompound("Contraption"),false);
                h.assertTrue(E235Layout.doorOpen(partition,10) && !E235Layout.doorOpen(partition,9),
                    "Securing the exterior crew door must preserve the interior partition even on shared cells");
                E235Interaction.setDoor(tail,10,false);
                E235Interaction.setDoor(tail,9,false);
                E235Interaction.setDoor(mid,10,false);
                var traction=TrainTraction.state(train);
                h.assertTrue(traction!=null && traction.ratedElectric==500000 && traction.assembly.cars().size()==3
                        && "mitsubishi_sic".equals(traction.assembly.soundProfile()) && traction.ats,
                    "CRT must remeasure each coupled carriage under the existing train id");
                moveDriverWithCab();
                driver.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
                h.assertTrue(!DepartureRequest.canUse(driver,tail),"Standing in the aisle does not grant crew PA controls");
                tail.addSittingPassenger(driver,0);
                h.assertTrue(driver.getVehicle()==tail && !DepartureRequest.canUse(driver,tail),
                        "An ordinary passenger must not be able to use the PA");
                driver.stopRiding();
                moveDriverWithCab();
                tail.addSittingPassenger(driver,tail.getContraption().getSeats().size()-1);
                h.assertTrue(DepartureRequest.canUse(driver,tail),"The rear cab guard must not need to seize the controls");
                driver.stopRiding();
                moveDriverWithCab();
                h.assertTrue(tail.startControlling(control(),driver),"The rear driving position should engage");
                initialLead=train.carriages.getFirst().leadingBogey().getAnchorPosition().z;
                initialTail=train.carriages.getLast().trailingBogey().getAnchorPosition().z;
            }
            BlockPos control() { return E235Layout.controlPosition(tail.getContraption()); }
            void moveDriverWithCab() {
                Vec3 cabSeat=tail.toGlobalVector(E235Layout.point(tail.getContraption(),-1.16,2.96,-15.52),1);
                driver.setPos(cabSeat.x,cabSeat.y,cabSeat.z);
            }
            void drive() {
                if (driver.getVehicle()!=tail) moveDriverWithCab();
                h.assertTrue(tail.control(control(),List.of(0),driver),"Terminal cab should accept W");
            }
            void boardMovingChair() {
                drive();
                var c=tail.getContraption();
                h.assertTrue(Math.abs(train.speed)>.005,"The driving seat test requires a running train");
                driver.setPos(tail.toGlobalVector(E235Layout.point(c,.2,2,-15.52),1));
                var cushion=E235Layout.seatCushion(c,c.getSeats().getLast());
                chairAtBoarding=tail.toGlobalVector(cushion,1);
                driver.lookAt(EntityAnchorArgument.Anchor.EYES,chairAtBoarding);
                var hit=E235RailGameTests.firstSurface(tail,driver);
                h.assertTrue(hit!=null && hit.getDirection()==Direction.UP
                    && tail.handlePlayerInteraction(driver,hit.getBlockPos(),hit.getDirection(),InteractionHand.MAIN_HAND)
                    && driver.getVehicle()==tail && c.getSeats().getLast().equals(c.getSeatOf(driver.getUUID())),
                    "A ray from the aisle must hit the top of the moving driver's cushion and board that seat");
                h.assertTrue(DepartureRequest.inCab(driver,tail) && !DepartureRequest.canUse(driver,tail),
                    "While moving the driver can make interior announcements but not play the departure PA");
                net.createrealtrain.integration.PassengerGameTests.playTrack(h,train);
            }
            void leaveMovingChair() {
                drive();
                tail.positionRider(driver);
                var c=tail.getContraption();
                var cushion=tail.toGlobalVector(E235Layout.seatCushion(c,c.getSeats().getLast()),1);
                h.assertTrue(cushion.distanceTo(chairAtBoarding)>.01
                    && Math.hypot(driver.getX()-cushion.x,driver.getZ()-cushion.z)<.02,
                    "The seated driver must travel with the physical cushion");
                var seatedFeet=tail.toLocalVector(driver.position(),1).subtract(E235Layout.center(c));
                h.assertTrue(seatedFeet.y>=2.28*E235Layout.heightScale(c)-.001,
                    "The seated driver's feet must clear the raised footboard: "+seatedFeet);
                driver.stopRiding();
                var feet=tail.toLocalVector(driver.position(),1);
                var cabInterior=new AABB(E235Layout.point(c,-2.45,1.99,-17.06),E235Layout.point(c,2.45,3.1,-13.4));
                h.assertTrue(driver.getVehicle()==null && c.getSeatOf(driver.getUUID())==null && cabInterior.contains(feet),
                    "Dismount must leave the driver on board in the moving cab at finite coordinates: "+feet);
                var body=driver.getDimensions(driver.getPose()).makeBoundingBox(feet);
                var shapes=collisionShapes(c,body.inflate(.01,.12,.55));
                h.assertTrue(shapes.stream().flatMap(shape->shape.toAabbs().stream()).noneMatch(body.deflate(.001)::intersects),
                    "Dismount must leave standing clearance outside the driver's chair: "+feet);
                h.assertTrue(Shapes.collide(Direction.Axis.Y,body,shapes,-.1)>-.1,
                    "The driver must have a solid cab floor immediately below both feet");
                h.assertTrue(Shapes.collide(Direction.Axis.Z,body,shapes,.50)>.499,
                    "The cab aisle ahead of the dismounted driver must be walkable");
                driver.move(MoverType.SELF,tail.applyRotation(new Vec3(0,0,.50),1));
                var step=tail.toLocalVector(driver.position(),1).subtract(feet);
                h.assertTrue(step.z>.499 && Math.abs(step.y)<.01 && Math.abs(train.speed)>.005,
                    "The driver must be able to walk along the moving cab after releasing the seat: "+step);
            }
            void placeStopSignal() {
                h.assertTrue(train.speed<0 && !train.derailed && !E235Layout.doorOpen(mid.getContraption(),4),"Reversed cab drives and interlocks the motor coach doors");
                var direction=mid.applyRotation(new Vec3(0,0,-1),1);
                var eye=mid.toGlobalVector(E235Layout.point(mid.getContraption(),0,3.4,-15.8),1);
                driver.setPos(eye.x,eye.y-driver.getEyeHeight(),eye.z);
                driver.setYRot((float)Math.toDegrees(Math.atan2(-direction.x,direction.z)));
                driver.setXRot(0);
                var hit=E235RailGameTests.firstSurface(mid,driver);
                h.assertTrue(hit!=null && mid.handlePlayerInteraction(driver,hit.getBlockPos(),hit.getDirection(),InteractionHand.MAIN_HAND)
                    && E235Layout.doorOpen(mid.getContraption(),10),"A passenger can right-click the connecting door while the train is moving");
                double speed=train.speed;
                E235Interaction.guardDeparture(train,world.getGameTime());
                h.assertTrue(train.speed==speed && E235Layout.doorOpen(mid.getContraption(),10),
                    "An open corridor must remain passable during travel");
                E235Interaction.setDoor(mid,10,false);
                E235Interaction.guardDeparture(train,world.getGameTime());
                h.assertTrue(train.speed==speed,"Closing a gangway must not interrupt traction");
                direction=tail.applyRotation(new Vec3(0,0,-1),1);
                eye=tail.toGlobalVector(E235Layout.point(tail.getContraption(),1.46,3.4,-11.80),1);
                driver.setPos(eye.x,eye.y-driver.getEyeHeight(),eye.z);
                driver.setYRot((float)Math.toDegrees(Math.atan2(-direction.x,direction.z)));
                hit=E235RailGameTests.firstSurface(tail,driver);
                h.assertTrue(hit!=null && tail.handlePlayerInteraction(driver,hit.getBlockPos(),hit.getDirection(),InteractionHand.MAIN_HAND)
                    && E235Layout.doorOpen(tail.getContraption(),10),"The driver compartment partition must open from the saloon during travel");
                E235Interaction.guardDeparture(train,world.getGameTime());
                h.assertTrue(train.speed==speed && E235Layout.doorOpen(tail.getContraption(),10)
                    && !E235Layout.doorOpen(tail.getContraption(),9),"Cab access must leave the exterior crew door locked");
                h.assertTrue(canWalkThroughPartition(tail),"A standing player must fit through the open moving cab partition");
                E235Interaction.setDoor(tail,10,false);
                h.assertTrue(!canWalkThroughPartition(tail),"The closed cab partition must block the same route");
                moveDriverWithCab();
                h.assertTrue(train.carriages.getFirst().leadingBogey().getAnchorPosition().z>initialLead+.1 &&
                    train.carriages.getLast().trailingBogey().getAnchorPosition().z>initialTail+.1,"Both ends must travel together on the real graph");
                h.assertTrue(E235Power.energized(train),"MoHa must have physical collector contact and line voltage");
                var contact=mid.toGlobalVector(E235Layout.point(mid.getContraption(),0,E235Power.collectorHeight(mid),CatenaryContact.HEAD),1);
                h.assertTrue(Math.abs(contact.y-first.getY()-wireHeight)<.01,"PS33H head did not reach +"+wireHeight+" at "+contact.y);
                var tip=BlockPos.containing(train.carriages.getLast().getTrailingPoint().getPosition(train.graph));
                signalRail=new BlockPos(first.getX(),first.getY(),tip.getZ()+8);
                signalBlock=signalRail.offset(-3,1,0);
                world.setBlockAndUpdate(signalBlock,AllBlocks.TRACK_SIGNAL.getDefaultState());
                world.setBlockAndUpdate(signalBlock.west(),Blocks.REDSTONE_BLOCK.defaultBlockState());
                var signal=(SignalBlockEntity)world.getBlockEntity(signalBlock);
                var trackTarget=new CompoundTag();
                trackTarget.put("TargetTrack",NbtUtils.writeBlockPos(signalRail.subtract(signalBlock)));
                trackTarget.putBoolean("TargetDirection",false);
                trackTarget.putBoolean("Ortho",true);
                signal.edgePoint.read(trackTarget,world.registryAccess(),true);
                signal.edgePoint.tick();
                h.assertTrue(signal.getSignal()!=null,"The stop signal must be linked to the same Create route");
            }
            void verifyRedSignal() {
                var signal=(SignalBlockEntity)world.getBlockEntity(signalBlock);
                var boundary=signal.getSignal();
                boolean south=boundary.edgeLocation.getSecond().getZ()>boundary.edgeLocation.getFirst().getZ();
                h.assertTrue(boundary.blockEntities.get(south).containsKey(signalBlock),"The signal must face the approaching rear cab");
                h.assertTrue(boundary.isForcedRed(south),"Redstone must set the signal to danger");
                h.assertTrue(TrainTraction.state(train).protection.guarded(),"CRT must power the ATS device on the live catenary");
            }
            void approachStopSignal() {
                drive();
                atsApplied |= TrainTraction.state(train).protection.braking();
            }
            void cutSupply() {
                double tip=train.carriages.getLast().getTrailingPoint().getPosition(train.graph).z;
                h.assertTrue(atsApplied && Math.abs(train.speed)<.005 && tip<signalRail.getZ(),
                    "CRT ATS must stop the E235 on the approach while the driver continues to take power: applied="
                        + atsApplied + ", speed=" + train.speed + ", signal distance=" + (signalRail.getZ()-tip));
                world.removeBlock(signalBlock,false);
                world.removeBlock(signalBlock.west(),false);
                if (physical) {
                    world.removeBlock(supply, false);
                    h.assertTrue(!E235Power.energized(train), "Removing the FE plant cuts actual collector voltage");
                } else {
                    h.assertTrue(E235TestPower.voltage(world,supply,0),"The native feeding section must lose voltage");
                }
            }
            void convert() {
                h.assertTrue(!E235Power.energized(train) && Math.abs(train.speed)<.005,
                    "The previously powered formation must not accelerate on the dead line");
                train.speed=0; train.targetSpeed=0;
                var kit=new ItemStack(E235Stock.KIT.get());
                driver.setShiftKeyDown(false);
                clickEnd(h,tail,driver,kit);
                h.assertTrue(E235Variant.rapid(train) && !E235Variant.running(train)
                    && E235Variant.lineColor(E235Variant.finish(train))==E235Variant.YOKOSUKA,"Fitting the kit must not enable traction yet");
                var dye=new ItemStack(net.minecraft.world.item.Items.RED_DYE);
                clickEnd(h,lead,driver,dye);
                h.assertTrue(dye.isEmpty() && (E235Variant.finish(train)&0xffffff)!=0,"Train paint consumes one dye");
                clickEnd(h,lead,driver,new ItemStack(net.minecraft.world.item.Items.WET_SPONGE));
                h.assertTrue(E235Variant.finish(train)==E235Variant.RAPID,"Removing paint keeps the kit");
                clickEnd(h,tail,driver,kit);
                h.assertTrue(E235Variant.running(train),"EPS must engage on the dead line");
                moveDriverWithCab();
            }
            void recover() {
                h.assertTrue(!E235Power.energized(train) && E235Variant.running(train) && Math.abs(train.speed)>.002
                    && Math.abs(train.speed)<=E235Variant.EPS_KMH/72d+.001,
                    "Native CTCS drive must move on EPS without overhead power, speed="+train.speed);
                double remaining = E235Variant.charge(train);
                h.assertTrue(remaining>0 && remaining<1,"EPS traction must spend charge");
                h.assertTrue(E235Variant.cap(train,2,0)==E235Variant.EPS_KMH/72d &&
                    E235Variant.cap(train,-2,0)==-E235Variant.EPS_KMH/72d,"Rescue limits must work at either cab");
                train.speed=0; train.targetSpeed=0;
                var cab=new ItemStack(E235Stock.CAR.get());
                E235Variant.pack(train,cab);
                var restored=new CompoundTag();
                E235Variant.restore(cab,restored);
                h.assertTrue(restored.getBoolean("E235Series1000") && !restored.getBoolean("E235EpsActive")
                    && restored.getDouble("E235EpsCharge")==remaining,"Packing preserves EPS charge without arming it");
                E235Variant.tick(train,true);
                h.assertTrue(!E235Variant.running(train) && E235Variant.charge(train)==remaining,"Restored overhead supply must disarm EPS");
                h.assertTrue(E235Variant.cap(train,2,0)==120/72d,"Restored mainline speed");
                driver.setShiftKeyDown(true);
                clickEnd(h,tail,driver,new ItemStack(E235Stock.KIT.get()));
                h.assertTrue(!E235Variant.rapid(train) && E235Variant.charge(train)==remaining && E235Variant.lineColor(E235Variant.finish(train))==E235Variant.YAMANOTE,
                    "Returning to series zero isolates the traction battery and restores lime");
                driver.setShiftKeyDown(true);
                clickEnd(h,tail,driver,AllItems.WRENCH.asStack());
                h.assertTrue(train.carriages.size()==2 && !train.doubleEnded && driver.getInventory().countItem(E235Stock.CAR.get())==1,
                    "Wrench must return only the detached terminal cab");
                h.assertTrue(TrainTraction.state(train).ratedElectric==500000,"The retained motor coach keeps its own traction power");
                var drop=first.above(3);
                h.assertTrue(train.disassemble(Direction.SOUTH,drop.below(2)) && !Create.RAILWAYS.trains.containsKey(train.id),"Station disassembly should pack the rest together");
                var drops=world.getEntitiesOfClass(ItemEntity.class,new AABB(drop).inflate(2));
                h.assertTrue(drops.stream().filter(e->e.getItem().is(E235Stock.MOTOR.get())).mapToInt(e->e.getItem().getCount()).sum()==1
                    && drops.stream().filter(e->e.getItem().is(E235Stock.CAR.get())).mapToInt(e->e.getItem().getCount()).sum()==1,
                    "Station must return exactly one cab and one motor coach");
                h.succeed();
            }
        }
        var trip=new Trip();
        h.runAtTickTime(12,()->{
            if (physical) {
                var rails = net.createtraincontrol.power.TrackWiring.connect(world, first.offset(0,0,-20), first.offset(0,0,102), null);
                h.assertTrue(rails == 123, "Feed the stock train from a real Create track graph: " + rails);
                world.setBlockAndUpdate(supply,net.createtraincontrol.power.RailBlocks.SUBSTATION.get().defaultBlockState());
                var port=world.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,supply,Direction.WEST);
                h.assertTrue(port!=null,"Missing FE input");
                for (int i=0;i<10;i++) port.receiveEnergy(50000,false);
                h.assertTrue(net.createtraincontrol.power.RailPower.connectFeeder(world,supply,first.offset(0,0,40)),
                    "The traction feeder must reach the selected contact wire");
            } else {
                h.assertTrue(E235TestPower.voltage(world,supply,E235TestPower.LIVE_VOLTAGE),"Test substation should activate");
            }
        });
        h.runAtTickTime(18,trip::dispatch); h.runAtTickTime(32,trip::addMotor);
        h.runAtTickTime(48,trip::closeFormation);
        if (wireHeight>7) {
            h.runAtTickTime(52,()->h.assertTrue(E235Power.energized(trip.train),"Missing power at the build limit"));
            h.runAtTickTime(53, () -> {
                h.assertTrue(E235Power.raised(trip.train, 1) && !E235Power.raised(trip.train, 0)
                    && !E235Power.raised(trip.train, 2), "Only the middle car carries a PS33H");
                h.assertTrue(!E235Power.setCar(trip.train, driver, 1, false)
                    && !E235Power.setCar(trip.train, driver, 4, true), "Reject a cab and a missing car");
                h.assertTrue(E235Power.setCar(trip.train, driver, 2, false), "Isolate the middle car by number");
            });
            h.runAtTickTime(58,()->{
                h.assertTrue(!E235Power.energized(trip.train) && E235Power.collectorHeight(trip.mid)==CatenaryContact.DOWN,
                    "Lowering PS33H must disconnect even under an extremely high live wire");
                E235Power.toggle(trip.train,driver);
            });
        }
        h.runAtTickTime(64,trip::inspect);
        // Allow traction to recover from the deliberate power interruption before
        // the moving-seat checks, then keep the ordinary signal and braking intervals.
        int board=wireHeight>7 ? 174 : 158;
        for(int i=65;i<board;i++) h.runAtTickTime(i,trip::drive);
        h.runAtTickTime(board,trip::boardMovingChair);
        h.runAtTickTime(board+1,trip::drive);
        h.runAtTickTime(board+2,trip::leaveMovingChair);
        h.runAtTickTime(board+3,trip::drive);
        h.runAtTickTime(board+4,trip::placeStopSignal);
        h.runAtTickTime(board+10,trip::verifyRedSignal);
        for(int i=board+5;i<board+170;i++) h.runAtTickTime(i,trip::approachStopSignal);
        h.runAtTickTime(board+170,trip::cutSupply);
        for(int i=board+191;i<board+222;i++) h.runAtTickTime(i,trip::drive);
        h.runAtTickTime(board+222,trip::convert);
        for(int i=board+223;i<board+285;i++) h.runAtTickTime(i,trip::drive);
        h.runAtTickTime(board+285,trip::recover);
        if (physical) h.runAtTickTime(board+284,()-> {
            h.assertTrue(!E235Power.energized(trip.train), "No implicit power from adjacent test tracks");
        });
    }

    private static boolean canWalkThroughPartition(CarriageContraptionEntity car) {
        var c=car.getContraption();
        var sill=E235Layout.point(c,1.46,2,-13.30);
        var player=new AABB(sill.x-.30,sill.y+.001,sill.z+.32,sill.x+.30,sill.y+1.801,sill.z+.92);
        var testArea=player.expandTowards(0,0,-1.24);
        return Shapes.collide(Direction.Axis.Z,player,collisionShapes(c,testArea),-1.24)<-1.239;
    }

    private static List<VoxelShape> collisionShapes(Contraption c,AABB testArea) {
        var shapes=new ArrayList<VoxelShape>();
        for (var pos:BlockPos.betweenClosed(BlockPos.containing(testArea.minX,testArea.minY,testArea.minZ),
                BlockPos.containing(testArea.maxX,testArea.maxY,testArea.maxZ))) {
            var info=c.getBlocks().get(pos);
            if (info!=null) shapes.add(info.state().getCollisionShape(c.getContraptionWorld(),pos).move(pos.getX(),pos.getY(),pos.getZ()));
        }
        return shapes;
    }

    static void clickEnd(GameTestHelper h,CarriageContraptionEntity car,Player player,ItemStack held) {
        boolean reversed=E235Layout.isReversed(car.getContraption());
        double sign=reversed ? -1 : 1;
        Vec3 eye=car.toGlobalVector(E235Layout.point(car.getContraption(),0,1.06,sign*20),1);
        Vec3 towards=car.applyRotation(new Vec3(0,0,-sign),1);
        player.setPos(eye.x,eye.y-player.getEyeHeight(),eye.z);
        player.setYRot((float)Math.toDegrees(Math.atan2(-towards.x,towards.z)));
        player.setXRot(0);
        player.setItemInHand(InteractionHand.MAIN_HAND,held);
        var hit=E235RailGameTests.firstSurface(car,player);
        h.assertTrue(hit!=null && car.handlePlayerInteraction(player,hit.getBlockPos(),hit.getDirection(),InteractionHand.MAIN_HAND),
            "The fitted coupler should accept the item's real ray hit " + hit);
    }
}

