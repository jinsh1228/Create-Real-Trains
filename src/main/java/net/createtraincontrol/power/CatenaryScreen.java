package net.createtraincontrol.power;

import static net.createtraincontrol.power.CatenarySettings.*;

import net.createtraincontrol.client.ScrollFitScreen;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** A live side elevation at one block per metre. Only Done writes a setting to the stack. */
final class CatenaryScreen extends ScrollFitScreen {
    private static final int HEIGHT = 228;
    private static final int PAPER = 0xfffaf2dd, INK = 0xff3b342d, MUTED = 0xff635846;
    private static final int GREEN = 0xff1d644d, COPPER = 0xffa34721, DIM = 0xffa9a090;
    private final Open initial;
    private final Component item;
    private boolean automatic, reset;
    private int spacing;
    private int left, top, content;
    private SpacingSlider slider;
    private Button toggle, minus, plus;

    private CatenaryScreen(Open initial) {
        super(text("settings"));
        this.initial = initial;
        item = Component.translatable(initial.shinkansen() ? "item.create_real_trains.shinkansen_catenary"
            : initial.manual() ? "item.create_real_trains.high_capacity_wire_spool"
            : "item.create_real_trains.electrified_track");
        automatic = initial.allowed() && !initial.manual() && initial.automatic();
        spacing = Math.clamp(initial.spacing(), MIN, MAX);
    }

    static void open(Open initial) {
        Minecraft.getInstance().setScreen(new CatenaryScreen(initial));
    }

    @Override protected int minHeight() { return HEIGHT + 8; }
    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void layout() {
        content = Math.min(304, width - 34);
        left = (width - content) / 2;
        top = (height - HEIGHT) / 2;
        if (!initial.manual()) {
            toggle = key(left + content - 72, 133, 72, CommonComponents.optionStatus(automatic), b -> {
                automatic = !automatic;
                reset = false;
                refresh();
            }, false);
            toggle.active = initial.allowed();
        }
        slider = addRenderableWidget(new SpacingSlider());
        minus = key(left, 158, 23, Component.literal("−"), b -> change(spacing - 1), false);
        plus = key(left + content - 23, 158, 23, Component.literal("+"), b -> change(spacing + 1), false);
        int button = (content - 10) / 3;
        key(left, 197, button, text("defaults"), b -> {
            automatic = initial.allowed() && !initial.manual();
            spacing = Math.clamp(initial.serverDefault(), MIN, MAX);
            reset = true;
            refresh();
        }, false);
        key(left + button + 5, 197, button, CommonComponents.GUI_CANCEL, b -> onClose(), false);
        key(left + 2 * button + 10, 197, content - 2 * button - 10, CommonComponents.GUI_DONE, b -> {
            PacketDistributor.sendToServer(new Save(initial.id(), automatic, spacing, reset));
            onClose();
        }, true);
        refresh();
    }

    private void change(int next) {
        spacing = Math.clamp(next, MIN, MAX);
        reset = false;
        refresh();
    }

    private void refresh() {
        if (toggle != null) {
            toggle.setMessage(CommonComponents.optionStatus(automatic));
        }
        slider.sync();
        minus.active = spacing > MIN;
        plus.active = spacing < MAX;
    }

    private Button key(int x, int y, int w, Component label, Button.OnPress action, boolean primary) {
        return addRenderableWidget(new PanelButton(x, top + y, w, label, action, primary));
    }

    /** Retain the native click, focus, keyboard and narration behaviour. */
    private final class PanelButton extends Button {
        private final boolean primary;

        PanelButton(int x, int y, int width, Component message, Button.OnPress action, boolean primary) {
            super(x, y, width, 20, message, action, DEFAULT_NARRATION);
            this.primary = primary;
        }

        private long pressedUntil;

        @Override
        public void onPress() {
            pressedUntil = Util.getMillis() + 100;
            super.onPress();
        }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY(), end = x + getWidth();
            boolean hot = active && isHoveredOrFocused();
            boolean accent = primary || this == toggle && automatic;
            boolean down = Util.getMillis() < pressedUntil;
            int face = !active ? 0xffb8ad98 : accent ? 0xff486e51 : 0xff6b6054;
            int light = !active ? 0xffd4c9b1 : accent ? 0xff8dac79 : 0xffa49580;
            int dark = !active ? 0xff9e917f : accent ? 0xff294532 : 0xff443b35;
            int rim = hot ? 0xffa24d20 : 0xff372c23;
            g.fill(x + 1, y, end - 1, y + 20, rim);
            g.fill(x, y + 1, end, y + 19, rim);
            g.fill(x + 1, y + 1, end - 1, y + 19, down ? light : dark);
            g.fill(x + 1, y + 1, end - 2, y + 17, down ? dark : hot ? 0xffffe8ae : light);
            int shift = down ? 1 : 0;
            g.fill(x + 2, y + 2 + shift, end - 2, y + 17 + shift, hot ? face + 0x101010 : face);
            int start = x + 3;
            if (this == toggle) {
                int row = y + 6 + shift;
                g.fill(x + 6, row, x + 13, row + 7, 0xff332f25);
                g.fill(x + 7, row + 1, x + 12, row + 6, automatic ? 0xffc6e384 : 0xff796b5b);
                g.fill(x + 7, row + 1, x + 11, row + 2, automatic ? 0xfff1ffbc : 0xffa39680);
                start += 11;
            }
            fit(g, getMessage(), start, end - 3, y + 5 + shift, active ? 0xfffff7e6 : MUTED, true);
        }
    }

    private final class SpacingSlider extends AbstractSliderButton {
        SpacingSlider() {
            super(left + 28, top + 155, content - 56, 27, Component.empty(), 0);
        }

        void sync() {
            value = (spacing - MIN) / (double) (MAX - MIN);
            updateMessage();
        }

        @Override protected void updateMessage() { setMessage(text("spacing", spacing)); }
        @Override protected void applyValue() { change(MIN + (int) Math.round(value * (MAX - MIN))); }

        @Override
        @SuppressWarnings("deprecation")
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = getX() + 4, y = getY() + 17, w = getWidth() - 8;
            int handle = x + (int) Math.round(w * value);
            boolean focused = isHoveredOrFocused();
            fit(g, getMessage(), x, x + w, getY() + 2, focused ? GREEN : INK, true);
            g.fill(x, y, x + w, y + 4, 0xfffffdf1);
            g.fill(x, y, x + w, y + 3, 0xff4d4138);
            g.fill(x, y + 1, x + w, y + 3, 0xff958978);
            if (handle > x) g.fill(x, y + 1, handle, y + 3, GREEN);
            g.drawManaged(() -> {
                for (int i = 0; i <= MAX - MIN; i++) {
                    int at = x + (int) Math.round(i * (double) w / (MAX - MIN));
                    boolean major = i % 8 == 0 || i == MAX - MIN;
                    g.fill(at, y + 4, at + 1, y + (major ? 8 : 6), major ? MUTED : DIM);
                }
            });
            g.fill(handle - 4, y - 3, handle + 4, y + 7, INK);
            g.fill(handle - 3, y - 2, handle + 3, y + 6, focused ? 0xffc37234 : 0xff986038);
            g.fill(handle - 3, y - 2, handle + 3, y - 1, 0xffffd68f);
            g.fill(handle - 3, y - 1, handle - 2, y + 5, 0xffe89c5e);
            g.fill(handle - 1, y, handle + 1, y + 4, 0xff52331f);
        }
    }

    private void fit(GuiGraphics g, Component message, int x, int end, int y, int color, boolean centered) {
        int length = font.width(message);
        if (end <= x || length == 0) return;
        float scale = Math.min(1, (end - x) / (float) length);
        int pad = Math.max(0, end - x - Math.round(length * scale));
        g.pose().pushPose();
        g.pose().translate(x + (centered ? pad / 2 : pad), y + (int) (4 * (1 - scale)), 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, message, 0, 0, color, false);
        g.pose().popPose();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void renderPanel(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int right = left + content, bottom = top + HEIGHT;
        // A stack of folded survey sheets, a brass index tab and a ruled drawing.
        int x = left - 9, r = right + 9;
        g.fill(x - 2, top + 6, r + 5, bottom + 5, 0x52211c13);
        g.fill(x - 3, top + 4, r + 3, bottom + 3, 0xff695641);
        g.fill(x - 2, top + 5, r + 2, bottom + 2, 0xffbaa37d);
        g.fill(x - 4, top + 9, x + 3, bottom - 6, 0xff977d5e);
        g.fill(x - 3, top + 10, x + 1, bottom - 7, 0xffe3d5b6);
        g.fill(r - 2, top + 15, r + 6, top + 48, 0xff8f5f32);
        g.fill(r, top + 16, r + 5, top + 46, 0xffd79c44);
        g.fill(r, top + 16, r + 4, top + 18, 0xffffdb87);
        g.fill(x + 1, top, r - 1, bottom, 0xff604d37);
        g.fill(x, top + 1, r, bottom - 1, 0xff604d37);
        g.fill(x + 1, top + 1, r - 1, bottom - 1, 0xffdfcfaa);
        g.fill(x + 1, top + 1, r - 2, bottom - 2, 0xfffff8e6);
        g.fill(x + 2, top + 2, r - 2, bottom - 2, 0xfff2e8ce);
        g.fill(x + 4, top + 3, x + 5, bottom - 3, 0xffe7dbbd);
        g.fill(r - 5, top + 3, r - 4, bottom - 3, 0xffe7dbbd);
        g.drawManaged(() -> pencil(g, left, top + 7));
        g.fill(left - 2, top + 23, right + 2, top + 129, 0xffa39680);
        g.fill(left - 1, top + 24, right + 1, top + 128, 0xfffdf6e3);
        g.fill(left, top + 25, right, top + 127, PAPER);
        if (initial.manual() || initial.allowed()) {
            g.fill(left, top + 188, right, top + 189, 0xffa5977a);
            g.fill(left, top + 189, right, top + 190, 0xfffffaea);
        }
        g.pose().pushPose();
        g.pose().translate(left, top + 25, 0);
        g.pose().scale(.5f, .5f, 1);
        drawElevation(g, content * 2);
        g.pose().popPose();
    }

    private static void pencil(GuiGraphics g, int x, int y) {
        for (int i = 1; i <= 9; i++) {
            int row = y + 10 - i;
            g.fill(x + i, row, x + i + 4, row + 4, INK);
            g.fill(x + i + 1, row + 1, x + i + 3, row + 3,
                i < 3 ? 0xffe5c38a : i == 8 ? 0xffc7c3ad : i == 9 ? 0xffbf6746 : 0xffd49442);
        }
        g.fill(x, y + 12, x + 2, y + 13, INK);
        g.fill(x + 6, y + 12, x + 14, y + 13, DIM);
    }

    // Half-pixel drafting grid. The long spans zoom out, keeping the two dimensioned masts in view.
    @SuppressWarnings("deprecation")
    private void drawElevation(GuiGraphics g, int w) {
        int rail = 182;
        int span = Math.max(1, Math.min(15 * spacing, w - 142));
        double metre = span / (double) spacing;
        int a = (w - span) / 2, b = a + span;
        int contact = rail - (int) Math.round(6 * metre);
        int messenger = rail - (int) Math.round(7.19 * metre);
        int crown = rail - (int) Math.round(8.45 * metre);
        boolean live = initial.manual() || automatic;
        int silver = live ? 0xff4c4740 : DIM;
        int brass = live ? COPPER : 0xffb8a289;
        int measure = live ? GREEN : MUTED;
        // Batch the lattice and wire runs rather than submitting a draw call for every short stroke.
        g.drawManaged(() -> {
            double grid = Math.max(4, metre);
            for (int i = (int) (-a / grid); a + i * grid < w; i++) {
                int x = (int) Math.round(a + i * grid);
                boolean major = i % 5 == 0;
                g.fill(x, 0, x + 1, 204, major ? 0xffdccfb9 : 0xffeee5d1);
                if (major) {
                    g.fill(x, 0, x + 1, 6, DIM);
                    g.fill(x, 198, x + 1, 204, DIM);
                }
            }
            for (int i = (int) (-rail / grid); rail + i * grid < 204; i++) {
                int y = (int) Math.round(rail + i * grid);
                boolean major = i % 5 == 0;
                g.fill(0, y, w, y + 1, major ? 0xffdccfb9 : 0xffeee5d1);
                if (major) {
                    g.fill(0, y, 6, y + 1, DIM);
                    g.fill(w - 6, y, w, y + 1, DIM);
                }
            }
            int sleeper = Math.max(4, (int) Math.round(.63 * metre));
            g.fill(0, rail + 5, w, rail + 10, 0xffc6b89b);
            for (int x = 1; x < w - sleeper; x += sleeper) {
                g.fill(x, rail + 3, x + sleeper / 2, rail + 6, 0xff83735d);
            }
            g.fill(0, rail, w, rail + 3, 0xff49433a);
            g.fill(0, rail, w, rail + 1, 0xffc5d0d4);
            int sag = (int) Math.round(metre * Math.min(.46, .46 * spacing * spacing / 576d));
            int intervals = Math.max(2, (int) Math.round(spacing / 4d));
            for (int start = a - (a / span + 1) * span; start < w; start += span) {
                int low = Math.max(0, start), high = Math.min(w, start + span);
                for (int drop = 1; drop < intervals; drop++) {
                    double t = drop / (double) intervals;
                    int x = start + (int) Math.round(span * t);
                    if (x > low && x < high) {
                        g.fill(x, messenger + (int) Math.round(4 * sag * t * (1 - t)), x + 1, contact, silver);
                    }
                }
                int run = low, previous = -1;
                for (int x = low; x < high; x++) {
                    double t = (x - start) / (double) span;
                    int y = messenger + (int) Math.round(4 * sag * t * (1 - t));
                    if (x > run && previous != y) {
                        g.fill(run, previous, x, previous + 2, brass);
                        run = x;
                    }
                    previous = y;
                }
                if (run < high) g.fill(run, previous, high, previous + 2, brass);
                if (start >= 18 && start <= w - 18) mast(g, start, crown, messenger, contact, rail, silver);
            }
            g.fill(0, contact, w, contact + 2, brass);
            for (int end = a; end <= b; end += span) {
                g.fill(end, 12, end + 1, crown - 4, 0xff8e9978);
                g.fill(end, 15, end + 1, 30, measure);
                for (int i = 0; i < 6; i++) {
                    int x = end == a ? a + i : b - i;
                    g.fill(x, 22 - i / 2, x + 1, 23 + i / 2, measure);
                }
            }
            g.fill(a, 22, b + 1, 23, measure);
            g.fill(17, contact, 18, rail, 0xff998564);
            g.fill(12, contact, 23, contact + 1, silver);
            g.fill(12, rail - 1, 23, rail, silver);
        });
        int half = font.width(spacing + " m") + 7;
        g.fill(w / 2 - half, 10, w / 2 + half, 35, PAPER);
        g.fill(1, (contact + rail) / 2 - 10, 35, (contact + rail) / 2 + 10, PAPER);
        g.pose().pushPose();
        g.pose().scale(2, 2, 1);
        g.drawString(font, spacing + " m", (w / 2 - half + 7) / 2, 7, measure, false);
        g.pose().scale(.8f, .8f, 1);
        g.drawString(font, "6 m", 3, (contact + rail) * .3125f - 4, MUTED, false);
        g.pose().popPose();
    }

    private static void mast(GuiGraphics g, int x, int top, int messenger, int contact, int rail, int metal) {
        int foot = rail - 5;
        g.fill(x - 8, foot, x + 9, rail + 1, 0xffad9d86);
        g.fill(x - 6, foot - 2, x + 7, foot, metal);
        g.fill(x - 4, top, x - 2, foot, metal);
        g.fill(x + 3, top, x + 5, foot, metal);
        for (int y = top; y < foot - 6; y += 7) {
            for (int i = 0; i <= 6; i++) {
                int dx = (y - top) % 14 == 0 ? -3 + i : 3 - i;
                g.fill(x + dx, y + i, x + dx + 1, y + i + 1, metal);
            }
        }
        g.fill(x - 6, top, x + 7, top + 2, metal);
        g.fill(x - 5, messenger - 6, x + 16, messenger - 4, metal);
        for (int i = 0; i < 10; i++) g.fill(x + 4 + i, messenger + 5 - i, x + 6 + i, messenger + 6 - i, metal);
        g.fill(x + 10, messenger - 5, x + 12, messenger + 1, metal);
        g.fill(x + 4, contact - 5, x + 15, contact - 4, metal);
        g.fill(x + 13, contact - 4, x + 15, contact, metal);
        for (int i = 0; i < 3; i++) {
            g.fill(x + 8, messenger - 5 + i * 2, x + 14, messenger - 4 + i * 2, 0xff6b665b);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.drawString(font, title, left + 18, top + 10, INK, false);
        fit(g, item, left + font.width(title) + 26, left + content, top + 10, MUTED, false);
        g.drawString(font, text(initial.manual() ? "manual" : "automatic"), left, top + 139, INK, false);
        if (!initial.manual() && !initial.allowed()) {
            fit(g, text("locked"), left, left + content, top + 184, 0xff853d19, true);
        }
    }
}
