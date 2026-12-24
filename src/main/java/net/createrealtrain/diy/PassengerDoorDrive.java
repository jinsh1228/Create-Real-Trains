package net.createrealtrain.diy;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.createrealtrain.E235DoorCycle;
import net.createrealtrain.platform.PlatformDoors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;

/** The same persisted opening cycle follows the anchor through assembly and disassembly. */
record PassengerDoorDrive(ServerLevel level, BlockPos anchor, BlockState state, CompoundTag motion,
        AbstractContraptionEntity entity, PassengerDoorController controller) {
    static PassengerDoorDrive stationary(PassengerDoorController be) {
        return new PassengerDoorDrive((ServerLevel)be.getLevel(), be.getBlockPos(), be.getBlockState(), be.motion, null, be);
    }

    static PassengerDoorDrive moving(AbstractContraptionEntity entity, BlockPos anchor) {
        var info = entity.getContraption().getBlocks().get(anchor);
        if (info == null || !(info.state().getBlock() instanceof PassengerDoorBlock)
                || !PassengerDoorBlock.isAnchor(info.state()) || info.nbt() == null) return null;
        var nbt = info.nbt();
        if (!nbt.contains(PassengerDoorController.MOTION)) nbt.put(PassengerDoorController.MOTION, new CompoundTag());
        return new PassengerDoorDrive((ServerLevel)entity.level(), anchor, info.state(),
            nbt.getCompound(PassengerDoorController.MOTION), entity, null);
    }

    PassengerDoorBlock block() { return (PassengerDoorBlock)state.getBlock(); }

    void checkPower() {
        boolean powered = powered();
        if (motion.getBoolean("Power") == powered) return;
        motion.putBoolean("Power", powered);
        dirty();
        command(powered);
    }

    private boolean powered() {
        for (int c = 0; c < block().width(); c++) for (int r = 0; r < block().rows(); r++) {
            var local = PassengerDoorBlock.part(anchor, state, c, r);
            if (entity == null) {
                if (level.hasNeighborSignal(local)) return true;
            } else {
                var worldPos = BlockPos.containing(entity.toGlobalVector(Vec3.atCenterOf(local), 1));
                if (level.hasNeighborSignal(worldPos)) return true;
                // Carried power sources and already-powered levers retain their local orientation.
                var contraption = entity.getContraption();
                for (var direction : Direction.values()) {
                    var next = local.relative(direction);
                    var other = contraption.getBlocks().get(next);
                    if (other != null && other.state().isSignalSource()
                            && other.state().getSignal(contraption.getContraptionWorld(), next, direction) > 0) return true;
                }
            }
        }
        return false;
    }

    void toggle() { command(!state.getValue(PassengerDoorBlock.OPEN)); }

    private void command(boolean open) {
        boolean previous = state.getValue(PassengerDoorBlock.OPEN);
        if (previous == open) return;
        long now = level.getGameTime();
        float from = fraction(state,motion,now);
        motion.putLong("At", now);
        motion.putFloat("From", from);
        dirty();
        publish(open, Math.round(from * 8), true);
        if (controller != null) {
            var current = controller.getBlockState();
            level.sendBlockUpdated(anchor,current,current,Block.UPDATE_CLIENTS);
        }
        PassengerDoorCue.send(this, open);
    }

    void advance() {
        if (!motion.contains("At")) return;
        boolean open = state.getValue(PassengerDoorBlock.OPEN);
        long now = level.getGameTime();
        long age = Math.max(0, now - motion.getLong("At"));
        int duration = block().platform ? PlatformDoors.travelTicks(false,open,motion.getFloat("From")) :
            (open ? Mth.ceil(E235DoorCycle.FULL_OPEN_TICKS) : E235DoorCycle.LOCK_TICKS);
        boolean active = age < duration;
        publish(open, Math.round(fraction(state,motion,now) * 8), active && (age / 5) % 2 == 0);
        if (!active) {
            motion.remove("At");
            motion.remove("From");
            dirty();
        }
    }

    static float fraction(BlockState state,CompoundTag motion,double now) {
        if (motion == null || !motion.contains("At")) return state.getValue(PassengerDoorBlock.STEP) / 8f;
        boolean open = state.getValue(PassengerDoorBlock.OPEN);
        float elapsed = (float)Math.max(0, now - motion.getLong("At"));
        float from = motion.getFloat("From");
        if (!((PassengerDoorBlock)state.getBlock()).platform) return E235DoorCycle.value(0, open, from, elapsed);
        return (float)PlatformDoors.position(false,open,from,elapsed);
    }

    private void dirty() { if (controller != null) controller.setChanged(); }

    private void publish(boolean open, int step, boolean lit) {
        if (state.getValue(PassengerDoorBlock.OPEN) == open && state.getValue(PassengerDoorBlock.STEP) == step
                && state.getValue(PassengerDoorBlock.LIT) == lit) return;
        for (int c = 0; c < block().width(); c++) for (int r = 0; r < block().rows(); r++) {
            var pos = PassengerDoorBlock.part(anchor, state, c, r);
            var info = entity == null ? null : entity.getContraption().getBlocks().get(pos);
            var old = entity == null ? level.getBlockState(pos) : info == null ? null : info.state();
            if (old == null || !PassengerDoorBlock.matches(state, old, c, r)) continue;
            var next = old.setValue(PassengerDoorBlock.OPEN, open).setValue(PassengerDoorBlock.STEP, step).setValue(PassengerDoorBlock.LIT, lit);
            if (entity == null) level.setBlock(pos, next, Block.UPDATE_CLIENTS);
            else entity.setBlock(pos, new StructureBlockInfo(pos, next, info.nbt()));
        }
        if (entity != null && state.getValue(PassengerDoorBlock.STEP) != step) entity.getContraption().invalidateColliders();
    }
}
