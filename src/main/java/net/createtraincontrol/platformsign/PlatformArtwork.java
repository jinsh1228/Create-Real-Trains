package net.createtraincontrol.platformsign;

import net.createtraincontrol.platformsign.PlatformSigns.Design;
import net.createtraincontrol.platformsign.PlatformSigns.Face;

/** Shared face artwork. Coordinates are measured across the 446 x 110 insert, before housing scale. */
interface PlatformArtwork {
    int PAPER = 0xfff5f7f5, INK = 0xff131619, WHITE = 0xffffffff, SUB = 0xffc1d5e1;
    int LEFT = -1, CENTER = 0, RIGHT = 1;

    void box(int l, int t, int r, int b, int color);
    void text(String value, int x, int y, int w, int h, int color, int align);

    default void pair(String ja, String en, boolean english, int left, int right, int top, int height,
                      int primary, int secondary, int align) {
        if (ja.isBlank() || en.isBlank() || ja.equals(en)) {
            text(ja.isBlank() ? en : ja, left, top + height / 2, right - left, height * 2 / 3, primary, align);
            return;
        }
        text(english ? en : ja, left, top + height * 3 / 10, right - left, height * 52 / 100, primary, align);
        text(english ? ja : en, left, top + height * 4 / 5, right - left, height * 28 / 100, secondary, align);
    }

    private static int contrast(int color) {
        int luminance = (color >> 16 & 255) * 299 + (color >> 8 & 255) * 587 + (color & 255) * 114;
        return luminance >= 185000 ? INK : WHITE;
    }

    default void draw(Design design, Face f, boolean en, boolean rear) {
        int rgb = 0xff000000 | f.color();
        switch (design) {
            case CLASSIC -> {
                box(-127, -54, -112, 55, rgb);
                box(-101, -2, 213, -1, 0xff667987);
                text(f.platform(), -215, 1, 81, 80, WHITE, CENTER);
                pair(f.routeJa(), f.routeEn(), en, -99, 211, -51, 49, WHITE, SUB, CENTER);
                pair(f.directionJa(), f.directionEn(), en, -99, 211, 3, 49, WHITE, SUB, CENTER);
            }
            case NIPPORI -> {
                box(-223, -55, 223, 55, rgb);
                int ink = contrast(rgb);
                text(f.platform(), -215, 0, 95, 88, ink, CENTER);
                pair(f.routeJa(), f.routeEn(), en, -103, 213, -53, 57, ink, ink, LEFT);
                pair(f.directionJa(), f.directionEn(), en, -103, 213, 6, 45, ink, ink, LEFT);
            }
            case TOKYO -> {
                box(-14, -45, 14, 55, rgb);
                text(f.platform(), 145, 0, 71, 78, WHITE, RIGHT);
                pair(f.directionJa(), f.directionEn(), en, -213, -24, -45, 51, WHITE, WHITE, RIGHT);
                pair(f.routeJa(), f.routeEn(), en, 24, 139, -45, 59, WHITE, WHITE, LEFT);
            }
            case TOKAI -> {
                box(-223, -55, 223, 55, PAPER);
                // Chamfered number plaque and the narrow metal rail under the white insert.
                box(-208, -38, -144, -36, INK);
                box(-208, 36, -144, 38, INK);
                box(-210, -36, -208, 36, INK);
                box(-144, -36, -142, 36, INK);
                box(-124, -15, 209, -12, rgb);
                text(f.platform(), -204, 1, 56, 59, INK, CENTER);
                pair(f.routeJa(), f.routeEn(), en, -124, 209, -53, 35, INK, INK, CENTER);
                pair(f.directionJa(), f.directionEn(), en, -124, 209, -10, 61, INK, INK, CENTER);
            }
            case OKAYAMA -> {
                box(-223, -55, 223, 55, PAPER);
                // The two edge numbers must stay over the same tracks when viewed from the back.
                int split = f.platform().indexOf('/');
                boolean island = split > 0 && split < f.platform().length() - 1;
                String first = island ? f.platform().substring(0, split) : f.platform();
                String second = island ? f.platform().substring(split + 1) : "";
                marker(rear && island ? second : first, -187, rgb, true);
                if (island) marker(rear ? first : second, 187, rgb, false);
                int end = island ? 143 : 211;
                pair(f.routeJa(), f.routeEn(), en, -145, end, -51, 49, INK, INK, LEFT);
                pair(f.directionJa(), f.directionEn(), en, -145, end, 0, 51, INK, INK, LEFT);
            }
            case HARUDA -> {
                box(-223, -26, 223, 55, PAPER);
                box(-215, -17, -146, 46, INK);
                box(-135, -17, -123, 14, rgb);
                text("のりば案内", -105, -40, 93, 19, WHITE, RIGHT);
                text("Track Information", -3, -39, 115, 13, WHITE, LEFT);
                text(f.platform(), -212, 15, 63, 51, WHITE, CENTER);
                pair(f.routeJa(), f.routeEn(), en, -113, 212, -21, 35, INK, INK, LEFT);
                pair(f.directionJa(), f.directionEn(), en, -135, 212, 15, 37, INK, INK, LEFT);
            }
        }
    }

    private void marker(String no, int x, int rgb, boolean left) {
        int bar = left ? x - 29 : x + 21;
        box(bar, -44, bar + 8, 44, rgb);
        int start = left ? x - 14 : x - 28;
        text(no, start, -12, 43, 60, INK, CENTER);
        text("のりば", start, 27, 43, 13, INK, CENTER);
        text("Track No.", start, 41, 43, 10, INK, CENTER);
    }
}
