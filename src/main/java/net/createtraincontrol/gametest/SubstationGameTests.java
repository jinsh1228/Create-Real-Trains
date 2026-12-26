package net.createtraincontrol.gametest;

import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.power.RailBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public class SubstationGameTests {
    @GameTest(template = "test_empty")
    public static void parentReceivesFeAndRelayHasNoIndependentSupply(GameTestHelper h) {
        var parent = new BlockPos(2, 2, 2);
        var relay = new BlockPos(4, 2, 2);
        h.setBlock(parent, RailBlocks.SUBSTATION.get());
        h.setBlock(relay, RailBlocks.RELAY.get());
        var level = h.getLevel();
        var buffer = level.getCapability(Capabilities.EnergyStorage.BLOCK, h.absolutePos(parent), Direction.WEST);
        h.assertTrue(buffer != null && buffer.canReceive() && !buffer.canExtract(),
            "The parent exposes a receive-only energy buffer");
        h.assertTrue(buffer.receiveEnergy(10_000, true) == 10_000 && buffer.getEnergyStored() == 0,
            "Simulated cable transfers do not create free energy");
        h.assertTrue(buffer.receiveEnergy(10_000, false) == 10_000 && buffer.getEnergyStored() == 10_000,
            "A committed transfer is stored exactly once");
        h.assertTrue(level.getCapability(Capabilities.EnergyStorage.BLOCK, h.absolutePos(relay), Direction.WEST) == null,
            "The relay cannot be energized independently");
        h.succeed();
    }
}
