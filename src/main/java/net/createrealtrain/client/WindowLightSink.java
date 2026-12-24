package net.createrealtrain.client;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Client-side hook for moving car window/door light spill so alternate backends can plug in later. */
public interface WindowLightSink {
    void draw(Level level, Vec3 view, Matrix4f model, MultiBufferSource buffers,
              Vec3 origin, Vec3 direction, float range, float strength, int color);

    default void flush(MultiBufferSource buffers) {}
}
