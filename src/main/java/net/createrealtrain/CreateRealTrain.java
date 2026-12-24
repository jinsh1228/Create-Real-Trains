package net.createrealtrain;

import net.neoforged.bus.api.IEventBus;

/** Rolling stock, DIY doors/seats, platform doors, and ATOS integration registered by the unified mod. */
public final class CreateRealTrain {
    private CreateRealTrain() {}

    public static void register(IEventBus bus) {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(E235SpeedCommand::register);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            net.createrealtrain.integration.PlatformAnnouncement::starting);
        E235Stock.register(bus);
        net.createrealtrain.diy.DiyPassengerDoors.register(bus);
        net.createrealtrain.diy.DiySeats.register(bus);
        E235Power.register(bus);
        net.createrealtrain.platform.PlatformDoors.register(bus);
        net.createrealtrain.platform.PlatformAlarm.register(bus);
        net.createrealtrain.integration.OnboardSystems.register(bus);
    }
}
