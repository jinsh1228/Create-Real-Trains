package net.createrealtrain.audio.spatial;

import com.simibubi.create.content.contraptions.actors.trainControls.ControlsHandler;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235Formation;
import net.createrealtrain.E235Layout;
import net.createrealtrain.audio.DepartureRequest;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

final class DepartureKeys {
    private final CabKey button = new CabKey("departure_ja",GLFW.GLFW_KEY_KP_6);
    private boolean held;

    void register(RegisterKeyMappingsEvent event) {
        event.register(button);
    }

    void update(Minecraft mc) {
        var player = mc.player;
        if (player == null || mc.screen != null || !mc.isWindowActive()) return;
        boolean down = button.held(mc.getWindow().getWindow());
        boolean trigger = !held && down;
        held = down;
        if (!trigger) return;
        var vehicle = ControlsHandler.getContraption() instanceof CarriageContraptionEntity active
            ? active : player.getVehicle();
        if (vehicle instanceof CarriageContraptionEntity car && car.getCarriage() != null
                && car.getContraption() != null && E235Formation.isE235(car.getCarriage().train)
                && !E235Layout.isCoach(car.getContraption()))
            PacketDistributor.sendToServer(new DepartureRequest(car.getId(),0));
    }
}
