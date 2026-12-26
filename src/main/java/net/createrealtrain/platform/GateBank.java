package net.createrealtrain.platform;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235DoorCycle;
import net.createrealtrain.E235Interaction;
import net.createrealtrain.E235Layout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.UUID;

final class GateBank extends BlockEntity {
    private final double[] centers = E235Layout.PASSENGER_DOORS.clone();
    private boolean wide = true;
    private boolean compact;
    private boolean crewOpen;
    private float crewFrom;
    private long crewChanged;
    private int blocked;
    // Contact ends immediately. The gate itself remains blocked for the one-second retry delay.
    private int detected;
    private final long[] clearAt = new long[4];
    private final byte[] drift = new byte[4];
    // JR EAST Technical Review 33 p.37, Fig. 9. Measured from the car's close command.
    private static final int CAR_CLOSE_LEAD = 20;
    private static final int CLEAR_TICKS = 20, CREW_TICKS = 12, SNOW_LIMIT = 2;
    private static final String SNOW = "ThresholdSnow";
    private int trackSide;
    private int mask, power;
    private final float[] initial = new float[4];
    private final long[] changed = new long[4];
    boolean powerDirty = true;
    private UUID currentCar;
    private record Dock(CarriageContraptionEntity entity, int[] doors, int crewDoor) {}

    GateBank(BlockPos pos, BlockState state) { super(PlatformDoors.BANK.get(),pos,state); }

    Direction rear() { return getBlockState().getValue(GateBlock.REAR); }
    double offset(int id) { return centers[id]; }
    boolean isWide(int id) { return wide && id == 0; }
    boolean hasCrewGate() { return compact && wide; }
    boolean crewOpen() { return crewOpen; }
    double crewCenter() { return centers[0] + (E235Layout.CREW_DOOR_Z - E235Layout.PASSENGER_DOORS[0])*sizeScale(); }
    double crewHalf() { return .55; }
    double crewPosition(double time) {
        double t = Math.clamp((time-crewChanged)/CREW_TICKS,0,1);
        return Mth.lerp(t*t*(3-2*t),crewFrom,crewOpen ? 1 : 0);
    }
    boolean obstructed(int id) { return (blocked & 1<<id) != 0; }
    boolean detected(int id) { return (detected & 1<<id) != 0; }
    int snow(int id) { return drift[id]; }
    int crewSwing() { return trackSide >= 0 ? 86 : -86; }
    double height() { return compact ? PlatformDoors.COMPACT_GATE_HEIGHT : PlatformDoors.HEIGHT; }
    double sizeScale() { return compact ? E235Layout.COMPACT_SCALE : 1; }
    int firstColumn() { return PlatformDoors.first(rear(),compact); }
    int lastColumn() { return PlatformDoors.last(rear(),compact); }
    double half(int id) { return (isWide(id) ? 2.9 : 2.0) * PlatformDoors.SCALE * sizeScale() / 2; }
    boolean wantsOpen(int id) { return (mask & 1 << id) != 0; }
    private int travelTicks(int i) {
        return PlatformDoors.travelTicks(isWide(i),wantsOpen(i),initial[i]);
    }
    double position(int i, double time) {
        return PlatformDoors.position(isWide(i),wantsOpen(i),initial[i],time-changed[i]);
    }

    void configure(double[] stops, boolean cab, int side, boolean compact) {
        System.arraycopy(stops,0,centers,0,4);
        wide = cab;
        trackSide = side;
        this.compact = compact;
        notifyClients();
    }

    Vec3 center(int i) {
        return Vec3.atBottomCenterOf(worldPosition).add(Vec3.atLowerCornerOf(rear().getNormal()).scale(centers[i]));
    }

    private void notifyClients() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
    }

    private void targets(int next) {
        if (mask == next || level == null) return;
        long now = level.getGameTime();
        for (int i = 0; i < 4; i++) if (((mask ^ next) & 1 << i) != 0) {
            initial[i] = (float)position(i,now);
            changed[i] = now;
        }
        if (level instanceof ServerLevel server) PlatformChimes.queue(server, this, mask, next);
        mask = next;
        notifyClients();
    }

    private int readPower() {
        int live = 0;
        for (int col=firstColumn(); col<=lastColumn(); col++) {
            var at = worldPosition.relative(rear(),col);
            for (int h=0; h<PlatformDoors.rows(compact); h++) if (level.hasNeighborSignal(at.above(h))) {
                live |= 1 << PlatformDoors.nearest(centers,col);
                break;
            }
        }
        return live;
    }

    boolean aligns(ServerLevel server, CarriageContraptionEntity car, int firstDoor) {
        var dock = findDock(server);
        return dock != null && dock.entity == car && dock.doors[0] / 4 == firstDoor / 4;
    }

    private Dock findDock(ServerLevel server) {
        Vec3 centre = Vec3.atBottomCenterOf(worldPosition);
        var axis = Vec3.atLowerCornerOf(rear().getNormal());
        for (var car : server.getEntitiesOfClass(CarriageContraptionEntity.class, new AABB(worldPosition).inflate(20,6,20),
            e -> e.isAlive() && E235Layout.isCar(e.getContraption()) && e.getCarriage()!=null && e.getCarriage().train != null
                && net.createrealtrain.Shinkansen.number(e.getContraption()) == 0
                && !e.getCarriage().train.derailed && Math.abs(e.getCarriage().train.speed) <= .001)) {
            Vec3 mid = PlatformDoors.carPoint(car,0,2,0);
            if (E235Layout.isUniform(car.getContraption()) != compact) continue;
            if (Math.abs(mid.y-centre.y) > .58) continue;
            double platformSide = mid.subtract(centre).dot(Vec3.atLowerCornerOf(rear().getClockWise().getNormal()));
            if (trackSide != 0 && platformSide * trackSide < 0) continue;
            Vec3 along = PlatformDoors.carPoint(car,0,2,1).subtract(mid).normalize();
            if (Math.abs(along.dot(axis)) < .998) continue;
            Vec3 right = PlatformDoors.carPoint(car,1,2,0).subtract(mid).normalize();
            double lateral = centre.subtract(mid).dot(right);
            if (Math.abs(Math.abs(lateral)-3*sizeScale()) > .36) continue;
            int side = lateral < 0 ? 0 : 4;
            int[] ids = new int[4];
            boolean fits = true;
            for (int i=0;i<4;i++) {
                int local = along.dot(axis) > 0 ? i : 3-i;
                ids[i] = side + local;
                var door = PlatformDoors.carPoint(car,lateral<0 ? -3 : 3,2,E235Layout.passengerDoorZ(car.getContraption(),local));
                // Use the real +/-350 mm stopping tolerance even at the widened end opening.
                if (Math.abs(PlatformDoors.coordinate(door,worldPosition,rear())-centers[i]) > .35*PlatformDoors.SCALE*sizeScale()
                    || Math.abs(door.subtract(center(i)).dot(right)) > .40) { fits=false; break; }
            }
            var crew = PlatformDoors.carPoint(car,lateral<0 ? -3 : 3,2,E235Layout.CREW_DOOR_Z);
            int access = hasCrewGate() && !E235Layout.isCoach(car.getContraption())
                && Math.abs(PlatformDoors.coordinate(crew,worldPosition,rear())-crewCenter()) < .30 ? 8+side/4 : -1;
            if (fits) return new Dock(car,ids,access);
        }
        return null;
    }

    private static void request(Dock dock, int i, boolean open) {
        int door = dock.doors[i];
        if (E235Layout.doorOpen(dock.entity.getContraption(),door) != open) E235Interaction.setDoor(dock.entity,door,open);
    }

    private void follow(Dock dock) {
        updateCrew(dock.crewDoor >= 0 && E235Layout.doorOpen(dock.entity.getContraption(),dock.crewDoor));
        long now = dock.entity.level().getGameTime();
        long deadline = now;
        int opened = 0;
        for (int i=0;i<4;i++) {
            int door = dock.doors[i];
            if (E235Layout.doorOpen(dock.entity.getContraption(),door)) {
                opened |= 1 << i;
            } else if (wantsOpen(i) && !obstructed(i)) {
                // A passenger finishing a normal exit during the vehicle's head start is not
                // an obstruction. Use the original command time even on repeat polls or reloads.
                var motion = E235DoorCycle.motion(dock.entity.getCarriage(),door);
                long at = motion.getLong("At");
                if (motion.contains("At") && !motion.getBoolean("Open") && now >= at && now-at < CAR_CLOSE_LEAD) {
                    opened |= 1 << i;
                    deadline = Math.max(deadline,at+CAR_CLOSE_LEAD+3);
                }
            }
        }
        protect((ServerLevel)level,opened,dock);
        for (int i = 0; i < 4; i++) {
            if (!wantsOpen(i)) deadline = Math.max(deadline, changed[i] + travelTicks(i));
        }
        if (blocked != 0 || crewOpen) deadline = Math.max(deadline,now+5);
        if (!crewOpen) deadline = Math.max(deadline,crewChanged+CREW_TICKS);
        var train=dock.entity.getCarriage().train;
        PlatformDoors.report(train,now,mask==0 && deadline<=now);
        if (deadline > now) E235Interaction.holdDepartureUntil(train, deadline);
    }

    private void updateCrew(boolean open) {
        if (crewOpen == open) return;
        crewFrom = (float)crewPosition(level.getGameTime());
        crewChanged = level.getGameTime();
        crewOpen = open;
        notifyClients();
    }

    // Check the leaf and the gap up to the actual car wall, never the saloon. On the
    // platform side a passenger standing just clear of the leaf must not trigger it.
    private boolean occupied(ServerLevel server,int id,Dock dock) {
        var axis = Vec3.atLowerCornerOf(rear().getNormal());
        var across = Vec3.atLowerCornerOf(rear().getClockWise().getNormal());
        double depth = leafDepth() - .02;
        Vec3 mid = center(id);
        double wall = 0;
        if (dock != null) {
            double x = dock.doors[id] < 4 ? -2.53 : 2.53;
            wall = PlatformDoors.carPoint(dock.entity,x,2,0).subtract(mid).dot(across);
        }
        var a = mid.subtract(axis.scale(half(id)-.035)).add(across.scale(Math.min(-depth,wall))).add(0,.035,0);
        var b = mid.add(axis.scale(half(id)-.035)).add(across.scale(Math.max(depth,wall))).add(0,height(),0);
        return !server.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,new AABB(a,b), e -> {
            if (!e.isAlive() || e.isSpectator()) return false;
            if (dock == null) return true;
            var car = dock.entity;
            if (e.getVehicle() == car) return false;
            // Compare the body centre with the actual car wall, even if the stop is offset.
            var body = car.getContraption();
            double x = car.toLocalVector(e.getBoundingBox().getCenter(),1).x - E235Layout.center(body).x;
            return Math.abs(x) > 2.53 * E235Layout.horizontalScale(body);
        }).isEmpty();
    }

    private double leafDepth() { return .15*PlatformDoors.SCALE*.5*sizeScale(); }

    private boolean packedSnow(ServerLevel server,int id) {
        if (drift[id]>=SNOW_LIMIT) return true;
        var across = rear().getClockWise();
        int first = Mth.floor(centers[id]-half(id)+.5), last = Mth.floor(centers[id]+half(id)+.5);
        for (int u=first;u<=last;u++) {
            var apron = worldPosition.relative(rear(),u).relative(across,-trackSide);
            if (!server.hasChunkAt(apron)) continue;
            var s = server.getBlockState(apron);
            if (s.is(net.minecraft.world.level.block.Blocks.SNOW_BLOCK)
                    || s.is(net.minecraft.world.level.block.Blocks.POWDER_SNOW)
                    || s.is(net.minecraft.world.level.block.Blocks.SNOW)
                    && s.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS)>=SNOW_LIMIT) return true;
        }
        return false;
    }

    // The kit occupies the threshold cells, so vanilla snow cannot settle there directly.
    private void weather(ServerLevel server) {
        if (server.getGameTime()%600!=0) return;
        boolean dirty=false;
        for (int i=0;i<4;i++) {
            BlockPos above=BlockPos.containing(center(i)).above(PlatformDoors.rows(compact));
            if (!server.hasChunkAt(above)) continue;
            var biome=server.getBiome(above).value();
            boolean snowing = server.isRaining() && server.canSeeSky(above) && biome.coldEnoughToSnow(above)
                && server.getGameRules().getInt(net.minecraft.world.level.GameRules.RULE_SNOW_ACCUMULATION_HEIGHT)>0;
            int delta=snowing ? 1 : biome.warmEnoughToRain(above) || server.getBrightness(net.minecraft.world.level.LightLayer.BLOCK,above)>11 ? -1 : 0;
            int amount=Math.clamp(drift[i]+delta,0,4);
            if (amount!=drift[i]) { drift[i]=(byte)amount; dirty=true; }
        }
        if (dirty) notifyClients();
    }

    void clearSnow(Vec3 at) {
        int i=PlatformDoors.nearest(centers,PlatformDoors.coordinate(at,worldPosition,rear()));
        if (drift[i]==0) return;
        drift[i]=0;
        level.playSound(null,worldPosition,net.minecraft.sounds.SoundEvents.SNOW_BREAK,net.minecraft.sounds.SoundSource.BLOCKS,1,1);
        notifyClients();
    }

    void protect(ServerLevel server,int requested) {
        protect(server,requested,null);
    }

    private void protect(ServerLevel server,int requested,Dock dock) {
        int before=blocked, previous=detected;
        detected=0;
        long now=server.getGameTime();
        for (int i=0;i<4;i++) {
            int bit=1<<i;
            if ((requested & bit)!=0) {
                blocked &= ~bit;
                clearAt[i]=0;
            } else if (wantsOpen(i) || position(i,now-2)>0 || obstructed(i)) {
                // Include the final two-tick sweep. An already shut gate stays shut.
                if (occupied(server,i,dock) || packedSnow(server,i)) {
                    blocked |= bit;
                    clearAt[i]=now+CLEAR_TICKS;
                    detected |= bit;
                } else if (obstructed(i) && now>=clearAt[i] && position(i,now)>=1) {
                    // A short intrusion near the end of the stroke may clear long before
                    // the reversing leaf reaches its pocket. Complete that reversal first.
                    blocked &= ~bit;
                }
            }
        }
        int target=requested|blocked;
        if (target!=mask) targets(target);
        else if (before!=blocked || previous!=detected) notifyClients();
    }

    void tick() {
        if (level == null) return;
        if (level.isClientSide) {
            if (detected!=0) PlatformWarning.hear(this);
            return;
        }
        if (!(level instanceof ServerLevel server) || server.getGameTime()%2 != 0) return;
        weather(server);
        int before = power;
        if (powerDirty) { power=readPower(); powerDirty=false; }
        var parked = findDock(server);
        if (parked == null) {
            currentCar=null;
            protect(server,0);
            updateCrew(false);
            return;
        }
        boolean arrival = !parked.entity.getUUID().equals(currentCar);
        currentCar = parked.entity.getUUID();
        // Automatic service belongs to the carriage. Redstone remains an independent manual input.
        for (int i=0;i<4;i++) {
            int bit = 1 << i;
            if ((arrival && (power&bit)!=0) || ((power^before)&bit)!=0)
                request(parked,i,(power&bit)!=0);
        }
        follow(parked);
    }

    void button(Player p, Vec3 at) {
        if (!(level instanceof ServerLevel server)) return;
        var dock = findDock(server);
        if (dock == null) {
            p.displayClientMessage(Component.translatable("message.create_real_trains.platform_no_train"),true);
            return;
        }
        double position = PlatformDoors.coordinate(at,worldPosition,rear());
        if (hasCrewGate() && Math.abs(position-crewCenter()) <= crewHalf()+.14) {
            if (dock.crewDoor < 0 || (!p.isCreative() && !p.getUUID().equals(dock.entity.getCarriage().train.owner))) return;
            E235Interaction.setDoor(dock.entity,dock.crewDoor,!E235Layout.doorOpen(dock.entity.getContraption(),dock.crewDoor));
            follow(dock);
            return;
        }
        int i = PlatformDoors.nearest(centers, position);
        request(dock,i,!E235Layout.doorOpen(dock.entity.getContraption(),dock.doors[i]));
        follow(dock);
    }

    VoxelShape shape(BlockPos cell, BlockState s) {
        double now = level == null ? 0 : level.getGameTime();
        int row=s.getValue(GateBlock.ROW);
        int col=s.getValue(GateBlock.SLICE)+PlatformDoors.first(rear());
        double start=col-.5, end=col+.5;
        double previous=firstColumn()-.5, height=Math.min(1,height()-row);
        VoxelShape result=Shapes.empty();
        if (hasCrewGate()) {
            result = interval(previous,crewCenter()-crewHalf(),start,end,height);
            double yaw = Math.toRadians(crewSwing()*crewPosition(now));
            double pivot=crewCenter()-crewHalf();
            // Rotate the same leaf as the renderer and clip the sweep to each multiblock cell.
            int pieces=yaw==0 ? 1 : 12;
            for (int piece=0;piece<pieces;piece++) {
                double a=2*crewHalf()*piece/pieces,b=2*crewHalf()*(piece+1)/pieces;
                double lo=Math.max(pivot+a*Math.cos(yaw)-.025,start);
                double hi=Math.min(pivot+b*Math.cos(yaw)+.025,end);
                if (hi<=lo) continue;
                double x0=.5+Math.min(a*Math.sin(yaw),b*Math.sin(yaw))*sizeScale()-.045;
                double x1=.5+Math.max(a*Math.sin(yaw),b*Math.sin(yaw))*sizeScale()+.045;
                double z0=lo-start,z1=hi-start;
                if (rear()==Direction.NORTH || rear()==Direction.EAST) { double swap=1-x0; x0=1-x1; x1=swap; }
                if (rear().getAxisDirection()==Direction.AxisDirection.NEGATIVE) { double swap=1-z0; z0=1-z1; z1=swap; }
                result=Shapes.or(result,rear().getAxis()==Direction.Axis.Z ? Shapes.box(x0,0,z0,x1,height,z1)
                    : Shapes.box(z0,0,x0,z1,height,x1));
            }
            previous = crewCenter()+crewHalf();
        }
        for (int i=0;i<4;i++) {
            double opening = half(i) * position(i,now);
            double left = centers[i]-opening, right=centers[i]+opening;
            result=Shapes.or(result,interval(previous,left,start,end,height));
            previous=right;
        }
        return Shapes.or(result,interval(previous,lastColumn()+.5,start,end,height));
    }

    private VoxelShape interval(double a,double b,double start,double end,double height) {
        a=Math.max(start,a); b=Math.min(end,b);
        if (a>=b || height<=0) return Shapes.empty();
        double min=a-start,max=b-start;
        if (rear().getAxisDirection()==Direction.AxisDirection.NEGATIVE) { double swap=1-min; min=1-max; max=swap; }
        double depth=leafDepth();
        return rear().getAxis()==Direction.Axis.Z ? Shapes.box(.5-depth,0,min,.5+depth,height,max)
                : Shapes.box(min,0,.5-depth,max,height,.5+depth);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag,registries);
        tag.putBoolean("CabOpening",wide);
        tag.putBoolean("Scaled",compact);
        tag.putBoolean("CrewOpen",crewOpen);
        tag.putFloat("CrewFrom",crewFrom);
        tag.putLong("CrewStart",crewChanged);
        tag.putInt("Obstructed",blocked);
        tag.putByteArray(SNOW,drift.clone());
        tag.putInt("TrackSide",trackSide);
        tag.putInt("Open",mask);
        for (int i=0;i<4;i++) {
            tag.putDouble("Position"+i,centers[i]); tag.putFloat("From"+i,initial[i]); tag.putLong("Start"+i,changed[i]);
        }
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag,registries);
        wide=!tag.contains("CabOpening") || tag.getBoolean("CabOpening");
        compact=tag.getBoolean("Scaled");
        crewOpen=compact && wide && tag.getBoolean("CrewOpen");
        crewFrom=Mth.clamp(tag.getFloat("CrewFrom"),0,1);
        crewChanged=tag.getLong("CrewStart");
        blocked=tag.getInt("Obstructed") & 15;
        detected=tag.getInt("Detected") & blocked;
        var saved=tag.getByteArray(SNOW);
        for (int i=0;i<4;i++) drift[i]=(byte)(i<saved.length ? Math.clamp(saved[i],0,4) : 0);
        trackSide=Integer.signum(tag.getInt("TrackSide"));
        mask=tag.getInt("Open") & 15;
        for (int i=0;i<4;i++) {
            double p=tag.getDouble("Position"+i);
            centers[i]=tag.contains("Position"+i) && Double.isFinite(p) && Math.abs(p)<20 ? p : E235Layout.PASSENGER_DOORS[i]*sizeScale();
            initial[i]=Mth.clamp(tag.getFloat("From"+i),0,1); changed[i]=tag.getLong("Start"+i);
        }
        powerDirty=true;
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag=saveCustomOnly(registries);
        // Sync current contact only. A save loaded later must wait for a fresh scan.
        tag.putInt("Detected",detected);
        return tag;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}




