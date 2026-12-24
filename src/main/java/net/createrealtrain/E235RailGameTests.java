package net.createrealtrain;

import com.george_vi.electroenergetics.simulation.util.CholeskySolver;
import com.george_vi.electroenergetics.simulation.util.SparseMatrix;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.Create;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageContraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createtraincontrol.train.TrainTraction;
import net.createtraincontrol.train.RailJoints;
import net.createrealtrain.audio.e235.E235DriveSynth;
import net.createrealtrain.audio.spatial.JointRhythm;
import net.createrealtrain.audio.spatial.PassEnvelope;
import net.createrealtrain.audio.spatial.Propagation;
import net.createrealtrain.client.ImpactPrint;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class E235RailGameTests {
    @GameTest(template = "rail_yard")
    public static void platformPassLevel(GameTestHelper h) {
        var pass = new PassEnvelope(0, 70, 120);
        for (int tick = 1; tick <= 300; tick++) {
            double speed = tick == 60 ? 0 : Math.max(85, 120 - tick * .21);
            h.assertTrue(pass.update(tick, speed, 6) == 1, "Early pass fade at tick " + tick);
        }
        h.assertTrue(Math.abs(Propagation.passRate(pass.speedKmh()) - 85./120) < .001, "Pass pitch");
        h.assertTrue(pass.update(301, 0, 6) == 1 && pass.update(302, 0, 48) == 0, "Tail distance");
        // Komagome approach: braking at ~3.59 km/h per second while the rear is still passing.
        var braking = new PassEnvelope(0, 74, 111);
        double entry = Propagation.passMix(111, 6);
        for (int tick = 1; tick <= 425; tick++) {
            double speed = Math.max(0, 111 - tick * 3.59 / 20);
            h.assertTrue(braking.update(tick, speed, 6) == entry, "Braking pass dipped at " + tick);
        }
        h.assertTrue(Propagation.passRate(braking.speedKmh()) == .5, "Tail playback speed");
        var city = new PassEnvelope(0, 60, 90);
        h.assertTrue(city.update(1, 90, 6) == Propagation.passMix(90, 6), "City pass became express");
        h.assertTrue(city.update(12, 90, 6) > 0, "Tracking gap");
        for (int i = 13; i <= 22; i++) city.update(i, 0, 6);
        h.assertTrue(city.update(23, 0, 6) == 0, "Stationary pass");
        var slow = new PassEnvelope(0, 60, 95);
        for (int i = 1; i < 40; i++) slow.update(i, 30, 6);
        h.assertTrue(slow.update(40, 30, 6) == 0, "Missing low speed handoff");
        h.succeed();
    }

    @GameTest(template = "rail_yard")
    public static void motorSilenceAndRestart(GameTestHelper h) {
        var voice = new E235DriveSynth(235);
        var pcm = java.nio.ByteBuffer.allocate(8192);
        for (boolean stopped : new boolean[]{true, false}) {
            voice.render(pcm.clear(), 4096, 24, .8, true, false, 1, 1);
            h.assertTrue(pcm.getLong(8000) != 0, "Motor did not start");
            voice.render(pcm.clear(), 4096, stopped ? 0 : 24, .8, true, false, 1, stopped ? 1 : 0);
            for (int i = 1024 * 2; i < pcm.position(); i += 8)
                h.assertTrue(pcm.getLong(i) == 0, "Motor PCM continued after stop or loss of tracking");
        }
        h.succeed();
    }

    @GameTest(template = "rail_yard")
    public static void surfaceTransitions(GameTestHelper h) {
        var block=E235Stock.CELL.get();
        var states=block.getStateDefinition().getPossibleStates();
        int profiles=E235Layout.PALETTE.size();
        h.assertTrue(states.size()==4*profiles,"Surface state count");
        for (var state:states) {
            int p=state.getValue(E235CellBlock.PROFILE);
            int other=(p+1)%profiles;
            boolean open=state.getValue(E235CellBlock.OPEN);
            boolean moving=state.getValue(E235CellBlock.TRANSITING);
            var changed=state.setValue(E235CellBlock.PROFILE,other);
            h.assertTrue(changed.getValue(E235CellBlock.PROFILE)==other
                && changed.getValue(E235CellBlock.OPEN)==open
                && changed.getValue(E235CellBlock.TRANSITING)==moving
                && changed.trySetValue(E235CellBlock.PROFILE,p)==state,"Surface profile round trip");
            var door=state.cycle(E235CellBlock.OPEN).cycle(E235CellBlock.TRANSITING);
            h.assertTrue(door.getValue(E235CellBlock.PROFILE)==p && door.getValue(E235CellBlock.OPEN)!=open
                && door.getValue(E235CellBlock.TRANSITING)!=moving
                && door.setValue(E235CellBlock.OPEN,open).setValue(E235CellBlock.TRANSITING,moving)==state,
                "Door collision state round trip");
        }
        h.succeed();
    }

    @GameTest(template = "rail_yard")
    public static void feederVoltages(GameTestHelper h) {
        var random=new java.util.Random(235);
        for (int n:new int[]{1,7,128,128,193,256,256}) {
            var standard=new SparseMatrix(n);
            var fast=CatenaryCircuit.take(n);
            if (fast==null) fast=new SparseMatrix(n);
            var circuits=new SparseMatrix[]{standard,fast};
            var loads=new double[n];
            for (int i=0;i<n;i++) {
                loads[i]=random.nextDouble()*1500;
                standard.data[i].add(i,.25);
                fast.data[i].add(i,.25);
            }
            for (int i=1;i<n;i++) for (int edge=0;edge<2;edge++) {
                int j=edge==0 ? i-1 : random.nextInt(i);
                double g=.1+random.nextDouble()*6;
                for (var network:circuits) {
                    network.data[i].add(i,g);
                    network.data[j].add(j,g);
                    network.data[i].add(j,-g);
                    network.data[j].add(i,-g);
                }
            }
            var expected=CholeskySolver.solve(standard,loads);
            h.assertTrue(java.util.Arrays.equals(expected,CatenaryCircuit.solve(fast,loads)),"Voltage mismatch for "+n+" nodes");
            if (CatenaryCircuit.reusable(n)) {
                CatenaryCircuit.release(fast);
                h.assertTrue(CatenaryCircuit.take(n+1)==null,"Grid changed size");
                var empty=CatenaryCircuit.take(n);
                h.assertTrue(empty==fast && CatenaryCircuit.take(n)==null,"Grid must have a single owner");
                for (var row:empty.data) {
                    h.assertTrue(row.getFlatNzSize()==0,"Stale grid indices");
                    for (int col=0; col<n; col++) h.assertTrue(row.get(col)==0,"Stale grid value");
                }
                CatenaryCircuit.release(empty);
            }
        }
        var unpowered=new SparseMatrix(128);
        h.assertTrue(java.util.Arrays.equals(new double[128],CatenaryCircuit.solve(unpowered,new double[128])),"Disconnected circuit");
        h.succeed();
    }

    @GameTest(template = "rail_yard")
    public static void jointSpacingOnElevenCars(GameTestHelper h) {
        // Run both directions through the same fixed joint. Check the sub-tick crossing
        // time, including a speed that places an axle exactly on a tick boundary.
        for (double speed : new double[]{10, 24.12, 65, 120, 160}) for (int sign : new int[]{-1,1}) {
            double delta = sign * speed / 72.0;
            var times = new java.util.ArrayList<Double>();
            for (int car=0;car<11;car++) for (int wheel=0;wheel<4;wheel++) {
                double behind = JointRhythm.behind(car,wheel);
                double physical = car*26 + (wheel<2 ? 0 : 18) + (wheel%2)*2;
                for (int n=1;n<Math.ceil(286/Math.abs(delta));n++) {
                    double odometer = (sign>0 ? -1 : 282) + n*delta;
                    double position = odometer - behind;
                    if (Math.abs(position)>Math.abs(delta)+.00001) continue;
                    for (double past : RailJoints.crossed(JointRhythm.coordinate(position-delta),
                                                          JointRhythm.coordinate(position))) {
                        times.add(n - past/Math.abs(delta));
                        double site = odometer - physical + JointRhythm.advance(wheel) - sign*past;
                        h.assertTrue(Math.abs(site)<.00001,"Strike drifted away from the joint");
                    }
                }
            }
            times.sort(Double::compare);
            h.assertTrue(times.size()==44,"Expected 44 axles per joint at "+speed+" km/h, got "+times.size());
            double[] metres={2.1,11.7,2.1,4.1};
            for (int i=1;i<times.size();i++) {
                double gap = (times.get(i)-times.get(i-1))*Math.abs(delta)*20/E235Layout.CAR_PITCH;
                h.assertTrue(Math.abs(gap-metres[(i-1)%4])<.00001,"Incorrect axle spacing at beat "+i);
            }
        }
        h.succeed();
    }
    @GameTest(template = "rail_yard")
    public static void passengerEmergencyCycle(GameTestHelper h) {
        var state=new E235Emergency();
        h.assertTrue(!state.advance(.7,false,false,false) && !state.advance(.699,false,true,false),
            "Normal ATS deceleration should not summon the emergency notice");
        h.assertTrue(state.advance(.69,true,false,false),"Emergency brake at speed should play the announcement");
        for (int k=0;k<240;k++)
            h.assertTrue(!state.advance(.4,true,false,false),"Held brake must not retrigger the announcement");
        for (int k=0;k<200;k++) state.advance(0,false,false,false);
        h.assertTrue(!state.advance(0,true,false,false),"Parked brake must be silent");
        state.advance(.6,false,false,false);
        h.assertTrue(state.advance(0,false,false,false),"Sudden forced stop should trigger a new notice");
        h.succeed();
    }

    @GameTest(template = "rail_yard")
    public static void impactSurfaceAndLifetime(GameTestHelper h) {
        h.assertTrue(ImpactPrint.LIFETIME==300,"Impact residue must last 15 seconds at 20 TPS");
        for (boolean side : new boolean[]{false,true}) for (int sign : new int[]{-1,1}) {
            var print=new ImpactPrint(side,sign,0,3,1,235);
            int depth=side?0:2;
            float[] normal=new float[3];
            normal[depth]=sign;
            float[] quad=new float[20];
            float d=side?2.6f:17.3f;
            for (int i=0;i<4;i++) {
                quad[i*5+2-depth]=(i==0 || i==3)?-2.5f:2.5f;
                quad[i*5+1]=i<2?0:6;
                quad[i*5+depth]=sign*d;
            }
            print.project(1,quad,normal);
            for (int i=0;i<4;i++) quad[i*5+depth]-=sign*.08f;
            print.project(2,quad,normal);
            normal[depth]=-sign;
            for (int i=0;i<4;i++) quad[i*5+depth]=sign*(d+.1f);
            print.project(3,quad,normal);
            var patches=print.patches();
            h.assertTrue(patches.size()>30 && patches.stream().allMatch(p->
                p.group()==1 && Math.abs(p.depth()*sign-d-.006f)<.0001f),
                "Print must follow only the exposed surface on either end or side");
        }
        h.succeed();
    }

    @GameTest(template = "rail_yard")
    public static void impactBurstRoundTrip(GameTestHelper h) {
        var packet=new ImpactBurst(3051,911,new org.joml.Vector3f(0,0,-1),120,-.72f);
        var bytes=io.netty.buffer.Unpooled.buffer();
        try {
            ImpactBurst.CODEC.encode(bytes,packet);
            h.assertTrue(ImpactBurst.CODEC.decode(bytes).equals(packet) && !bytes.isReadable(),
                "A reversing train must preserve its speed, direction, and point of impact");
        } finally {
            bytes.release();
        }
        var mob=net.minecraft.world.entity.EntityType.ZOMBIE.create(h.getLevel());
        h.assertTrue(!TrainImpact.fragments(mob,120),"Do not disassemble a survivor");
        mob.setHealth(0);
        h.assertTrue(!TrainImpact.fragments(mob,19.99) && TrainImpact.fragments(mob,20),
            "Fatal low-speed nudges use normal animation");
        h.succeed();
    }

    @GameTest(template = "rail_yard")
    public static void sweptCarBodyClearance(GameTestHelper h) {
        double s=E235Layout.COMPACT_SCALE;
        Vec3 z=new Vec3(0,0,1), x=new Vec3(1,0,0);
        var car=E235Clearance.Frame.at(Vec3.ZERO,z,s,s);
        var end=E235Clearance.Frame.at(z.scale(27.8),z.scale(-1),s,s);
        h.assertTrue(!E235Clearance.conflicts(car,end,0) && E235Clearance.conflicts(car,end,160/72.),
            "Couplers must catch a head-on approach within one fast tick");
        h.assertTrue(!E235Clearance.conflicts(car,end,-2.3),"Reversing away from an obstacle must work");
        var overlap=E235Clearance.Frame.at(z.scale(25.9),z,s,s);
        var near=E235Clearance.Frame.at(z.scale(26.04),z,s,s);
        h.assertTrue(E235Clearance.impact(car,near,1,1)==0 && E235Clearance.impact(car,near,.9,1)==0,
            "Parallel velocity and a growing gap cannot cause an impact");
        h.assertTrue(Math.abs(E235Clearance.impact(car,near,1.1,1)-7.2)<.001,
            "A slow rear-end collision at line speed is still a light contact");
        h.assertTrue(Math.abs(E235Clearance.impact(car,near,.15,-.15)-21.6)<.001,
            "Opposing velocities add");
        h.assertTrue(!TrainImpact.touches(car,1,new AABB(2,0,12,2.7,2,13))
            && !TrainImpact.touches(car,1,new AABB(0,1.4,10,.6,3.3,11))
            && TrainImpact.touches(car,-2,new AABB(0,.7,-14,.6,2.4,-13.7)),
            "Miss the platform and passengers, sweep a reversing nose");
        h.assertTrue(CarSideContact.side(car,new AABB(1.71,1.4,0,2.31,3.2,.6))==-1
            && CarSideContact.side(car,new AABB(-2.31,1.4,0,-1.71,3.2,.6))==1
            && CarSideContact.side(car,new AABB(1.85,1.4,0,2.45,3.2,.6))!=0
            && CarSideContact.side(car,new AABB(1.86,1.4,0,2.46,3.2,.6))==0
            && CarSideContact.side(car,new AABB(1.22,1.4,0,1.82,3.2,.6))==0
            && CarSideContact.side(car,new AABB(1.71,4.3,0,2.31,6.1,.6))==0,
            "Only actual contact from outside either side wall counts, never a passenger, roof or platform clearance");
        h.assertTrue(DeckJump.onDeck(new Vec3(.4,2*s,-9),s,s)
            && !DeckJump.onDeck(new Vec3(2.3,2*s,0),s,s) && !DeckJump.onDeck(new Vec3(0,6*s,0),s,s),
            "Only a jump from the interior takes the train's velocity");
        h.assertTrue(E235Clearance.conflicts(car,overlap,0) && !E235Clearance.conflicts(car,overlap,-.05),
            "Slightly overlapping saves must allow separation");
        h.assertTrue(!E235Clearance.conflicts(car,E235Clearance.Frame.at(x.scale(4),z,s,s),2.3),
            "Parallel tracks four blocks apart must remain clear");
        var crossing=E235Clearance.Frame.at(z.scale(16),x,s,s);
        h.assertTrue(E235Clearance.conflicts(car,crossing,2.3),"Crossing train should stop the nose before the track centre");
        h.assertTrue(!E235Clearance.conflicts(car,E235Clearance.Frame.at(new Vec3(0,6,16),x,s,s),2.3),
            "Overpass should not block a lower line");
        h.assertTrue(E235Clearance.conflicts(car,E235Clearance.Frame.at(z.scale(16),new Vec3(1,.08,.15),s,s),2.3),
            "A diagonal crossing on a rising grade should be detected");
        h.succeed();
    }

    @GameTest(template = "rail_yard")
    public static void auxiliaryAndRoofEquipment(GameTestHelper h) {
        int charge=E235Auxiliary.CAPACITY;
        for (int n=0;n<E235Auxiliary.CAPACITY+10;n++) charge=E235Auxiliary.integrate(charge,false);
        h.assertTrue(charge==0 && E235Auxiliary.integrate(charge,true)>0,"Auxiliary recovery and empty limit");
        h.assertTrue(E235Auxiliary.integrate(E235Auxiliary.CAPACITY,true)==E235Auxiliary.CAPACITY,"Charge limit");
        for (int n=1;n<=11;n++)
            h.assertTrue(E235Power.carriesPS33(11,n)==(n%3==0),"Only MoHa E235 positions carry live collectors");
        h.assertTrue(E235Power.carriesPS33(3,2),"Short custom consists must keep their collector");
        h.succeed();
    }

    @GameTest(template = "rail_yard")
    public static void savedGangwayDecks(GameTestHelper h) {
        for (int version = 2; version <= 5; version++) {
            for (boolean motor : List.of(false,true)) {
                for (boolean reversed : List.of(false,true)) savedGangwayDeck(h,version,motor,reversed);
            }
        }
        h.succeed();
    }

    private static void savedGangwayDeck(GameTestHelper h,int version,boolean motor,boolean reversed) {
        var plan = E235Layout.layout(motor,version);
        var fixture = new CarriageContraption(reversed ? Direction.NORTH : Direction.SOUTH);
        fixture.anchor = BlockPos.ZERO;
        int spacing = version >= 4 ? E235Layout.BOGEY_SPACING : E235Layout.OLD_BOGEY_SPACING;
        int shift = reversed ? -spacing : 0;
        var origin = (version >= 4 ? E235Layout.SCALED_ORIGIN : E235Layout.ORIGIN).offset(0,0,shift);
        var tag = new CompoundTag();
        tag.putInt("LayoutVersion",version);
        tag.putBoolean("MotorCoach",motor);
        fixture.bounds = new AABB(origin);
        fixture.getBlocks().put(origin,new StructureBlockInfo(origin,E235Stock.BODY.get().defaultBlockState(),tag));
        plan.previousDeckProfiles.forEach((key,profile) -> {
            var pos = key.offset(0,0,shift);
            var old = E235Stock.CELL.get().defaultBlockState().setValue(E235CellBlock.PROFILE,profile);
            fixture.getBlocks().put(pos,new StructureBlockInfo(pos,old,null));
            fixture.bounds = fixture.bounds.minmax(new AABB(pos));
        });
        var world = h.getLevel();
        var copy = Contraption.fromNBT(world,fixture.writeNBT(world.registryAccess(),false),false);
        h.assertTrue(E235Layout.plan(copy) == plan,"Native save lost E235 layout version " + version);
        for (int end = motor ? -1 : 1; end <= 1; end += 2) {
            for (int side : new int[]{-1,1}) {
                double z = end*(version < 4 ? 17.96 : E235Layout.CAR_PITCH/(2*plan.scaleXZ)-.05);
                var above = E235Layout.point(copy,side*.945,2.08,z);
                var below = E235Layout.point(copy,side*.945,1.86,z);
                var pos = BlockPos.containing(E235Layout.point(copy,side*.945,2.04,z));
                var old = fixture.getBlocks().get(pos).state().getCollisionShape(world,pos);
                var loaded = copy.getBlocks().get(pos).state().getCollisionShape(world,pos);
                h.assertTrue(old.clip(above,below,pos) == null && loaded.clip(above,below,pos) != null,
                        "Saved E235 gangway edge must gain a tread, version " + version + " at " + pos);
                var tread = E235Layout.point(copy,side*.945,2.035,z);
                var boxes = copy.getSimplifiedEntityColliders();
                boolean solid = false;
                for (int i=0; i<boxes.size && !solid; i++)
                    solid = Math.abs(tread.x-boxes.centerX[i]) <= boxes.extentsX[i]
                            && Math.abs(tread.y-boxes.centerY[i]) <= boxes.extentsY[i]
                            && Math.abs(tread.z-boxes.centerZ[i]) <= boxes.extentsZ[i];
                h.assertTrue(solid,"Create must cache the migrated tread in its movement colliders, version " + version);
            }
        }
    }

    // Create indexes each entity at a bogie. Both test tracks extend past the template.
    // Keep their ends ticking and release only the tickets acquired by this test.
    private static Runnable keepTrackLoaded(GameTestHelper h,BlockPos center,int from,int to) {
        var world=h.getLevel();
        var tickets=new java.util.ArrayList<net.minecraft.world.level.ChunkPos>();
        for (int z=(center.getZ()+from)>>4;z<=(center.getZ()+to)>>4;z++) {
            var chunk=new net.minecraft.world.level.ChunkPos(center.getX()>>4,z);
            if (!world.getForcedChunks().contains(chunk.toLong()) && world.setChunkForced(chunk.x,z,true))
                tickets.add(chunk);
        }
        return ()->tickets.forEach(chunk->world.setChunkForced(chunk.x,chunk.z,false));
    }

    // Separate batches keep another yard's cleanup from unloading shared chunks.
    @GameTest(template = "rail_yard", batch = "crt_impact", timeoutTicks = 115)
    public static void contactStopAndDerail(GameTestHelper h) {
        var world=h.getLevel();
        var center=h.absolutePos(new BlockPos(5,3,14));
        var release=keepTrackLoaded(h,center,-20,50);
        for (int d=-20;d<=50;d++) {
            var rail=center.offset(0,0,d);
            world.setBlockAndUpdate(rail.below(),Blocks.SMOOTH_STONE.defaultBlockState());
            world.setBlockAndUpdate(rail, AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE,TrackShape.ZO));
        }
        var driver=h.makeMockPlayer(GameType.SURVIVAL);
        var pair=new Train[2];
        h.runAtTickTime(16,()->{
            for (int i=0;i<2;i++) {
                var pos=center.offset(0,0,i*26);
                driver.setPos(Vec3.atCenterOf(pos).add(4,1,0));
                var known=Set.copyOf(Create.RAILWAYS.trains.keySet());
                var result=E235CarItem.place(world,pos,Direction.SOUTH,driver,new ItemStack(E235Stock.CAR.get()),null,i*.08);
                h.assertTrue(result.consumesAction(),"Dispatch crash fixture "+i);
                pair[i]=Create.RAILWAYS.trains.values().stream().filter(t->!known.contains(t.id)).findFirst().orElseThrow();
            }
        });
        h.runAtTickTime(49,()->{
            var lead=pair[1].carriages.getFirst();
            var f=E235Clearance.at(lead,world.dimension());
            h.assertTrue(f!=null && f.forward().z>.98,"Fixture must face along +Z");
            var vehicle=lead.anyAvailableEntity();
            h.assertTrue(vehicle!=null,"Lead vehicle must be present for deck and impact tests");
            var cab=vehicle.getContraption();
            var footboard=E235Layout.point(cab,-.65,2.28,-15.05);
            var initial=driver.position();
            driver.setPos(vehicle.toGlobalVector(footboard.add(0,-.14,0),1));
            driver.setDeltaMovement(0,-.07,0);
            CabinSupport.support(vehicle,driver);
            h.assertTrue(vehicle.toLocalVector(driver.position(),1).distanceTo(footboard)<.001 && driver.onGround(),
                "Missed contact at the driver's footboard must be repaired in carriage coordinates");
            driver.setPos(initial);
            vehicle.collidingEntities.remove(driver);
            var driverSeat=E235Layout.plan(cab).seats.getLast().cushion();
            int shift=E235Layout.offset(cab);
            var chair=driverSeat.add(0,0,shift);
            var cell=BlockPos.containing(chair.add(0,-.01,0));
            var seatShape=cab.getBlocks().get(cell).state().getShape(cab.getContraptionWorld(),cell);
            var eye=chair.add(.85,1,-120/72d);
            var aim=chair.add(-.85,-1,-120/72d);
            h.assertTrue(CabinSupport.seatHit(E235Layout.plan(cab),shift,cell,seatShape,eye,aim,120/72d)!=null,
                "A delayed cab click at 120 km/h can put the uncorrected ray beyond the leading end");
            checkEmergencyButton(h,driver,vehicle,pair[1],pair[0]);
            var rider=net.minecraft.world.entity.EntityType.VILLAGER.create(world);
            var deck=vehicle.toGlobalVector(E235Layout.point(vehicle.getContraption(),0,2.02,0),1);
            var parked=vehicle.position();
            try {
                rider.setPos(deck);
                rider.setDeltaMovement(.05,.42,0);
                // Create tracks server-side carriage translation independently of Entity.zo.
                vehicle.setPos(parked.add(0,0,-.75));
                vehicle.setServerSidePrevPosition();
                vehicle.setPos(parked);
                DeckJump.begin(new net.neoforged.neoforge.event.entity.living.LivingEvent.LivingJumpEvent(rider));
                DeckJump.carry(vehicle,(motion,e)->motion);
                h.assertTrue(Math.abs(rider.getZ()-deck.z-.75)<.001 && rider.getDeltaMovement().x==.05
                    && rider.getDeltaMovement().y==.42,"Jump inherits deck motion once, got "+rider.position().subtract(deck)
                    +" for contact "+vehicle.getContactPointMotion(deck));
                rider.setDeltaMovement(0,-.1,0);
                vehicle.registerColliding(rider);
                DeckJump.carry(vehicle,(motion,e)->motion);
                h.assertTrue(Math.abs(rider.getZ()-deck.z-.75)<.001,"Create applies landing motion only once");
            } finally {
                vehicle.setPos(parked);
                vehicle.setServerSidePrevPosition();
                vehicle.collidingEntities.remove(rider);
                rider.discard();
            }
            var glancing=net.minecraft.world.entity.EntityType.ZOMBIE.create(world);
            var waiting=net.minecraft.world.entity.EntityType.VILLAGER.create(world);
            glancing.setPos(f.center().add(f.right().scale(2.02)).add(0,1.45,0));
            waiting.setPos(f.center().add(f.right().scale(-2.18)).add(0,1.45,0));
            world.addFreshEntity(glancing);
            world.addFreshEntity(waiting);
            try {
                pair[1].speed=120/72d;
                TrainImpact.beforeCollisions(vehicle);
                h.assertTrue(!glancing.isAlive() && waiting.getHealth()==waiting.getMaxHealth(),
                    "A 120 km/h side contact can be fatal without hitting someone standing clear");
            } finally {
                glancing.discard();
                waiting.discard();
                pair[1].speed=0;
            }
            var wither=net.minecraft.world.entity.EntityType.WITHER.create(world);
            wither.setNoAi(true);
            wither.setInvulnerableTicks(220);
            wither.setInvulnerable(true);
            wither.invulnerableTime=20;
            wither.setPos(f.center().add(0,.35,13.4));
            world.addFreshEntity(wither);
            try {
                pair[1].speed=1;
                TrainImpact.sweep(pair[1],world);
                h.assertTrue(!wither.isAlive(),"Direct hit at 72 km/h should kill even a shielded Wither");
                h.assertTrue(TrainImpact.fragments(wither,72),"The same death effect applies to the Wither");
            } finally {
                wither.discard();
                pair[1].speed=0;
            }
            var warden=net.minecraft.world.entity.EntityType.WARDEN.create(world);
            warden.setNoAi(true);
            warden.setPos(f.center().add(0,.35,13.7));
            world.addFreshEntity(warden);
            try {
                h.assertTrue(warden.isAlive() && warden.getHealth()>=500 && warden.getHealth()==warden.getMaxHealth(),
                    "Start with a full-health Warden");
                pair[1].speed=120/72d;
                TrainImpact.sweep(pair[1],world);
                h.assertTrue(warden.getHealth()==0 && TrainImpact.fragments(warden,120),
                    "A direct hit at 120 km/h must kill a full-health Warden and trigger fragments");
            } finally {
                warden.discard();
                pair[1].speed=0;
            }
            var dragon=net.minecraft.world.entity.EntityType.ENDER_DRAGON.create(world);
            dragon.setPos(f.center().add(0,24,15));
            world.addFreshEntity(dragon);
            try {
                dragon.getPhaseManager().setPhase(net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase.HOLDING_PATTERN);
                for (var part:dragon.getSubEntities()) part.setPos(dragon.position());
                pair[1].speed=120/72d;
                TrainImpact.sweep(pair[1],world);
                h.assertTrue(dragon.getHealth()==dragon.getMaxHealth(),"The dragon must be clear overhead");
                // A body hit has only a quarter of the damage of a head hit.
                dragon.getSubEntities()[2].setPos(f.center().add(0,.45,13.7));
                TrainImpact.sweep(pair[1],world);
                h.assertTrue(dragon.getHealth()==0 && TrainImpact.fragments(dragon,120) && dragon.dragonDeathTime==150,
                    "120 km/h on one dragon part must break it up here, retaining XP and fight completion");
            } finally {
                dragon.discard();
                pair[1].speed=0;
            }
            pair[0].speed=pair[0].targetSpeed=.085;
            pair[1].speed=pair[1].targetSpeed=-.085;
            E235Clearance.guard(pair[0],world);
            for (var train:pair) h.assertTrue(train.speed==0 && train.targetSpeed==0 && !train.derailed,
                "Light impact must arrest both trains without derailment");
        });
        h.runAtTickTime(56,()->{
            pair[1].speed=.09;
            E235Clearance.guard(pair[1],world);
            h.assertTrue(pair[1].speed==0,"The other train must not power away on its next tick");
        });
        h.runAtTickTime(77,()->{
            pair[0].speed=-.08;
            E235Clearance.guard(pair[0],world);
            h.assertTrue(pair[0].speed<0,"Backing away must be possible after settling");
            pair[0].speed=.25;
            pair[1].speed=-.25;
            E235Clearance.guard(pair[0],world);
        });
        h.runAtTickTime(90,()->{
            for (var train:pair) {
                h.assertTrue(train.derailed && train.graph==null && train.speed==0,
                    "Both trains must stay derailed until manual recovery");
                var car=train.carriages.getFirst().anyAvailableEntity();
                h.assertTrue(car!=null && E235Recovery.pack(car,center,driver),"A crashed car is recoverable");
            }
            release.run();
            h.succeed();
        });
    }

    @GameTest(template = "rail_yard", batch = "crt_dispatch", timeoutTicks = 230)
    public static void carDispatchDoorsSeatsAndDrive(GameTestHelper h) {
        var world = h.getLevel();
        BlockPos center = h.absolutePos(new BlockPos(5, 3, 27));
        var release=keepTrackLoaded(h,center,-30,58);
        for (int offset = -30; offset <= 58; offset++) {
            BlockPos rail = center.offset(0, 0, offset);
            world.setBlockAndUpdate(rail.below(), Blocks.SMOOTH_STONE.defaultBlockState());
            world.setBlockAndUpdate(rail, AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, TrackShape.ZO));
        }
        Player driver = h.makeMockPlayer(GameType.SURVIVAL);
        class Trip {
            Train train;
            Carriage carriage;
            CarriageContraptionEntity car;
            double before;

            void dispatch() {
                driver.setPos(center.getX()+4, center.getY()+1, center.getZ());
                driver.setYRot(180);
                var item = new ItemStack(E235Stock.CAR.get());
                driver.setItemInHand(InteractionHand.MAIN_HAND, item);
                var context = new UseOnContext(driver, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(center), Direction.UP, center, false));
                var existing = Set.copyOf(Create.RAILWAYS.trains.keySet());
                var result = item.useOn(context);
                h.assertTrue(result.consumesAction() && item.isEmpty(), "Complete car must dispatch via the track item");
                var dispatched = Create.RAILWAYS.trains.values().stream()
                    .filter(t -> !existing.contains(t.id) && driver.getUUID().equals(t.owner)).toList();
                h.assertTrue(dispatched.size() == 1, "Dispatch must register exactly one new, player-owned train");
                train = dispatched.getFirst();
                carriage = train.carriages.getFirst();
                h.assertTrue(carriage.isOnTwoBogeys() && carriage.bogeySpacing == E235Layout.BOGEY_SPACING, "Car uses the two native running bogeys");
                // A second click before Create materialises its carriage must also detect the first train.
                var second = new ItemStack(E235Stock.CAR.get());
                driver.setItemInHand(InteractionHand.MAIN_HAND, second);
                var retry = new UseOnContext(driver, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(center), Direction.UP, center, false));
                h.assertTrue(!second.useOn(retry).consumesAction() && !second.isEmpty(), "Occupied dispatch must preserve the item");
                driver.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            }

            void board() {
                car = carriage.anyAvailableEntity();
                h.assertTrue(car != null && E235Layout.isCar(car.getContraption()), "Create must materialise the E235 carriage");
                var c = car.getContraption();
                h.assertTrue(c.getSeats().size() == 40, "39 passenger places and one driver seat");
                h.assertTrue(E235Layout.heightScale(c) * 7 == 5 && E235Layout.heightScale(c) == E235Layout.horizontalScale(c),
                    "Exactly five blocks high with an equal horizontal scale");
                for (int i=0; i<E235Layout.DOORS; i++)
                    h.assertTrue(!E235Layout.doorOpen(c,i), "Newly dispatched door " + i + " should be closed");
                var from=car.toGlobalVector(E235Layout.point(c,-4.50,3.6,E235Layout.PASSENGER_DOORS[0]),1);
                var to=car.toGlobalVector(E235Layout.point(c,-.25,3.6,E235Layout.PASSENGER_DOORS[0]),1);
                var arrow=net.minecraft.world.entity.EntityType.ARROW.create(world);
                arrow.setPos(from);
                arrow.setDeltaMovement(to.subtract(from));
                world.addFreshEntity(arrow);
                arrow.tick();
                h.assertTrue(arrow.getDeltaMovement().dot(to.subtract(from))<0,"Closed door deflects an actual arrow tick");
                arrow.discard();
                var mob=net.minecraft.world.entity.EntityType.ZOMBIE.create(world);
                mob.setPos(from.subtract(0,mob.getEyeHeight(),0));
                driver.setPos(to.subtract(0,driver.getEyeHeight(),0));
                h.assertTrue(!mob.hasLineOfSight(driver),"The car shell obscures a mob's view through the closed doorway");
                mob.discard();
                var passenger = net.minecraft.world.entity.EntityType.VILLAGER.create(world);
                passenger.setPos(car.position());
                world.addFreshEntity(passenger);
                try {
                    net.createrealtrain.integration.SkeletonQa.skeletonShots(car,passenger);
                    checkRoof(car);
                } finally {
                    passenger.discard();
                }
                Vec3 localDoor = E235Layout.point(c, -2.53, 3.35, E235Layout.PASSENGER_DOORS[0]);
                driver.setShiftKeyDown(true);
                Vec3 besideDoor = car.toGlobalVector(localDoor.add(-2,0,0), 1);
                driver.setPos(besideDoor.x, besideDoor.y-driver.getEyeHeight(), besideDoor.z);
                Vec3 inward = car.applyRotation(new Vec3(1,0,0),1);
                driver.setYRot((float)Math.toDegrees(Math.atan2(-inward.x, inward.z)));
                driver.setXRot(0);
                // Create sends the first surface struck, which can belong to the neighbouring
                // cell when a thin leaf straddles the integer grid.
                BlockHitResult hit = firstSurface(car, driver);
                var doorCell = BlockPos.containing(localDoor);
                var doorInfo = c.getBlocks().get(doorCell);
                h.assertTrue(hit != null && car.handlePlayerInteraction(driver, hit.getBlockPos(), hit.getDirection(), InteractionHand.MAIN_HAND),
                    "Door should accept native ray hit " + hit + ", eye " + car.toLocalVector(driver.getEyePosition(),1)
                        + ", direction " + car.reverseRotation(driver.getLookAngle(),1) + ", reach " + driver.blockInteractionRange()
                        + ", block " + doorInfo + ", shape " + (doorInfo == null ? null : doorInfo.state().getShape(c.getContraptionWorld(),doorCell).toAabbs())
                        + ", door profile " + E235Layout.CELLS.get(doorCell).palette + ", open " + E235Layout.doorOpen(c,0));
                for (int id = 0; id < 8; id++) {
                    h.assertTrue(E235Layout.doorOpen(c, id) == (id < 4), "Only passenger doors on the selected side should open");
                    E235Interaction.setDoor(car, id, false);
                }
                driver.setShiftKeyDown(false);
                for (int id = 0; id < E235Layout.DOORS; id++) {
                    h.assertTrue(!E235Layout.doorOpen(c,id), "Door closes initially: " + id);
                    E235Interaction.setDoor(car,id,true);
                    h.assertTrue(E235Layout.doorOpen(c,id), "Door opens: " + id);
                    var copy = Contraption.fromNBT(world, c.writeNBT(world.registryAccess(), false), false);
                    h.assertTrue(E235Layout.doorOpen(copy,id), "Door state survives Create NBT: " + id);
                    E235Interaction.setDoor(car,id,false);
                }
                var seat = E235Layout.SEATS.getFirst();
                h.assertTrue(!c.getBlocks().containsKey(seat.key()), "The passenger seat is a virtual anchor");
                Vec3 cushion = car.toGlobalVector(seat.cushion(), 1);
                driver.setPos(cushion.x + 1, cushion.y + .10, cushion.z);
                driver.lookAt(EntityAnchorArgument.Anchor.EYES, cushion);
                BlockPos local = BlockPos.containing(seat.cushion().add(0,-.01,0));
                var shape=c.getBlocks().get(local).state().getShape(c.getContraptionWorld(),local);
                double tick=120/72d;
                var start=seat.cushion().add(seat.cushion().x<E235Layout.center(c).x ? .8 : -.8,1,-tick);
                var end=seat.cushion().add(0,0,-tick).subtract(start).scale(3).add(start);
                h.assertTrue(shape.clip(start,end,local)==null
                    && CabinSupport.seatHit(E235Layout.plan(c),0,local,shape,start,end,tick)!=null
                    && CabinSupport.seatHit(E235Layout.plan(c),0,local,shape,start,end,0)==null
                    && CabinSupport.seatHit(E235Layout.plan(c),0,local,shape,start.add(4,0,0),end,tick)==null,
                    "A one-tick seat click delay at 120 km/h must work only from inside the moving car");
                h.assertTrue(car.handlePlayerInteraction(driver, local, Direction.UP, InteractionHand.MAIN_HAND) && driver.getVehicle() == car,
                    "A reachable bench cushion must mount the passenger through Create interaction");
                Vec3 seated = car.getPassengerPosition(driver, 1);
                h.assertTrue(seated != null && Math.hypot(seated.x-cushion.x, seated.z-cushion.z) < .02
                    && Math.abs(seated.y-cushion.y) < 1.2, "Mounted passenger position must match the actual seat cushion");
                driver.stopRiding();
                h.assertTrue(!E235Power.energized(train),"A detached KuHa has no source of traction");
                Vec3 cab = car.toGlobalVector(E235Layout.SEATS.getLast().cushion(), 1);
                driver.setPos(cab.x, cab.y, cab.z);
                h.assertTrue(car.startControlling(E235Layout.controlPosition(c), driver), "Create driver controls must engage");
                var traction = TrainTraction.state(train);
                h.assertTrue(traction != null && traction.ratedElectric == 0 && traction.ats,
                    "The trailer cab carries ATS and has no motor of its own");
                before = carriage.leadingBogey().getAnchorPosition().z;
                E235Interaction.setDoor(car, 0, true);
            }

            void checkRoof(CarriageContraptionEntity car) {
                var c = car.getContraption();
                var cabin = car.toGlobalVector(E235Layout.point(c,0,2.1,.8),1);
                var shoulder = car.toGlobalVector(E235Layout.point(c,2.52,5.87,.8),1);
                var roof = E235Roof.near(world,cabin,8,1);
                h.assertTrue(roof.heightAt(cabin.x,cabin.z) > cabin.y+2.8,"The full saloon must be under the carriage rain shadow");
                h.assertTrue(roof.heightAt(shoulder.x,shoulder.z) > shoulder.y,"The rounded eave must shelter its outer edge");
                var dryRay = E235Shell.firstHit(world,shoulder.add(0,1,0),shoulder);
                h.assertTrue(dryRay != null,"Projectiles from above must be stopped by the rounded eave");
                var outside = car.toGlobalVector(E235Layout.point(c,5,2.1,.8),1);
                h.assertTrue(!Double.isFinite(roof.heightAt(outside.x,outside.z)),"Rain must still reach the platform beside the train");
                var edgeA = car.toGlobalVector(E235Layout.point(c,-3,5.9,17.10),1);
                var edgeB = car.toGlobalVector(E235Layout.point(c,-1,5.9,17.65),1);
                var centre = edgeA.lerp(edgeB,.5);
                h.assertTrue(!Double.isFinite(roof.heightAt(edgeA.x,edgeA.z))
                    && !Double.isFinite(roof.heightAt(edgeB.x,edgeB.z)) && !Double.isFinite(roof.heightAt(centre.x,centre.z)),
                    "The sample points must miss the rounded roof corner");
                h.assertTrue(Double.isFinite(roof.heightAlong(centre.x,centre.z,edgeB.x-centre.x,edgeB.z-centre.z)),
                    "A continuous rain strip must be stopped where it crosses the roof corner");
            }

            void accelerate() {
                h.assertTrue(car.control(E235Layout.controlPosition(car.getContraption()), List.of(0), driver), "Create should accept acceleration input in the cab");
            }

            void passage(boolean expected) {
                Vec3 p=E235Layout.point(car.getContraption(),-2.53,3.6,E235Layout.PASSENGER_DOORS[0]);
                var pos=BlockPos.containing(p);
                var c=car.getContraption();
                var collision=c.getBlocks().get(pos).state().getCollisionShape(c.getContraptionWorld(),pos);
                boolean clear=collision.clip(p.add(-.16,0,0),p.add(.16,0,0),pos)==null;
                h.assertTrue(clear==expected,"Passenger aperture must follow the actual leaf travel, clear="+clear);
                var outside=car.toGlobalVector(p.add(-1,0,0),1);
                var inside=car.toGlobalVector(p.add(.8,0,0),1);
                h.assertTrue((E235Shell.firstHit(world,outside,inside)==null)==expected,"Projectile passage must follow the door opening");
            }

            void finish() {
                var c = car.getContraption();
                h.assertTrue(!E235Layout.doorOpen(c, 0), "Traction interlock should close the reopened door before departure");
                double after = carriage.leadingBogey().getAnchorPosition().z;
                h.assertTrue(Math.abs(after-before)<.02 && Math.abs(train.speed)<.001 && !train.derailed,
                    "Taking power must leave the unpowered cab stationary");
                train.speed = 0;
                h.assertTrue(E235Recovery.pack(car, center.above(2), driver) && !Create.RAILWAYS.trains.containsKey(train.id),
                    "Recover the complete train without leaving invisible hull blocks");
                release.run();
                h.succeed();
            }
        }
        // Schedule every input up front. Registering runnables from another runnable can
        // rehash GameTestInfo's active map while its iterator is removing the current step.
        var trip = new Trip();
        h.runAtTickTime(16, trip::dispatch);
        h.runAtTickTime(28, trip::board);
        h.runAtTickTime(34,()->trip.passage(false));
        h.runAtTickTime(79,()->trip.passage(true));
        h.runAtTickTime(89,()->E235Interaction.setDoor(trip.car,0,false));
        for (int tick = 90; tick <= 185; tick++) h.runAtTickTime(tick, trip::accelerate);
        h.runAtTickTime(106,()->trip.passage(true));
        h.runAtTickTime(149,()-> {
            trip.passage(false);
            h.assertTrue(Math.abs(trip.carriage.leadingBogey().getAnchorPosition().z-trip.before)<.02,
                "Wheel must stay put after leaf contact until the mechanical lock engages");
        });
        h.runAtTickTime(187, trip::finish);
    }

    private static void checkEmergencyButton(GameTestHelper h,Player driver,CarriageContraptionEntity car,
                                             Train source,Train receiver) {
        var c=car.getContraption();
        var before=driver.position();
        try {
            driver.setPos(car.toGlobalVector(E235Layout.point(c,-1.16,2.28,-15.52),1));
            driver.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
            driver.lookAt(EntityAnchorArgument.Anchor.EYES,car.toGlobalVector(E235Layout.point(c,-.964,3.681,-16.326),1));
            var hit=firstSurface(car,driver);
            h.assertTrue(hit!=null,"Red button must lie on an interactive surface");
            source.speed=source.targetSpeed=120/72d;
            receiver.speed=receiver.targetSpeed=-.8;
            h.assertTrue(car.handlePlayerInteraction(driver,hit.getBlockPos(),hit.getDirection(),InteractionHand.MAIN_HAND)
                && CabProtection.sending(source) && source.targetSpeed==0,
                "A normal click below the clock must latch protection instead of engaging the desk");
            net.createrealtrain.platform.PlatformBrake.survey(receiver);
            h.assertTrue(CabProtection.receiving(receiver) && !CabProtection.sending(receiver)
                && net.createtraincontrol.train.TrainMascon.emergency(receiver)
                && net.createtraincontrol.train.TrainMascon.emergency(source),
                "The radio signal stops the other train without rebroadcasting");
            driver.setShiftKeyDown(true);
            CabProtection.operate(car,driver);
            h.assertTrue(CabProtection.sending(source),"An emergency cannot be reset at speed");
            for (var train:List.of(source,receiver)) {
                double start=train.speed;
                net.createrealtrain.platform.PlatformBrake.apply(train,start);
                h.assertTrue(Math.abs(train.speed)<Math.abs(start) && train.speed*start>0,
                    "Emergency must decelerate both trains progressively");
                for (int n=0;n<1000 && train.speed!=0;n++) net.createrealtrain.platform.PlatformBrake.apply(train,train.speed);
                h.assertTrue(train.speed==0 && train.targetSpeed==0,"Hold a full stop");
            }
            CabProtection.operate(car,driver);
            net.createrealtrain.platform.PlatformBrake.survey(receiver);
            h.assertTrue(!CabProtection.active(source) && !CabProtection.active(receiver),"Stopped authorized reset");
        } finally {
            driver.setShiftKeyDown(false);
            driver.setPos(before);
            source.speed=source.targetSpeed=receiver.speed=receiver.targetSpeed=0;
        }
    }

    static BlockHitResult firstSurface(CarriageContraptionEntity car, Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 start = car.toLocalVector(eye,1);
        Vec3 end = car.toLocalVector(eye.add(player.getLookAngle().scale(player.blockInteractionRange())),1);
        var c = car.getContraption();
        BlockHitResult closest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (var info : c.getBlocks().values()) {
            var hit = info.state().getShape(c.getContraptionWorld(),info.pos()).clip(start, end, info.pos());
            if (hit == null) continue;
            double d = hit.getLocation().distanceToSqr(start);
            if (d < distance) {
                distance = d;
                closest = hit;
            }
        }
        return closest;
    }
}

