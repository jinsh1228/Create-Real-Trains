package net.createtraincontrol.displayboard.client;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.sound.sampled.AudioFormat;

import com.mojang.blaze3d.vertex.PoseStack;

import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.announce.audio.ClipDecoder;
import net.createtraincontrol.announce.audio.ClipSound;
import net.createtraincontrol.displayboard.DisplayBoardBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** All cars use a common world clock. A board has an independent transport and its own spatial audio. */
public final class BoardVideos {
    private record Key(String url, BlockPos board) { }

    private static final LinkedHashMap<Key, Screen> SCREENS = new LinkedHashMap<>(8, .75f, true);
    private static final ThreadPoolExecutor LOAD = worker("CRT media loader");
    private static final ThreadPoolExecutor DECODE = worker("CRT video frames");
    private static final Map<String, Source> SOURCES = new HashMap<>();
    private static int ids;

    // Independent playheads still share one download, conversion and compressed clip.
    private static final class Source {
        private final String url;
        private Future<?> job;
        private int users;
        private volatile AdClip clip;
        private volatile boolean failed;

        Source(String url) {
            this.url = url;
            try {
                job = LOAD.submit(() -> {
                    try {
                        clip = VideoLoader.load(url);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    } catch (Exception e) {
                        failed = true;
                        org.slf4j.LoggerFactory.getLogger(BoardVideos.class)
                            .warn("Video load failed ({})", e.getClass().getSimpleName());
                    }
                });
            } catch (RejectedExecutionException e) {
                failed = true;
            }
        }

        void release() {
            if (--users == 0) {
                SOURCES.remove(url);
                if (job != null) {
                    job.cancel(true);
                }
            }
        }
    }

    private BoardVideos() { }

    private static ThreadPoolExecutor worker(String name) {
        return new ThreadPoolExecutor(0, 1, 15, TimeUnit.SECONDS, new ArrayBlockingQueue<>(6), task -> {
            Thread thread = new Thread(task, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    static BoardPicture get(DisplayBoardBlockEntity board) {
        return picture(new Key(board.videoUrl(), board.getBlockPos()), board.videoTicks(), board);
    }

    static boolean failed(DisplayBoardBlockEntity board) {
        Screen screen = SCREENS.get(new Key(board.videoUrl(), board.getBlockPos()));
        return screen != null && screen.failed;
    }

    public static boolean advertisement(PoseStack pose, MultiBufferSource buffers, float width, float height,
                                        String url, long tick) {
        BoardPicture view = picture(new Key(url, null), tick, null);
        if (view == null) {
            return false;
        }
        float scale = Math.min(width / view.width(), height / view.height());
        float x = (width - view.width() * scale) / 2, y = (height - view.height() * scale) / 2;
        BoardRenderer.quad(buffers.getBuffer(RenderType.textBackground()), pose, 0, 0, width, height, 0, false, 0xff000000);
        BoardRenderer.quad(buffers.getBuffer(RenderType.text(view.texture())), pose, x, y, width - x, height - y,
            .001f, true, 0xffffffff);
        return true;
    }

    private static BoardPicture picture(Key key, long tick, DisplayBoardBlockEntity board) {
        Screen screen = SCREENS.get(key);
        if (screen != null && screen.failed && !screen.recent(2)) {
            SCREENS.remove(key).close();
            screen = null;
        }
        if (screen == null) {
            if (!MediaFiles.permits(key.url)) {
                return null;
            }
            if (SCREENS.size() >= 4) {
                var oldest = SCREENS.firstEntry();
                if (oldest.getValue().recent(2)) {
                    return null;
                }
                SCREENS.pollFirstEntry().getValue().close();
            }
            screen = new Screen(SOURCES.computeIfAbsent(key.url, Source::new));
            SCREENS.put(key, screen);
        }
        screen.touch = System.nanoTime();
        screen.failed |= screen.source.failed;
        screen.clip = screen.source.clip;
        if (screen.failed || screen.clip == null) {
            return null;
        }
        int frame = screen.clip.frame(tick);
        if (!screen.busy && frame != screen.current) {
            screen.decode(frame);
        }
        if (board != null && screen.picture != null) {
            screen.audio(board, tick);
        }
        return screen.picture;
    }

    static void sweep() {
        SCREENS.values().removeIf(screen -> {
            if (screen.recent(30)) {
                return false;
            }
            screen.close();
            return true;
        });
    }

    static void clear() {
        SCREENS.values().forEach(Screen::close);
        SCREENS.clear();
    }

    private static final class Screen {
        long touch = System.nanoTime();
        AdClip clip;
        DynamicTexture texture;
        BoardPicture picture;
        int current = -1;
        boolean busy, failed;
        volatile boolean closed;
        ClipSound sound;
        long previous = -1;
        Future<?> job;
        final Source source;

        boolean recent(int seconds) {
            return System.nanoTime() - touch < TimeUnit.SECONDS.toNanos(seconds);
        }

        Screen(Source source) {
            this.source = source;
            source.users++;
        }

        void decode(int frame) {
            busy = true;
            try {
                job = DECODE.submit(() -> {
                    try {
                        var pixels = clip.decode(frame);
                        Minecraft.getInstance().execute(() -> {
                            if (!closed) {
                                upload(pixels);
                                current = frame;
                                busy = false;
                            }
                        });
                    } catch (Exception e) {
                        Minecraft.getInstance().execute(() -> failed = true);
                    }
                });
            } catch (RejectedExecutionException e) {
                busy = false;
            }
        }

        void upload(AdClip.Pixels pixels) {
            if (texture == null) {
                var id = CreateTrainControl.location("ad_frame/" + ++ids);
                texture = new DynamicTexture(pixels.width(), pixels.height(), false);
                Minecraft.getInstance().getTextureManager().register(id, texture);
                picture = new BoardPicture(id, pixels.width(), pixels.height());
            }
            var image = texture.getPixels();
            for (int y = 0, i = 0; y < pixels.height(); y++) {
                for (int x = 0; x < pixels.width(); x++) {
                    image.setPixelRGBA(x, y, pixels.abgr()[i++]);
                }
            }
            texture.upload();
        }

        void audio(DisplayBoardBlockEntity board, long tick) {
            boolean paused = board.paused();
            if (clip.pcm.length == 0) {
                return;
            }
            var mc = Minecraft.getInstance();
            var manager = mc.getSoundManager();
            boolean restart = tick < previous || tick - previous > 5 || clip.frame(tick) < clip.frame(previous);
            previous = tick;
            if (sound != null && (paused || restart || sound.isStopped())) {
                manager.stop(sound);
                sound = null;
            }
            int offset = clip.sampleOffset(tick);
            if (paused || sound != null || offset >= clip.pcm.length) {
                return;
            }
            var origin = Vec3.atCenterOf(board.getBlockPos());
            var pcm = new ClipDecoder.Pcm(new AudioFormat(clip.sampleRate(), 16, 1, true, false), clip.pcm);
            sound = ClipSound.video(pcm, offset, origin,
                () -> Math.max(0, 1 - mc.gameRenderer.getMainCamera().getPosition().distanceTo(origin) / 64),
                () -> !closed && !failed && recent(1) && !board.isRemoved() && board.powered() && !board.paused()
                    && board.activeMedia() == DisplayBoardBlockEntity.VIDEO && source.url.equals(board.videoUrl()));
            manager.play(sound);
        }

        void close() {
            closed = true;
            source.release();
            if (job != null) {
                job.cancel(true);
            }
            var mc = Minecraft.getInstance();
            if (sound != null) {
                mc.getSoundManager().stop(sound);
            }
            if (picture != null) {
                mc.getTextureManager().release(picture.texture());
            }
        }
    }
}
