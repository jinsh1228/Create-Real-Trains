package net.createtraincontrol.compat.electro;

import net.createtraincontrol.power.RailPower;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * A regulated, input-only FE adapter. One FE/t supplies 1000 W. Accounting in watt-ticks
 * lets a single 20 W panel run 50 ticks on one FE without rounding up every tick.
 */
public final class StationEnergy implements IEnergyStorage {
    private static final int UNITS = 1000;
    private static final int CAPACITY = 16 * UNITS;
    private static final double VOLTS_SQUARED = 120 * 120;
    private static final String KEY = "StationWattTicks";
    private final BlockEntity owner;
    private int stored;

    public StationEnergy(BlockEntity owner) {
        this.owner = owner;
    }

    public void tick(ResistiveLoad device) {
        var level = owner.getLevel();
        double resistance = device.ohms();
        if (level == null || level.isClientSide || !(resistance > 0) || !Double.isFinite(resistance)) {
            return;
        }
        double watts = VOLTS_SQUARED / resistance;
        int units = Math.max(1, (int) Math.round(watts));
        if (stored >= units) {
            stored -= units;
            owner.setChanged();
        } else if (!RailPower.stationSupply(level, owner.getBlockPos(), watts)) {
            return;
        }
        device.acceptSolution(resistance, VOLTS_SQUARED);
    }

    @Override
    public int receiveEnergy(int maxReceive, boolean simulate) {
        int accepted = Math.min(Math.max(0, maxReceive), (CAPACITY - stored) / UNITS);
        if (accepted > 0 && !simulate) {
            stored += accepted * UNITS;
            owner.setChanged();
        }
        return accepted;
    }

    @Override public int extractEnergy(int maxExtract, boolean simulate) { return 0; }
    @Override public int getEnergyStored() { return stored / UNITS; }
    @Override public int getMaxEnergyStored() { return CAPACITY / UNITS; }
    @Override public boolean canExtract() { return false; }
    @Override public boolean canReceive() { return true; }

    public void write(CompoundTag tag) {
        if (stored > 0) {
            tag.putInt(KEY, stored);
        }
    }

    public void read(CompoundTag tag) {
        stored = Math.clamp(tag.getInt(KEY), 0, CAPACITY);
    }
}
