package net.createtraincontrol.platformsign;

import static net.createtraincontrol.platformsign.PlatformSigns.*;
import java.util.Locale;
import net.createtraincontrol.client.ScrollFitScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

final class PlatformEditor extends ScrollFitScreen {
    private static final String[] LABELS = {"platform", "color", "route_ja", "route_en", "direction_ja", "direction_en"};
    private final BlockPos pos;
    private final long revision;
    private final String[] draft;
    private int left, top, col;
    private Button save;
    private Design design;

    private PlatformEditor(Display display) {
        super(Component.translatable("block.create_real_trains.platform_sign"));
        pos = display.getBlockPos();
        revision = display.revision;
        design = display.getBlockState().getValue(DESIGN);
        Face face = display.face;
        draft = new String[] {face.platform(), String.format(Locale.ROOT, "%06X", face.color()),
            face.routeJa(), face.routeEn(), face.directionJa(), face.directionEn()};
    }

    static void open(Display display) {
        Minecraft.getInstance().setScreen(new PlatformEditor(display));
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override protected int minHeight() { return 266; }

    @Override protected void layout() {
        col = Math.min(168, (width - 32) / 2);
        left = width / 2 - col;
        top = (height - 252) / 2;
        int right = left + 2 * col;
        addRenderableWidget(Button.builder(Component.literal("<"), b -> step(-1))
            .bounds(left + col + 3, top, 17, 16).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> step(1))
            .bounds(right - 20, top, 17, 16).build());
        for (int i = 0; i < LABELS.length; i++) {
            int id = i;
            EditBox box = new EditBox(font, left + col * (i % 2) + 4, top + 116 + (i / 2) * 38, col - 8, 18, label(LABELS[i]));
            box.setMaxLength(switch (i) {case 0 -> 5; case 1 -> 7; case 2, 3 -> 48; default -> 80;});
            box.setValue(draft[i]);
            box.setResponder(s -> {
                draft[id] = s;
                save.active = face().valid();
            });
            addRenderableWidget(box);
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
            .bounds(left + 3, top + 225, col - 6, 20).build());
        save = addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> {
            PacketDistributor.sendToServer(new Edit(pos, revision, design, face()));
            onClose();
        }).bounds(left + col + 3, top + 225, col - 6, 20).build());
        save.active = face().valid();
    }

    private void step(int direction) {
        Design[] designs = Design.values();
        design = designs[Math.floorMod(design.ordinal() + direction, designs.length)];
    }

    private Face face() {
        String hex = draft[1].startsWith("#") ? draft[1].substring(1) : draft[1];
        int color = hex.matches("[0-9a-fA-F]{6}") ? Integer.parseInt(hex, 16) : -1;
        return new Face(draft[0].strip(), color, draft[2].strip(), draft[3].strip(), draft[4].strip(), draft[5].strip());
    }

    @Override protected void renderPanel(GuiGraphics g, int x, int y, float tick) {
        int x0 = left - 6, x1 = left + col * 2 + 6, y0 = top - 4, y1 = top + 252;
        g.fill(x0 + 2, y0 + 3, x1 + 3, y1 + 3, 0x790e0b06);
        g.fill(x0, y0, x1, y1, 0xff625b50);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, 0xfffff7df);
        g.fill(x0 + 3, y0 + 3, x1 - 3, y1 - 3, 0xfff3e9d2);
        for (int i = x0 + 4; i < x1 - 3; i += 8)
            g.fill(i, y0 + 3, i + 1, y1 - 3, (i - x0 - 4) % 32 == 0 ? 0x297f725a : 0x107f725a);
        for (int j = y0 + 4; j < y1 - 3; j += 8)
            g.fill(x0 + 3, j, x1 - 3, j + 1, (j - y0 - 4) % 32 == 0 ? 0x297f725a : 0x107f725a);
        Face value = face();
        int color = value.color() < 0 ? 0xffaa332e : value.color() | 0xff000000;
        g.drawString(font, title, left + 4, top + 4, 0xff392d21, false);
        int center = left + col + col / 2;
        Component name = design.nameLabel();
        g.drawString(font, name, center - font.width(name) / 2, top + 4, 0xff392d21, false);
        g.fill(left + col - 18, top + 5, left + col - 3, top + 11, color);
        boolean en = minecraft.level != null && (minecraft.level.getGameTime() / 80 & 1) != 0;
        boolean silver = design == Design.TOKAI || design == Design.OKAYAMA;
        g.pose().pushPose();
        g.pose().translate(left + col, top + 59, 0);
        float size = (col - 6) / 230f;
        g.pose().scale(size, size * (design.slim ? 82 / 110f : 1), 1);
        g.fill(-230, -60, 230, 60, silver ? 0xff938f88 : 0xff414241);
        g.fill(-223, -55, 223, 55, silver ? PlatformArtwork.PAPER : 0xff10151b);
        new Preview(g).draw(design, value, en, false);
        g.pose().popPose();
        for (int i = 0; i < LABELS.length; i++)
            g.drawString(font, label(LABELS[i]), left + col * (i % 2) + 4, top + 104 + (i / 2) * 38,
                i == 1 && value.color() < 0 ? 0xff982b1e : 0xff403528, false);
    }

    private final class Preview implements PlatformArtwork {
        private final GuiGraphics g;

        private Preview(GuiGraphics graphics) { g = graphics; }

        @Override public void box(int l, int t, int r, int b, int color) {
            g.fill(l, t, r, b, color);
        }

        @Override public void text(String value, int x, int y, int maxWidth, int h, int color, int align) {
            if (value.isBlank()) return;
            int w = Math.max(1, font.width(value));
            float sy = h / 8f, sx = Math.min(sy, (float) maxWidth / w);
            g.pose().pushPose();
            g.pose().translate(x + maxWidth / 2f + align * (maxWidth - w * sx) / 2f, y, 1);
            g.pose().scale(sx, sy, 1);
            g.drawString(font, value, -w / 2, -4, color, false);
            g.pose().popPose();
        }
    }
}
