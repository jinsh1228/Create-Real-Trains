package net.createrealtrain.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.IdentityHashMap;
import net.createrealtrain.E235Variant;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.lwjgl.opengl.GL11;

/** One static vertex buffer per mesh group, shared across all cars, liveries and trains. */
@EventBusSubscriber(modid="create_real_trains", value=Dist.CLIENT, bus=EventBusSubscriber.Bus.MOD)
public final class CarGpuMesh {
    private static final boolean ENABLED = !Boolean.getBoolean("createrealtrain.disableCarVbo");
    private static final int BUDGET = 64 << 20;
    private static final IdentityHashMap<CarMesh.Batch,VertexBuffer> BUFFERS = new IdentityHashMap<>();
    private static ShaderInstance shader;
    private static int residentBytes;

    private CarGpuMesh() {}

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) throws IOException {
        HeadlightProjection.register(event);
        if (!ENABLED) return;
        var id = ResourceLocation.fromNamespaceAndPath("create_real_trains","car");
        event.registerShader(new ShaderInstance(event.getResourceProvider(),id,DefaultVertexFormat.NEW_ENTITY), next -> {
            // The game owns the program. We own the buffers, including on F3+T.
            CarMesh.invalidate();
            shader = next;
        });
    }

    static void clear() {
        FrontDamage.reload();
        BUFFERS.values().forEach(VertexBuffer::close);
        BUFFERS.clear();
        residentBytes = 0;
    }

    static boolean available(MultiBufferSource buffers) {
        // Preserve the special passes used by shader packs, outlines, previews and other mods.
        return shader != null && RenderSystem.isOnRenderThread()
            && buffers == Minecraft.getInstance().renderBuffers().bufferSource()
            && !IrisShaders.packInUse() && !IrisShaders.shadowPass();
    }

    private static VertexBuffer upload(CarMesh.Batch batch, int bytes) {
        var buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        try (var arena = new ByteBufferBuilder(bytes)) {
            var out = new BufferBuilder(arena,VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
            float[] v = batch.vertices(), normals = batch.normals();
            for (int i=0, n=0; i<v.length; i+=20, n+=3) {
                // The two light-map coordinates store face flags. Actual lighting changes per draw.
                int cabin = batch.saloonTints()!=null && batch.saloonTints()[i/5]!=0 ? 1 : 0;
                int mask = batch.paint()==null ? 0 : batch.paint().mask[i/20];
                for (int p=i; p<i+20; p+=5) {
                    out.addVertex(v[p],v[p+1],v[p+2],-1,v[p+3],v[p+4],OverlayTexture.NO_OVERLAY,
                        cabin | (mask<<16),normals[n],normals[n+1],normals[n+2]);
                }
            }
            buffer.bind();
            buffer.upload(out.buildOrThrow());
        } catch (RuntimeException | Error failure) {
            buffer.close();
            throw failure;
        } finally {
            VertexBuffer.unbind();
        }
        if (BUFFERS.isEmpty()) LogUtils.getLogger().info("CRT static car meshes active on {}",GL11.glGetString(GL11.GL_RENDERER));
        BUFFERS.put(batch,buffer);
        residentBytes += bytes;
        return buffer;
    }

    static boolean draw(CarMesh.Batch batch, PoseStack.Pose pose, RenderType surface, Vec3 eye,
                        int light, int cabinLight, int finish) {
        int layer = batch.layer();
        // Sorted windows, decals and state-dependent lamp geometry stay in their own passes.
        if (layer!=0 && layer!=3 && layer!=4 && layer!=5 && layer!=7 || batch.vertices().length<20*12) return false;
        var buffer = BUFFERS.get(batch);
        if (buffer==null) {
            int bytes = batch.vertices().length/5 * DefaultVertexFormat.NEW_ENTITY.getVertexSize();
            if (bytes > BUDGET-residentBytes) return false;
            buffer = upload(batch,bytes);
        }
        int rgb = E235Variant.lineColor(finish);
        var paint = batch.paint();
        surface.setupRenderState();
        try {
            shader.safeGetUniform("CarPose").set(pose.pose());
            shader.safeGetUniform("CarNormal").set(pose.normal());
            shader.safeGetUniform("CarLight").set((float)LightTexture.block(light),LightTexture.sky(light),
                LightTexture.block(cabinLight),LightTexture.sky(cabinLight));
            shader.safeGetUniform("CarEye").set((float)eye.x,(float)eye.y,(float)eye.z,(float)layer);
            shader.safeGetUniform("CarPaint").set(((rgb>>16)&255)/255f,((rgb>>8)&255)/255f,(rgb&255)/255f,
                finish==0 || paint==null ? 0f : (finish&E235Variant.RAPID)!=0 ? 2f : 1f);
            if (paint!=null) shader.safeGetUniform("CarWhite").set(paint.whiteU,paint.whiteV);
            buffer.bind();
            buffer.drawWithShader(RenderSystem.getModelViewMatrix(),RenderSystem.getProjectionMatrix(),shader);
        } finally {
            VertexBuffer.unbind();
            surface.clearRenderState();
        }
        return true;
    }
}
