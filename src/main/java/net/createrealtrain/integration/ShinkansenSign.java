package net.createrealtrain.integration;

import com.mojang.blaze3d.vertex.PoseStack;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.image.BufferedImage;
import java.text.AttributedString;
import java.util.LinkedHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;

/** One opaque mipmapped face for the whole side indicator. Only visible content keys the cache. */
record ShinkansenSign(String name, String destination, String lower, String next, int band, int ink) {
    private static final int W = 240, H = 64, LIMIT = 24;
    private static final int BLACK = 0x0a1111, WHITE = 0xf2f4ef, AMBER = 0xffca46;
    private static final LinkedHashMap<ShinkansenSign, TrainVision.Panel> PANELS =
        new LinkedHashMap<>(LIMIT, .75f, true);
    private static BufferedImage scratch;

    private static final class Faces {
        static final Font MAIN = TrainVision.bundledFont();
        static final Font FALLBACK = new Font(Font.DIALOG, Font.BOLD, 64);
    }

    static ShinkansenSign special(String destination) {
        return new ShinkansenSign("", destination, "", "", 0, 0);
    }

    static void clear() {
        if (!PANELS.isEmpty()) {
            var textures = Minecraft.getInstance().getTextureManager();
            PANELS.values().forEach(panel -> textures.release(panel.id()));
            PANELS.clear();
        }
        scratch = null;
    }

    void render(PoseStack pose, MultiBufferSource out, float width, float height) {
        var panel = PANELS.get(this);
        if (panel == null) {
            panel = PANELS.size() == LIMIT ? PANELS.pollFirstEntry().getValue()
                : TrainVision.Panel.create("shinkansen_sign_" + PANELS.size(), W, H);
            if (scratch == null) scratch = new BufferedImage(W * 2, H * 2, BufferedImage.TYPE_INT_ARGB);
            paint(scratch);
            TrainVision.upload(scratch, panel.texture());
            PANELS.put(this, panel);
        }
        TrainVision.quad(pose, out, panel, 0, 0, width, height, 0, 0, 1, 1, 0);
    }

    void paint(BufferedImage image) {
        var g = TrainVision.graphics(image);
        try {
            g.setColor(new Color(BLACK));
            g.fillRect(0, 0, W, H);
            if (band == 0) {
                text(g, destination, 5, 5, 230, 54, WHITE);
                return;
            }
            // Paint over the backing in the image, never submit two coplanar quads.
            g.setColor(new Color(band));
            g.fillRect(2, 2, 97, 29);
            text(g, name, 5, 5, 91, 23, ink);
            if (!next.isBlank()) {
                text(g, destination, 103, 3, 134, 26, WHITE);
                text(g, lower, 4, 36, 46, 23, AMBER);
                text(g, next, 54, 35, 182, 25, WHITE);
            } else {
                text(g, lower, 4, 36, 93, 23, WHITE);
                int cut = wrap(destination);
                if (cut < 0) {
                    text(g, destination, 103, 6, 134, 52, WHITE);
                } else {
                    text(g, destination.substring(0, cut).strip(), 103, 5, 134, 25, WHITE);
                    text(g, destination.substring(cut).strip(), 103, 34, 134, 25, WHITE);
                }
            }
        } finally {
            g.dispose();
        }
    }

    // Keep a hyphen with the preceding syllables. Do not split a Japanese station name.
    static int wrap(String s) {
        if (s.length() < 11) return -1;
        int cut = -1;
        for (int i = 3; i <= s.length() - 3; i++) {
            char c = s.charAt(i - 1);
            if ((c == ' ' || c == '-') && (cut < 0 || Math.abs(2*i - s.length()) < Math.abs(2*cut - s.length())))
                cut = i;
        }
        return cut;
    }

    private static void text(Graphics2D g, String s, int x, int y, int w, int h, int color) {
        if (s.isBlank()) return;
        var run = new AttributedString(s);
        run.addAttribute(TextAttribute.FONT, Faces.MAIN);
        for (int i = 0; i < s.length();) {
            int cp = s.codePointAt(i), end = i + Character.charCount(cp);
            if (!Faces.MAIN.canDisplay(cp)) run.addAttribute(TextAttribute.FONT, Faces.FALLBACK, i, end);
            i = end;
        }
        var layout = new TextLayout(run.getIterator(), g.getFontRenderContext());
        var b = layout.getBounds();
        if (b.isEmpty()) return;
        double sx = Math.min(w / b.getWidth(), h / b.getHeight());
        double sy = Math.min(h / b.getHeight(), sx * 1.65);
        var saved = g.getTransform();
        g.translate(x + w * .5 - b.getCenterX() * sx, y + h * .5 - b.getCenterY() * sy);
        g.scale(sx, sy);
        g.setColor(new Color(color));
        layout.draw(g, 0, 0);
        g.setTransform(saved);
    }
}
