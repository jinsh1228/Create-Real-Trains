package net.createtraincontrol.displayboard.client;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import net.neoforged.fml.loading.FMLPaths;

/** Serial worker for short local clips, direct video links and individual YouTube videos. */
final class VideoLoader {
    private static final int INPUT_LIMIT = 64 << 20;

    private VideoLoader() { }

    static String youtube(URI uri) {
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getRawPath();
        String id = null;
        if (host.equals("youtu.be") && path.startsWith("/")) {
            id = path.substring(1);
        } else if (host.equals("www.youtube.com") || host.equals("youtube.com") || host.equals("m.youtube.com")) {
            if (path.startsWith("/shorts/")) {
                id = path.substring(8);
            } else if (path.equals("/watch") && uri.getRawQuery() != null) {
                for (String arg : uri.getRawQuery().split("&")) {
                    if (arg.startsWith("v=")) {
                        id = arg.substring(2);
                        break;
                    }
                }
            }
        }
        return id != null && id.matches("[a-zA-Z0-9_-]{11}") ? "https://www.youtube.com/watch?v=" + id : null;
    }

    static AdClip load(String url) throws Exception {
        if (!MediaFiles.permits(url)) {
            throw new IOException("Disabled media origin");
        }
        URI uri = URI.create(url);
        String youtube = youtube(uri);
        if (youtube == null && uri.getPath().toLowerCase(Locale.ROOT).endsWith(".avi")) {
            return new AdClip(MediaFiles.read(url, AdClip.LIMIT));
        }
        Path root = Files.createDirectories(FMLPaths.GAMEDIR.get().toAbsolutePath().resolve("create_real_trains/media-tools"));
        Path work = Files.createTempDirectory(root, "job-");
        try {
            Path input = work.resolve("source.bin");
            if (youtube != null) {
                download(root, work, youtube);
            } else {
                Files.write(input, MediaFiles.read(url, INPUT_LIMIT));
            }
            return convert(root, work);
        } finally {
            try (var files = Files.list(work)) {
                for (Path p : files.toList()) {
                    Files.deleteIfExists(p);
                }
            }
            Files.deleteIfExists(work);
        }
    }

    static void download(Path root, Path work, String youtube) throws Exception {
        Path yt = MediaTools.YTDLP.ensure(root);
        Path deno = MediaTools.DENO.ensure(root);
        Path ffmpeg = MediaTools.FFMPEG.ensure(root);
        run(work, "source.bin", INPUT_LIMIT, List.of(yt.toString(), "--ignore-config", "--no-plugin-dirs",
            "--no-remote-components", "--no-cache-dir", "--no-playlist", "--no-part", "--no-progress",
            "--socket-timeout", "12", "--retries", "1", "--no-js-runtimes", "--js-runtimes", "deno:" + deno,
            "--ffmpeg-location", ffmpeg.toString(), "--max-filesize", "64M", "-f",
            "best[height<=480][protocol=https]/best[height<=720][protocol=https]",
            "-o", "source.bin", "--", youtube));
    }

    static AdClip convert(Path root, Path work) throws Exception {
        Path ffmpeg = MediaTools.FFMPEG.ensure(root);
        run(work, "clip.avi", AdClip.LIMIT, List.of(ffmpeg.toString(), "-nostdin", "-v", "error",
            "-protocol_whitelist", "file", "-format_whitelist", "mov,matroska,webm,avi,mpeg,mpegts,flv,gif",
            "-threads", "2", "-i", "source.bin", "-map", "0:v:0", "-map", "0:a:0?", "-t", "60",
            "-vf", "fps=12,scale=480:270:force_original_aspect_ratio=decrease:force_divisible_by=2,setsar=1",
            "-threads", "2", "-c:v", "mjpeg", "-q:v", "6", "-pix_fmt", "yuvj420p",
            "-c:a", "pcm_s16le", "-ac", "1", "-ar", "22050", "-fs", "24500000", "clip.avi"));
        return new AdClip(Files.readAllBytes(work.resolve("clip.avi")));
    }

    private static void run(Path work, String output, int limit, List<String> args) throws Exception {
        var process = new ProcessBuilder(args).directory(work.toFile()).redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            process.getOutputStream().close();
            Path file = work.resolve(output);
            long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(2);
            while (!process.waitFor(250, TimeUnit.MILLISECONDS)) {
                if (System.nanoTime() >= deadline || Files.exists(file) && Files.size(file) > limit) {
                    throw new IOException("Media job exceeded limits");
                }
            }
            if (process.exitValue() != 0 || !Files.isRegularFile(file) || Files.size(file) > limit) {
                throw new IOException("Media job failed: " + output);
            }
        } finally {
            if (process.isAlive()) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
            }
        }
    }
}
