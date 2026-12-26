package net.createrealtrain.client;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E5Trial;
import net.createtraincontrol.client.mascon.MasconClient;
import net.createtraincontrol.client.mascon.MasconHud;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Only for scripted driver shots. A client input session would override the fixture's commands. */
public final class E5TrialHud {
    private static boolean registered;

    private E5TrialHud() {}

    public static void tick() {
        if (registered || System.getProperty("createtraincontrol.docShots") == null) return;
        NeoForge.EVENT_BUS.addListener(E5TrialHud::draw);
        registered = true;
    }

    private static void draw(RenderGuiEvent.Post event) {
        var reading = E5Trial.hud();
        if (reading == null) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.screen != null || MasconClient.visible()
                || !(mc.player.getVehicle() instanceof CarriageContraptionEntity cab)
                || cab.getId() != reading.entity()) return;
        var view = reading.view();
        MasconHud.draw(event.getGuiGraphics(), view.currentSpeed() * 72, view.maxSpeed() * 72, reading.pattern(),
                reading.ats(), reading.notch(), 1, view.voltage(), view.electricWatts(), view.regenerationWatts(),
                "keyboard", false, view.mainReservoirKpa(), view.brakeCylinderKpa(), view.compressorRunning());
    }
}
