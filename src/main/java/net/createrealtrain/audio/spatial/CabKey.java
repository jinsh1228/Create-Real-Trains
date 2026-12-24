package net.createrealtrain.audio.spatial;

import com.mojang.blaze3d.platform.InputConstants;
import com.simibubi.create.content.contraptions.actors.trainControls.ControlsHandler;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.ArrayList;
import java.util.List;
import net.createrealtrain.E235Formation;
import net.createtraincontrol.client.mascon.MasconClient;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

/** CTCS consumes the cab's key callback before Minecraft can update normal key mappings. */
public final class CabKey extends KeyMapping {
    private static final List<CabKey> BINDINGS = new ArrayList<>();
    private boolean tapped, scanHeld;

    CabKey(String id, int code) {
        super("key.create_real_trains.audio." + id, code, "key.categories.create_real_trains.audio");
        BINDINGS.add(this);
    }

    public static void capture(int key, int scan, int action) {
        if (action == GLFW.GLFW_REPEAT || !(ControlsHandler.getContraption() instanceof CarriageContraptionEntity cab)
                || cab.getCarriage() == null || !E235Formation.isE235(cab.getCarriage().train)) return;
        if (action == GLFW.GLFW_PRESS && MasconClient.ownsKey(key, scan)) return;
        for (CabKey binding : BINDINGS) {
            if (binding.isUnbound() || !binding.matches(key, scan)) continue;
            if (action == GLFW.GLFW_RELEASE) binding.scanHeld = false;
            else if (binding.modifierActive()) {
                binding.tapped = true;
                binding.scanHeld = binding.getKey().getType() == InputConstants.Type.SCANCODE;
            }
        }
    }

    private boolean modifierActive() {
        return getKeyModifier().isActive(getKeyConflictContext());
    }

    static void resetCab() {
        for (CabKey binding : BINDINGS) binding.tapped = binding.scanHeld = false;
    }

    boolean clicked() {
        boolean pressed = tapped;
        tapped = false;
        return pressed || consumeClick();
    }

    boolean held(long window) {
        // Preserve taps shorter than a tick. Poll the current binding for longer presses, including
        // a remapped mouse button. CTCS clears KeyMapping state on entering the cab.
        boolean press = tapped;
        tapped = false;
        if (isUnbound() || !modifierActive()) return false;
        int code = getKey().getValue();
        return switch (getKey().getType()) {
            case KEYSYM -> !MasconClient.ownsKey(code, GLFW.glfwGetKeyScancode(code))
                    && (press || InputConstants.isKeyDown(window, code));
            case MOUSE -> GLFW.glfwGetMouseButton(window, code) == GLFW.GLFW_PRESS;
            case SCANCODE -> press || scanHeld || isDown();
        };
    }
}
