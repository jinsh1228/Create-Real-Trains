package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.trains.bogey.BogeyStyle;
import com.simibubi.create.content.trains.bogey.BogeyVisual;
import dev.engine_room.flywheel.api.instance.Instance;
import net.minecraft.nbt.CompoundTag;
import java.util.function.Consumer;

/** Both Flywheel and the vanilla renderer get their truck geometry from the car mesh. */
public final class E235BogeyVisual implements BogeyVisual {
    public static BogeyStyle.SizeRenderer renderer() {
        return new BogeyStyle.SizeRenderer((tag, angle, pt, pose, buffers, light, overlay, moving) -> {},
            (context, partialTick, inContraption) -> new E235BogeyVisual());
    }
    @Override public void update(CompoundTag tag, float angle, PoseStack pose) {}
    @Override public void updateLight(int light) {}
    @Override public void collectCrumblingInstances(Consumer<Instance> consumer) {}
    @Override public void hide() {}
    @Override public void delete() {}
}

