package net.createrealtrain.integration;

import java.awt.image.BufferedImage;
import net.createrealtrain.integration.DestinationNames.Name;
import net.createrealtrain.integration.DestinationNames.Route;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ShinkansenSignTest {
    private static final Name EMPTY = new Name("", "");
    private static final Route NORTH = new Route(EMPTY, new Name("仙台", ""), new Name("新函館北斗", ""));
    private static final Route WEST = new Route(EMPTY, new Name("品川", ""), new Name("新大阪", ""));

    @Test void allCarsShareOnlyIdenticalPages() {
        var ja = E5Instruments.outside("はやぶさ5号", NORTH, 1, 0);
        assertEquals("新函館北斗", ja.destination());
        assertEquals("指定席", ja.lower());
        assertEquals(ja, E5Instruments.outside("はやぶさ5号", NORTH, 2, 64));
        assertNotEquals(ja, E5Instruments.outside("はやぶさ5号", NORTH, 10, 64));
        var en = E5Instruments.outside("はやぶさ5号", NORTH, 10, 65);
        assertEquals("GranClass", en.lower());
        assertEquals("Shin-Hakodate-Hokuto", en.destination());
        assertTrue(ShinkansenSign.wrap(en.destination()) > 0);
        assertEquals("仙台", E5Instruments.outside("はやぶさ5号", NORTH, 1, 130).next());
        assertEquals("Sendai", E5Instruments.outside("はやぶさ5号", NORTH, 10, 195).next());
        assertEquals(ja, E5Instruments.outside("はやぶさ5号", NORTH, 1, 260));
        var custom = new Route(EMPTY, EMPTY, new Name("星見台", "Hoshimidai"));
        assertEquals("Hoshimidai", E5Instruments.outside("はやぶさ", custom, 1, 65).destination());
    }

    @Test void serviceInkAndBandAreOpaqueEvenWhenReusingABitmap() {
        var image = new BufferedImage(480, 128, BufferedImage.TYPE_INT_ARGB);
        var special = E5Instruments.outside("はやぶさ", new Route(EMPTY, EMPTY,
            new Name("回送", "OUT OF SERVICE")), 1, 0);
        assertEquals(ShinkansenSign.special("回送"), special);
        for (var sign : java.util.List.of(E5Instruments.outside("はやぶさ", NORTH, 1, 0),
                E5Instruments.outside("はやぶさ", NORTH, 1, 195), special)) {
            sign.paint(image);
            assertEquals(0xff0a1111, image.getRGB(0, 0));
            int fill = sign.band() == 0 ? 0xff0a1111 : sign.band();
            for (int y = 4; y < 62; y++) assertEquals(fill, image.getRGB(5, y));
            int count = 0;
            for (int y = 0; y < 128; y++) for (int x = 0; x < 480; x++) {
                int argb = image.getRGB(x, y);
                assertEquals(255, argb >>> 24);
                if (argb != fill && argb != 0xff0a1111) count++;
            }
            assertTrue(count > 500);
        }
    }

    @Test void n700sUsesCorrectServiceColorsAndClasses() {
        var n = E5Instruments.outside("のぞみ1号", WEST, 101, 0);
        assertEquals(0xffffca16, n.band());
        assertEquals(0xff101718, n.ink());
        assertEquals("自由席", n.lower());
        assertEquals("S Work", E5Instruments.outside("のぞみ", WEST, 107, 65).lower());
        assertEquals(0xffd32235, E5Instruments.outside("ひかり", WEST, 102, 0).band());
        assertEquals(0xff1666ac, E5Instruments.outside("こだま", WEST, 102, 0).band());
        assertEquals("Shinagawa", E5Instruments.outside("のぞみ", WEST, 112, 195).next());
    }
}
