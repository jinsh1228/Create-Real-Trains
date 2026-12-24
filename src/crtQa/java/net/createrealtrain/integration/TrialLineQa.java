package net.createrealtrain.integration;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.condition.ScheduledDelay;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.schedule.destination.ChangeTitleInstruction;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import net.createrealtrain.E235DoorCycle;
import net.createrealtrain.E235Layout;
import net.createrealtrain.platform.PlatformDoors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.LoggerFactory;

import java.util.List;

/** A live two-stop Create schedule. Only station and platform placement is scripted. */
final class TrialLineQa {
    private static final String FIRST = "上野";
    private static final String SECOND = "東京";
    static final String FIRST_TITLE = "上野・東京方面";
    static final String SECOND_TITLE = "東京行";
    private final int entity;
    private final Stop first, second;
    private final int doorStart;
    private boolean approached, departed;
    volatile boolean opened, completed;
    private long openedAt;

    private record Stop(GlobalStation station, BlockPos platform) {}

    private TrialLineQa(int entity, Stop first, Stop second, int doorStart) {
        this.entity = entity;
        this.first = first;
        this.second = second;
        this.doorStart = doorStart;
    }

    static TrialLineQa start(ServerPlayer player, int entity) {
        // Create's signed speed points toward the first carriage when positive. The rear end swaps on reversal.
        for (boolean backwards : List.of(false,true)) {
            var first = CabLights.forCab(false,false,true,false,backwards);
            var last = CabLights.forCab(false,true,false,true,backwards);
            double speed = backwards ? -.25 : .25;
            if (first != (backwards ? CabLights.TAIL : CabLights.HEAD) || last != (backwards ? CabLights.HEAD : CabLights.TAIL)
                    || CabLights.forCab(true,false,false,true,backwards) != CabLights.OFF
                    || CabLights.forCab(false,false,false,true,backwards) != CabLights.OFF
                    || OnboardSystems.floweringEnd(speed,first) != backwards || OnboardSystems.floweringEnd(speed,last) == backwards
                    || OnboardSystems.floweringEnd(0,CabLights.TAIL) || OnboardSystems.floweringEnd(.039,CabLights.TAIL)
                    || OnboardSystems.floweringEnd(-.039,CabLights.TAIL) || OnboardSystems.floweringEnd(speed,CabLights.OFF))
                throw new IllegalStateException("Incorrect cab signals or flower speed for backwards=" + backwards);
        }
        var level = player.serverLevel();
        var car = (CarriageContraptionEntity)level.getEntity(entity);
        var train = car.getCarriage().train;
        if (!net.createrealtrain.E235Power.energized(train))
            throw new IllegalStateException("The CEE catenary has no live collector contact: "
                + ((com.george_vi.electroenergetics.mixin_interfaces.ICEETrainExtension)train).getElectricTrainData().lastVoltage);
        var leading = car.getCarriage().getLeadingPoint().getPosition(train.graph);
        var trailing = car.getCarriage().getTrailingPoint().getPosition(train.graph);
        var direction = leading.subtract(trailing);
        var front = Direction.getNearest(direction.x,direction.y,direction.z);
        var cross = front.getClockWise();
        var right = car.applyRotation(new Vec3(1,0,0), 1);
        int doorStart = right.dot(Vec3.atLowerCornerOf(cross.getNormal())) < 0 ? 0 : 4;
        var midpoint = car.toGlobalVector(E235Layout.center(car.getContraption()), 1);
        var heading = Vec3.atLowerCornerOf(front.getNormal());
        int axle = (int)Math.round(leading.subtract(midpoint).dot(heading));
        var centerTrack = BlockPos.containing(midpoint);
        var first = placeStop(player, centerTrack.relative(front, 36), front, cross, axle, FIRST);
        var second = placeStop(player, centerTrack.relative(front, 70), front, cross, axle, SECOND);
        train.runtime.setSchedule(new Schedule(List.of(title(FIRST_TITLE), entry(FIRST,12),
            title(SECOND_TITLE), entry(SECOND,12)), false, 0), false);
        if (train.navigation.findPathTo(first.station(), Double.MAX_VALUE) == null)
            throw new IllegalStateException("No forward route from " + centerTrack + " to " + first.platform()
                + " with conductors " + train.hasForwardConductor() + "/" + train.hasBackwardConductor());
        Create.RAILWAYS.markTracksDirty();
        return new TrialLineQa(entity, first, second, doorStart);
    }

    private static Stop placeStop(ServerPlayer player, BlockPos midpoint, Direction front, Direction cross, int axle, String name) {
        var level = player.serverLevel();
        var rail = midpoint.relative(front, axle);
        var stationPos = rail.relative(cross.getOpposite(), 3).above();
        var station = station(level,rail,stationPos,front,name);

        var floor = midpoint.relative(cross, 2).above();
        for (int length=-13; length<=13; length++) for (int width=0; width<5; width++) {
            var at = floor.relative(front,length).relative(cross,width);
            var facing = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
            level.setBlockAndUpdate(at,width == 0 ? PlatformDoors.EDGE.get().defaultBlockState().setValue(facing,cross.getOpposite())
                : Blocks.SMOOTH_STONE.defaultBlockState());
            if (width == 1) level.setBlockAndUpdate(at.above(),PlatformDoors.TACTILE.get().defaultBlockState().setValue(facing,cross.getOpposite()));
        }
        var kit = new ItemStack(PlatformDoors.KIT.get());
        player.setYRot(front.toYRot());
        player.setItemInHand(InteractionHand.MAIN_HAND,kit);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(floor.above()),Direction.UP,floor,false);
        if (!kit.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,hit)).consumesAction())
            throw new IllegalStateException("Could not install the trial gate bank at " + floor);
        player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        return new Stop(station,floor.above());
    }

    static GlobalStation station(ServerLevel level, BlockPos rail, BlockPos stationPos, Direction front, String name) {
        level.setBlockAndUpdate(stationPos, AllBlocks.TRACK_STATION.getDefaultState());
        var stationBlock = (StationBlockEntity)level.getBlockEntity(stationPos);
        if (stationBlock == null) throw new IllegalStateException("Missing Create station at " + stationPos);
        var target = new CompoundTag();
        target.put("TargetTrack", NbtUtils.writeBlockPos(rail.subtract(stationPos)));
        // Create stores the direction of the track side from which the train approaches.
        target.putBoolean("TargetDirection", front.getAxisDirection() == Direction.AxisDirection.NEGATIVE);
        target.putBoolean("Ortho", true);
        stationBlock.edgePoint.read(target, level.registryAccess(), true);
        stationBlock.edgePoint.tick();
        var station = stationBlock.getStation();
        if (station == null) throw new IllegalStateException("Could not link station " + name + " to rail " + rail);
        stationBlock.updateName(name);
        stationBlock.setChanged();
        return station;
    }

    static ScheduleEntry entry(String name, int dwell) {
        var destination = new DestinationInstruction();
        destination.getData().putString("Text", name);
        var delay = new ScheduledDelay();
        delay.getData().putInt("Value", dwell);
        return new ScheduleEntry(destination,List.of(List.of(delay)));
    }

    static ScheduleEntry title(String text) {
        var instruction = new ChangeTitleInstruction();
        instruction.getData().putString("Text",text);
        return new ScheduleEntry(instruction,List.of());
    }

    void verify(ServerPlayer player) {
        if (completed) return;
        var level = player.serverLevel();
        var car = (CarriageContraptionEntity)level.getEntity(entity);
        if (car == null) throw new IllegalStateException("Trial train left the loaded test line");
        Train train = car.getCarriage().train;
        GlobalStation current = train.getCurrentStation();
        approached |= train.navigation.destination == first.station() && Math.abs(train.speed) > .001;
        if (approached && current == first.station() && !opened && allOpen(level, car, first.platform())) {
            openedAt = level.getGameTime();
            opened = true;
            LoggerFactory.getLogger("E235-QA").info("E235 QA automatic first stop opened four carriage doors and matching platform gates");
        }
        if (opened && !departed && current != second.station() && Math.abs(train.speed) > .001) {
            for (int door=0;door<4;door++) {
                var motion = E235DoorCycle.motion(car.getCarriage(),doorStart+door);
                if (E235Layout.doorOpen(car.getContraption(),doorStart+door) || motion.getBoolean("Open")
                    || level.getGameTime()-motion.getLong("At") < E235DoorCycle.LOCK_TICKS
                    || PlatformDoors.isOpen(level,first.platform(),door) || !gateBlocks(level,first.platform(),door))
                    throw new IllegalStateException("Automatic departure before the rolling-stock lock and platform leaves finished " + door);
            }
            if (level.getGameTime()-openedAt<60) throw new IllegalStateException("Schedule departed without a meaningful dwell");
            departed = true;
            LoggerFactory.getLogger("E235-QA").info("E235 QA automatic departure waited for both the car locks and the platform leaves");
        }
        if (departed && current == second.station() && allOpen(level, car, second.platform())) {
            completed = true;
            LoggerFactory.getLogger("E235-QA").info("E235 QA automatic terminus stop opened four facing doors and kept the opposite doors shut");
        }
    }

    private boolean allOpen(ServerLevel level, CarriageContraptionEntity car, BlockPos platform) {
        if (Math.abs(car.getCarriage().train.speed) > .001) return false;
        for (int i=0; i<4; i++) {
            var contraption = car.getContraption();
            if (!E235Layout.doorOpen(contraption,doorStart+i) || E235Layout.doorOpen(contraption,(doorStart+i+4)%8)
                || !PlatformDoors.isOpen(level,platform,i) || gateBlocks(level,platform,i)) return false;
            if (level.getGameTime()-E235DoorCycle.motion(car.getCarriage(),doorStart+i).getLong("At") < 80) return false;
        }
        return true;
    }

    int viewSide() { return doorStart == 0 ? -1 : 1; }

    private boolean gateBlocks(ServerLevel level, BlockPos platform, int door) {
        var center = PlatformDoors.openingCenter(level,platform,door);
        var point = center.add(0,.9,0);
        var cell = BlockPos.containing(point);
        var axis = level.getBlockState(platform).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
        var across = Vec3.atLowerCornerOf(axis.getClockWise().getNormal()).scale(.45);
        return level.getBlockState(cell).getCollisionShape(level,cell).clip(point.subtract(across),point.add(across),cell)!=null;
    }
}
