package net.createtraincontrol.displayboard.client;

import java.io.IOException;
import java.net.URI;
import java.util.Arrays;
import java.util.List;

import net.createtraincontrol.displayboard.BoardMedia;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AdClipTest {
    private byte[] demo() throws IOException {
        try (var input = getClass().getResourceAsStream("/assets/create_real_trains/media/demo.avi")) {
            assertNotNull(input);
            return input.readAllBytes();
        }
    }

    @Test
    void advancesOnWorldTicksAndLoops() throws Exception {
        var clip = new AdClip(demo());
        assertEquals(0, clip.frame(0));
        assertEquals(8, clip.frame(20));
        assertEquals(31, clip.frame(79));
        assertEquals(0, clip.frame(80));
        assertEquals(8, clip.frame(80_000_020));
        assertEquals(480, clip.decode(0).width());
        assertEquals(270, clip.decode(31).height());
        assertFalse(Arrays.equals(clip.decode(0).abgr(), clip.decode(8).abgr()));
        assertEquals(0, clip.sampleOffset(1));
    }

    @Test
    void badContainerNeverReachesImageDecoder() throws Exception {
        byte[] bytes = demo();
        for (int length : List.of(0, 7, 12, 1024, bytes.length - 1)) {
            assertThrows(IOException.class, () -> new AdClip(Arrays.copyOf(bytes, length)));
        }
        bytes[19] = (byte) 0xff;
        assertThrows(IOException.class, () -> new AdClip(bytes));
    }

    @Test
    void restrictPackPathsAndStripPlaylistParameters() {
        assertTrue(BoardMedia.allowed("crt://media/ads/demo.avi"));
        for (String url : List.of("file:///c:/ad", "crt://other/ad", "crt://media/../ad", "crt://media/%2e%2e/ad",
                "crt://media/a?token=q", "https://a:b@example.com/movie", "http://site:99999/x", "crt://media//demo")) {
            assertFalse(BoardMedia.allowed(url), url);
        }
        for (String url : List.of("https://youtu.be/abcdefghijk?list=abc", "https://www.youtube.com/shorts/abcdefghijk",
                "https://m.youtube.com/watch?list=d&v=abcdefghijk")) {
            assertEquals("https://www.youtube.com/watch?v=abcdefghijk", VideoLoader.youtube(URI.create(url)));
        }
        assertNull(VideoLoader.youtube(URI.create("https://example.net/watch?v=abcdefghijk")));
        assertNull(VideoLoader.youtube(URI.create("https://youtube.com/watch?v=--user")));
    }
}
