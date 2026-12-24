package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Matrix4f;

/** Bounded, depth-tested spill for moving windows. Never tessellate the track or platform model. */
final class CarWindowLight implements WindowLightSink {
    static final CarWindowLight INSTANCE = new CarWindowLight();
    static final RenderType LAYER = RenderType.create("crt_window_light",DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.QUADS,16384,RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
            .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
            .setCullState(RenderStateShard.NO_CULL)
            .setWriteMaskState(RenderStateShard.COLOR_WRITE).createCompositeState(false));

    private CarWindowLight() {}

    @Override
    public void draw(Level level, Vec3 view, Matrix4f model, MultiBufferSource buffers, Vec3 origin,
                     Vec3 direction, float range, float strength, int color) {
        drawSpill(level, view, model, buffers, origin, direction, range, strength, color);
    }

    @Override
    public void flush(MultiBufferSource buffers) {
        if (buffers instanceof MultiBufferSource.BufferSource source) source.endBatch(LAYER);
    }

    static void drawSpill(Level level, Vec3 view, Matrix4f model, MultiBufferSource buffers, Vec3 origin,
                          Vec3 direction, float range, float strength, int color) {
        var hit = level.clip(new ClipContext(origin,origin.add(direction.scale(range)),
            ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,CollisionContext.empty()));
        if (hit.getType()!=HitResult.Type.BLOCK || hit.getDirection()!=Direction.UP) return;
        Vec3 center = hit.getLocation();
        // A soft patch follows the actual floor height. Clip the edge against each
        // supporting block, so light cannot hang in the air past the platform.
        double radius = Mth.clamp(origin.distanceTo(center)*.41,1.1,2.1);
        var cell = new BlockPos.MutableBlockPos();
        int y = hit.getBlockPos().getY();
        var out = buffers.getBuffer(LAYER);
        for (int x=Mth.floor(center.x-radius); x<=center.x+radius; x++) {
            for (int z=Mth.floor(center.z-radius); z<=center.z+radius; z++) {
                cell.set(x,y,z);
                if (!level.isLoaded(cell)) continue;
                var shape=level.getBlockState(cell).getCollisionShape(level,cell);
                if (shape.isEmpty() || Math.abs(y+shape.max(Direction.Axis.Y)-center.y)>.002) continue;
                // Limit the projection to broad surfaces, including platforms and slabs.
                if (shape.max(Direction.Axis.X)-shape.min(Direction.Axis.X)<.95
                        || shape.max(Direction.Axis.Z)-shape.min(Direction.Axis.Z)<.95) continue;
                vertex(out,model,view,center,x,z,radius,strength,color);
                vertex(out,model,view,center,x,z+1,radius,strength,color);
                vertex(out,model,view,center,x+1,z+1,radius,strength,color);
                vertex(out,model,view,center,x+1,z,radius,strength,color);
            }
        }
    }

    private static void vertex(VertexConsumer out, Matrix4f model, Vec3 view, Vec3 center,
                               int x, int z, double radius, float strength, int color) {
        double dx=x-center.x, dz=z-center.z;
        double fade=Math.max(0,1-(dx*dx+dz*dz)/(radius*radius));
        int alpha=(int)(156*strength*fade*fade);
        out.addVertex(model,(float)(x-view.x),(float)(center.y-view.y+.005),(float)(z-view.z))
            .setColor((alpha<<24)|color);
    }
}
