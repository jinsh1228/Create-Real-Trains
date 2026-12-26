package net.createtraincontrol.platformsign;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = CreateTrainControl.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class PlatformRenderer implements BlockEntityRenderer<PlatformSigns.Display> {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
    private static final int FULL = LightTexture.FULL_BRIGHT;

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(PlatformSigns.TYPE.get(), ctx -> new PlatformRenderer());
    }

    @Override public int getViewDistance() { return 112; }
    @Override public AABB getRenderBoundingBox(PlatformSigns.Display sign) {
        return new AABB(sign.getBlockPos()).inflate(1, 0, 1);
    }

    @Override public void render(PlatformSigns.Display sign, float tick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var level = sign.getLevel();
        if (level == null) return;
        var axis = sign.getBlockState().getValue(PlatformSigns.FACING);
        var eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(sign.getBlockPos().getCenter());
        boolean rear = eye.x * axis.getStepX() + eye.z * axis.getStepZ() < 0;
        if (rear) axis = axis.getOpposite();
        var design = sign.getBlockState().getValue(PlatformSigns.DESIGN);
        var f = sign.face;
        boolean en = (level.getGameTime() / 80 & 1) != 0;
        pose.pushPose();
        pose.translate(.5, design.slim ? .5 : 7 / 16d, .5);
        pose.mulPose(Axis.YP.rotationDegrees(-axis.toYRot()));
        pose.translate(0, 0, (design.slim ? 1.54 : 2.04) / 16d);
        pose.scale(1 / 160f, -1 / 160f, 1 / 160f);
        // The printed sticker is lit by the world. Only the insert is backlit.
        int y = design.slim ? -45 : -62;
        rect(pose, buffers, 64, y - 4, 172, y + 4, 0xffe0f4dc, light);
        line(pose, buffers, "環境にやさしい LED を使用しています", 64, y, 108, 6,
            0xff145c3e, light, PlatformArtwork.CENTER);
        if (design.slim) pose.scale(1, 82 / 110f, 1);
        new Insert(pose, buffers).draw(design, f, en, rear);
        pose.popPose();
    }

    private record Insert(PoseStack pose, MultiBufferSource buffers) implements PlatformArtwork {
        @Override public void box(int l, int t, int r, int b, int color) {
            rect(pose, buffers, l, t, r, b, color, FULL);
        }

        @Override public void text(String value, int x, int y, int w, int h, int color, int align) {
            line(pose, buffers, value, x, y, w, h, color, FULL, align);
        }
    }

    private static void line(PoseStack pose, MultiBufferSource buffers, String text, int x, int y, int w, int h, int color, int light, int align) {
        if (text.isBlank()) return;
        Font font = Minecraft.getInstance().font;
        int width = Math.max(font.width(text), 1);
        float sy = h / 8f, sx = Math.min(sy, (float) w / width);
        pose.pushPose();
        pose.translate(x + w / 2f + align * (w - width * sx) / 2f, y, .45);
        pose.scale(sx, sy, 1);
        font.drawInBatch(text, -width / 2f, -4, color, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, light);
        pose.popPose();
    }

    private static void rect(PoseStack pose, MultiBufferSource buffers, int x, int y, int x1, int y1, int color, int light) {
        var v = buffers.getBuffer(RenderType.text(WHITE));
        var m = pose.last().pose();
        v.addVertex(m, x, y, 0).setColor(color).setUv(0, 0).setLight(light);
        v.addVertex(m, x, y1, 0).setColor(color).setUv(0, 1).setLight(light);
        v.addVertex(m, x1, y1, 0).setColor(color).setUv(1, 1).setLight(light);
        v.addVertex(m, x1, y, 0).setColor(color).setUv(1, 0).setLight(light);
    }
}
