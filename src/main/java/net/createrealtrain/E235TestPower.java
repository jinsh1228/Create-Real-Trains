package net.createrealtrain;

import com.george_vi.electroenergetics.CEEBlocks;
import com.george_vi.electroenergetics.CEEWireTypes;
import com.george_vi.electroenergetics.content.creative_battery.CreativeBatteryBlock;
import com.george_vi.electroenergetics.content.creative_battery.CreativeBatteryDevice;
import com.george_vi.electroenergetics.content.creative_battery.CreativeBatteryBlockEntity;
import com.george_vi.electroenergetics.foundation.scroll_value.VoltageScrollValueBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.george_vi.electroenergetics.content.railway_electrification.catenary.CatenaryHolderBlock;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import net.createtraincontrol.registry.CTWires;
import net.createtraincontrol.train.HighCapacityCatenary;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

import java.util.List;

/** Fixture equipment supplies the native world circuit through a real catenary, with a switchable voltage. */
public final class E235TestPower {
    public static final double LIVE_VOLTAGE = 3_000;
    private E235TestPower() {}

    public static BlockPos build(ServerLevel level, BlockPos rail, int start, int end) {
        return build(level,rail,start,end,false);
    }

    public static BlockPos build(ServerLevel level, BlockPos rail, int start, int end, boolean highCapacity) {
        return build(level,rail,start,end,highCapacity,z -> 6);
    }

    public static BlockPos build(ServerLevel level, BlockPos rail, int start, int end, boolean highCapacity,
                                 java.util.function.IntUnaryOperator wireHeight) {
        var holder = CEEBlocks.CATENARY_HOLDER.getDefaultState().setValue(CatenaryHolderBlock.STYLE,CatenaryHolderBlock.Style.LOW);
        var infrastructure = InfrastructureSavedData.load(level);
        BlockPos previous = null;
        BlockPos feed = null;
        for (int z = start; ; z = Math.min(z+18,end)) {
            var at = rail.offset(0,wireHeight.applyAsInt(rail.getZ()+z),z);
            level.setBlockAndUpdate(at,holder);
            infrastructure.registerOrUpdateNodes(at,List.of(0));
            if (previous != null) {
                if (highCapacity) HighCapacityCatenary.connect(infrastructure,previous,at);
                else infrastructure.connectCatenary(previous,at);
            }
            previous = at;
            if (feed == null || Math.abs(z) < Math.abs(feed.getZ()-rail.getZ())) feed = at;
            if (z == end) break;
        }
        var battery = rail.offset(9,3,0);
        var ground = battery.relative(Direction.EAST,2).below();
        level.setBlockAndUpdate(ground.below(),Blocks.DIRT.defaultBlockState());
        level.setBlockAndUpdate(ground,CEEBlocks.GROUND_ROD.getDefaultState());
        level.setBlockAndUpdate(battery,CEEBlocks.CREATIVE_BATTERY.getDefaultState().setValue(CreativeBatteryBlock.FACING,Direction.UP));
        infrastructure.registerOrUpdateNodes(ground,List.of(0));
        infrastructure.registerOrUpdateNodes(battery,List.of(0,1));
        var cable = highCapacity ? CTWires.HIGH_CAPACITY.get() : CEEWireTypes.HEAVILY_INSULATED.get();
        infrastructure.connect(new InWorldNode(0,ground),new InWorldNode(0,battery),cable);
        infrastructure.connect(new InWorldNode(1,battery),new InWorldNode(0,feed),cable);
        return battery;
    }

    public static boolean voltage(ServerLevel level, BlockPos battery, double volts) {
        var device = DevicesSavedData.load(level).getDevice(battery,CreativeBatteryDevice.class);
        if (device == null || !(level.getBlockEntity(battery) instanceof CreativeBatteryBlockEntity source)
            || !(source.getBehaviour(ScrollValueBehaviour.TYPE) instanceof VoltageScrollValueBehaviour setting)) return false;
        // CEE restores its circuit from the value saved on the physical supply block.
        setting.setValue((int)Math.round(volts * 1000));
        source.setChanged();
        device.voltage = setting.getVoltage();
        return true;
    }
}
