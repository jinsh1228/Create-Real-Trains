package net.createtraincontrol.displayboard.client;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** Short AVI ads. Index compressed chunks once, decode only the frame currently visible. */
final class AdClip {
    static final int LIMIT = 24 << 20;
    private record Frame(int offset, int length) { }
    private final List<Frame> frames = new ArrayList<>();
    private final ByteBuffer data;
    private int interval, width, height, chunks;
    private int audioStream = -1, videoStream = -1, streams;
    private int sampleRate;
    private ByteArrayOutputStream sound = new ByteArrayOutputStream();
    final byte[] pcm;

    AdClip(byte[] bytes) throws IOException {
        data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        check(bytes.length <= LIMIT && bytes.length >= 12 && is(0, "RIFF") && is(8, "AVI "));
        int size = data.getInt(4);
        check(size >= 4 && size <= bytes.length - 8);
        scan(12, size + 8, 0, false, -1);
        check(!frames.isEmpty() && interval > 0 && interval <= 10_000_000);
        pcm = sound.toByteArray();
        sound = null;
    }

    int sampleRate() {
        return sampleRate;
    }

    int frame(long ticks) {
        long duration = (long) interval * frames.size();
        return (int) ((Math.floorMod(ticks, duration) * 50_000 % duration) / interval);
    }

    int sampleOffset(long ticks) {
        if (pcm.length == 0) {
            return 0;
        }
        long duration = (long) interval * frames.size();
        long micros = Math.floorMod(ticks, duration) * 50_000 % duration;
        return (int) Math.min(pcm.length, micros * sampleRate / 1_000_000 * 2);
    }

    private boolean is(int pos, String id) {
        for (int i = 0; i < 4; i++) {
            if (data.get(pos + i) != id.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static void check(boolean valid) throws IOException {
        if (!valid) {
            throw new IOException("Unsupported or invalid AVI ad");
        }
    }

    private void scan(int pos, int end, int depth, boolean movie, int stream) throws IOException {
        check(depth <= 5);
        while (pos < end) {
            check(++chunks <= 50_000 && end - pos >= 8);
            int n = data.getInt(pos + 4), p = pos + 8;
            check(n >= 0 && n <= end - p);
            if (is(pos, "LIST")) {
                check(n >= 4);
                boolean list = is(p, "strl");
                if (list || is(p, "hdrl") || is(p, "movi") || is(p, "rec ")) {
                    scan(p + 4, p + n, depth + 1, movie || is(p, "movi"), list ? streams++ : stream);
                }
            } else if (movie) {
                int channel = 10 * (data.get(pos) - '0') + data.get(pos + 1) - '0';
                if (channel >= 0 && channel == videoStream && data.get(pos + 2) == 'd' && n > 0) {
                    check(frames.size() < 7200 && n <= 2 << 20);
                    frames.add(new Frame(p, n));
                } else if (channel >= 0 && channel == audioStream && sampleRate > 0
                        && data.get(pos + 2) == 'w' && data.get(pos + 3) == 'b') {
                    check(sound.size() + n <= 8 << 20 && n % 2 == 0);
                    sound.write(data.array(), p, n);
                }
            } else if (is(pos, "avih")) {
                check(n >= 40);
                interval = data.getInt(p);
                width = data.getInt(p + 32);
                height = data.getInt(p + 36);
                check(width > 0 && height > 0 && width <= 1280 && height <= 720);
            } else if (stream >= 0 && is(pos, "strh")) {
                check(n >= 8);
                if (is(p, "vids")) {
                    check(videoStream == -1 && is(p + 4, "MJPG"));
                    videoStream = stream;
                } else if (is(p, "auds") && audioStream == -1) {
                    audioStream = stream;
                }
            } else if (stream >= 0 && stream == audioStream && is(pos, "strf") && n >= 16
                    && data.getShort(p) == 1 && data.getShort(p + 2) == 1 && data.getShort(p + 14) == 16) {
                int rate = data.getInt(p + 4);
                if (rate >= 8000 && rate <= 48000) {
                    sampleRate = rate;
                }
            }
            pos = p + n + (n & 1);
        }
    }

    record Pixels(int width, int height, int[] abgr) { }

    Pixels decode(int index) throws IOException {
        Frame f = frames.get(index);
        var reader = ImageIO.getImageReadersByFormatName("JPEG").next();
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(data.array(), f.offset, f.length))) {
            reader.setInput(input, true, true);
            check(reader.getWidth(0) == width && reader.getHeight(0) == height);
            var param = reader.getDefaultReadParam();
            int step = width > 640 || height > 360 ? 2 : 1;
            param.setSourceSubsampling(step, step, 0, 0);
            var image = reader.read(0, param);
            int w = image.getWidth(), h = image.getHeight();
            int[] pixels = image.getRGB(0, 0, w, h, null, 0, w);
            for (int i = 0; i < pixels.length; i++) {
                int argb = pixels[i];
                pixels[i] = (argb & 0xff00ff00) | ((argb & 255) << 16) | ((argb >> 16) & 255);
            }
            return new Pixels(w, h, pixels);
        } finally {
            reader.dispose();
        }
    }
}
