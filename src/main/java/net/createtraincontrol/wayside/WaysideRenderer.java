package net.createtraincontrol.wayside;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.createrealtrain.client.VeilLighting;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = CreateTrainControl.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class WaysideRenderer implements BlockEntityRenderer<SignalPanel> {
    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Wayside.PANEL.get(), c -> new WaysideRenderer());
    }

    @Override
    public int getViewDistance() {
        return 192;
    }

    @Override
    public void render(SignalPanel panel, float tick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var facing = panel.getBlockState().getValue(Module.FACING);
        var kind = panel.kind();
        pose.pushPose();
        pose.translate(.5, .5, .5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        // Local coordinates in sixteenths, centred on the face, positive y downwards.
        pose.scale(-1/16f, -1/16f, 1/16f);
        int reflected = 0;
        if (kind.head()) {
            var mask = panel.lamps();
            for (int i = 0; i < mask.length(); i++) {
                float x = kind == Kind.SHUNT ? (i == 0 ? -2.15f : 2.15f) : 0;
                float y = kind == Kind.SHUNT ? (i == 2 ? -2.15f : 2.15f) : (2*i-mask.length()+1)*1.4f;
                int rgb = switch (mask.charAt(i)) {
                    case 'R' -> 0xff3020;
                    case 'Y' -> 0xffb415;
                    case 'G' -> 0x00fa97;
                    case 'W' -> 0xfff1cf;
                    default -> 0;
                };
                if (rgb != 0) reflected = rgb;
                lens(pose, buffers, x, y, rgb);
            }
            if (kind == Kind.SHUNT)
                lens(pose, buffers, 0, 6.2f, 0xfff1cf);
        } else if (kind == Kind.NAME) {
            var columns = panel.label().split(" +", 2);
            for (int i = 0; i < columns.length; i++) {
                String column = columns[i];
                int count = column.codePointCount(0, column.length());
                float pitch = Math.min(13f / Math.max(1, count), 4.4f / columns.length);
                int offset = 0;
                for (int row = 0; row < count; row++) {
                    int end = column.offsetByCodePoints(offset, 1);
                    text(pose, buffers, column.substring(offset,end), (columns.length-1-2*i)*1.22f,
                        (row-(count-1)*.5f)*pitch, pitch, pitch*.91f, 0xfff8f7e8, light);
                    offset = end;
                }
            }
        } else if (kind == Kind.ATS) {
            text(pose, buffers, "ATS-P", 0, -1.8f, 9.6f, 2.75f, 0xff101921, light);
            text(pose, buffers, "確認", 0, 1.55f, 8f, 2.65f, 0xff101921, light);
        } else if (kind == Kind.DEPARTURE || kind == Kind.HOME) {
            boolean home = kind == Kind.HOME;
            int mask = kind.routeMask(panel.route());
            for (int i = 0; i < (home ? 9 : 4); i++) {
                float x = !home && i == 3 ? 0 : (i%3-1) * 3.25f;
                float y = home ? (i/3-1) * 3.25f : (i/3-.5f)*3.25f;
                lens(pose, buffers, x, y, (mask & (1 << i)) == 0 ? 0 : 0xffc25a);
            }
            if (mask != 0) reflected = 0xffc25a;
        } else if (kind == Kind.MATRIX || kind == Kind.YARD) {
            boolean yard = kind == Kind.YARD;
            if (yard) text(pose, buffers, panel.identifier(), -2.72f, 2.05f, 4.85f, 1.85f, 0xffeeeede, light);
            String value = panel.route();
            matrix(pose, buffers, value, yard);
            if (!value.isEmpty()) reflected = 0xffb452;
        } else if (kind == Kind.ROUTE) {
            String value = panel.route();
            if (value.equals("←") || value.equals("↑") || value.equals("→")) {
                for (int i = -1; i <= 1; i++)
                    lens(pose, buffers, i * 3f, -1.55f, i == 0 || i < 0 && value.equals("←")
                        || i > 0 && value.equals("→") ? 0xffecc8 : 0);
                lens(pose, buffers, 0, 1.5f, 0xffecc8);
            } else if (!value.isEmpty()) {
                text(pose, buffers, value, 0, 0, 9.2f, 5.65f, 0xffffecc8, LightTexture.FULL_BRIGHT);
            }
        }
        pose.popPose();
        if (reflected != 0)
            VeilLighting.point(Vec3.atCenterOf(panel.getBlockPos()).relative(facing, .58), reflected, 1.7f, .38f);
    }

    // Nine rows per digit. The small yard display has one right-hand bank beside its painted code.
    private static final String[] DIGITS = {
        "011101000110001100011000110001100011000101110",
        "001000110010100001000010000100001000010011111",
        "011101000100001000010001000100010001000011111",
        "111100000100001000010111000001000010000111110",
        "000100011001010100101001011111000100001000010",
        "111111000010000100001111000001000010000111110",
        "011101000110000100001111010001100011000101110",
        "111110000100010000100010000100010000100001000",
        "011101000110001100010111010001100011000101110",
        "011101000110001100010111100001000011000101110",
    };

    private static void matrix(PoseStack pose, MultiBufferSource buffers, String value, boolean yard) {
        float center = yard ? 2.25f : 0;
        boolean numeric = value.length() <= (yard ? 1 : 2);
        for (int i = 0; numeric && i < value.length(); i++)
            numeric = value.charAt(i) >= '0' && value.charAt(i) <= '9';
        if (!numeric) {
            text(pose, buffers, value, center, 0, yard ? 4.45f : 9.5f, 6.2f, 0xffffcc72, LightTexture.FULL_BRIGHT);
            return;
        }
        var v = buffers.getBuffer(RenderType.debugQuads());
        var m = pose.last().pose();
        int places = yard ? 1 : 2;
        for (int n = 0; n < places; n++) {
            int index = n + value.length() - places;
            String bits = index < 0 ? null : DIGITS[value.charAt(index) - '0'];
            float offset = center + (n - (places - 1)*.5f)*5.33f;
            for (int i = 0; i < 45; i++) {
                float x = offset + (i%5 - 2)*.86f;
                float y = (i/5 - 4)*.79f;
                boolean on = bits != null && bits.charAt(i) == '1';
                float r = on ? .327f : .208f;
                int color = on ? 0xffffbf60 : 0xff262a2d;
                v.addVertex(m, x-r, y-r, -3.34f).setColor(color);
                v.addVertex(m, x-r, y+r, -3.34f).setColor(color);
                v.addVertex(m, x+r, y+r, -3.34f).setColor(color);
                v.addVertex(m, x+r, y-r, -3.34f).setColor(color);
            }
        }
    }

    private static void text(PoseStack pose, MultiBufferSource buffers, String text, float x, float y,
            float width, float height, int color, int light) {
        var font = Minecraft.getInstance().font;
        int size = font.width(text);
        if (size <= 0) return;
        pose.pushPose();
        pose.translate(x, y, -3.35);
        pose.scale(Math.min(width/size, height/7), height/8, .01f);
        font.drawInBatch(text, -size*.5f, -4f, color, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, light);
        pose.popPose();
    }

    private static void lens(PoseStack pose, MultiBufferSource buffers, float x, float y, int rgb) {
        if (rgb == 0) {
            disc(pose, buffers, x, y, .87f, 0xff101518, -3.34f);
            disc(pose, buffers, x-.21f, y-.36f, .14f, 0xff374148, -3.4f);
            return;
        }
        disc(pose, buffers, x, y, 1.26f, 0x40_000000 | rgb, -3.33f);
        disc(pose, buffers, x, y, .93f, 0xff_000000 | rgb, -3.36f);
        disc(pose, buffers, x, y, .61f, 0xff_000000 | rgb | 0x554433, -3.39f);
        disc(pose, buffers, x-.16f, y-.14f, .29f, 0xff_000000 | rgb | 0xbbaa99, -3.42f);
    }

    private static void disc(PoseStack pose, MultiBufferSource buffers, float x, float y, float r, int color, float z) {
        var v = buffers.getBuffer(RenderType.debugQuads());
        var m = pose.last().pose();
        // Three adjoining trapezoids form an octagonal lens with no overdraw at the seams.
        for (int i = -1; i <= 1; i++) {
            float top = y + (i < 0 ? -r : i == 0 ? -.42f*r : .42f*r);
            float bottom = y + (i > 0 ? r : i == 0 ? .42f*r : -.42f*r);
            float a = i < 0 ? .42f*r : r, b = i > 0 ? .42f*r : r;
            v.addVertex(m, x-a, top, z).setColor(color);
            v.addVertex(m, x-b, bottom, z).setColor(color);
            v.addVertex(m, x+b, bottom, z).setColor(color);
            v.addVertex(m, x+a, top, z).setColor(color);
        }
    }
}
