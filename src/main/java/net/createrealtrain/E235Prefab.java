package net.createrealtrain;

import com.simibubi.create.content.contraptions.actors.trainControls.ControlsBlock;
import com.simibubi.create.content.trains.entity.CarriageContraption;
import net.createrealtrain.integration.MediaLink;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import org.apache.commons.lang3.tuple.Pair;

/** Builds the native CarriageContraption in memory, without modifying any world blocks. */
final class E235Prefab extends CarriageContraption {
    E235Prefab(ServerLevel level, ItemStack item, boolean motor, boolean reversed, int number) {
        this(level, item, motor, reversed, number, 0);
    }

    E235Prefab(ServerLevel level, ItemStack item, boolean motor, boolean reversed, int number, int car) {
        this(level, item, motor, reversed, number, car, false);
    }

    E235Prefab(ServerLevel level, ItemStack item, boolean motor, boolean reversed, int number, int car, boolean linked) {
        super(reversed ? Direction.NORTH : Direction.SOUTH);
        int shift = reversed ? -(car != 0 ? E5.BOGEY_SPACING : E235Layout.BOGEY_SPACING) : 0;
        boolean trailer = E235CarItem.isTrailer(item);
        E235Layout plan = car != 0 ? E235Layout.e5(car) : trailer ? E235Layout.TRAILER : number==0 ? (motor ? E235Layout.MOTOR : E235Layout.CAB) : E235Layout.seibuLayout(motor);
        anchor = BlockPos.ZERO;
        BlockPos origin = (car != 0 ? E5.ORIGIN : E235Layout.SCALED_ORIGIN).offset(0,0,shift);
        bounds = new AABB(origin);
        CompoundTag markerData = new CompoundTag();
        markerData.putInt("LayoutVersion", 5);
        if (car != 0) {
            Shinkansen.write(markerData, car);
        }
        if (motor) markerData.putBoolean("MotorCoach", true);
        if (trailer) markerData.putBoolean(E235Layout.TRAILER_KEY, true);
        if (number!=0) markerData.putInt(Seibu2071.CAR_NUMBER,number);
        MediaLink.copyToBody(item, markerData);
        add(level, origin, E235Stock.BODY.get().defaultBlockState(), markerData.isEmpty() ? null : markerData);
        if (motor && !trailer) {
            add(level,origin.offset(1,0,-3),E235Stock.TRACTION_BUS.get().defaultBlockState(),null);
        }
        plan.cells.forEach((pos, cell) -> {
            BlockState state = !motor && pos.equals(plan.controls)
                ? E235Stock.CONTROLS.get().defaultBlockState().setValue(ControlsBlock.FACING, Direction.SOUTH)
                    .setValue(ControlsBlock.OPEN,true).setValue(E235ControlsBlock.COMPACT,true).setValue(E235ControlsBlock.SCALED,true)
                    .setValue(E235ControlsBlock.SEIBU,number!=0).setValue(E235ControlsBlock.SHINKANSEN, car != 0)
                    .setValue(E235ControlsBlock.J_SERIES, Shinkansen.n700(car))
                : E235Stock.CELL.get().defaultBlockState().setValue(E235CellBlock.PROFILE, cell.palette);
            if (linked && cell.door == E5Coupling.COVER)
                state = state.setValue(E235CellBlock.OPEN, true);
            add(level, pos.offset(0,0,shift), state, null);
        });
        for (var seat : plan.seats) getSeats().add(seat.key().offset(0,0,shift));
        if (!motor) {
            conductorSeats.put(getSeats().getLast(), Couple.create(!reversed, reversed));
            // A prefab cab can follow a Create schedule without a separate conductor block.
            blockConductors = Couple.create(!reversed, reversed);
        }
        expandBoundsAroundAxis(Direction.Axis.Y);
    }

    private void add(ServerLevel level, BlockPos pos, BlockState state, CompoundTag data) {
        addBlock(level, pos, Pair.of(new StructureBlockInfo(pos, state, data), null));
        if (data != null) updateTags.put(pos, data.copy());
    }
}

