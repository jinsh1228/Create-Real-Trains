package net.createtraincontrol.registry;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** Rear power connectors on station equipment. */
public final class CTDevices {
    private CTDevices() { }

    public static void register(IEventBus bus) {
        bus.addListener(CTDevices::capabilities);
    }

    public static void capabilities(RegisterCapabilitiesEvent event) {
        var energy = Capabilities.EnergyStorage.BLOCK;
        event.registerBlockEntity(energy, CTBlocks.CONTROL_COMPUTER_ENTITY.get(), (computer, side) -> computer.energy(side));
        event.registerBlockEntity(energy, CTBlocks.MICROCOMPUTER_ENTITY.get(), (computer, side) -> computer.energy(side));
        event.registerBlockEntity(energy, CTBlocks.DISPATCH_ENTITY.get(), (computer, side) -> computer.energy(side));
        event.registerBlockEntity(energy, CTBlocks.DISPLAY_BOARD_ENTITY.get(), (board, side) -> board.energy(side));
    }
}
