package net.createtraincontrol.displayboard.client;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.zip.ZipInputStream;

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.tukaani.xz.XZInputStream;

/** Client-only, versioned tool cache. Neither filenames nor hashes come from a world or media URL. */
final class MediaTools {
    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");
    private static final String RELEASE = "https://github.com/";
    static final Tool FFMPEG = WINDOWS ? new Tool("ffmpeg.exe",
        "GyanD/codexffmpeg/releases/download/9.1/ffmpeg-9.1-essentials_build.zip",
        "b9bbbb3acece000cbeec994f856649354e52c773807841e78908374b24d658fd",
        "ed8f66cb877087a96f5bbb40a2944f0e764f2ad8870d5cb647360d912e62bc07")
        : new Tool("ffmpeg", "FFmpeg-Builds/FFmpeg-Builds/releases/download/autobuild-2026-12-25-12-42/ffmpeg-N-130772-g8f210b5753-linux64-lgpl.tar.xz",
        "c3fab355b2f2444cfe2afc893e2e35f8433dba7cfc9e96e0f807a888b66821a8",
        "27e4a5fc0a861b51caa0b203c08f9223d5f25509ed1e55787508c0872b10f461");
    static final Tool YTDLP = WINDOWS ? new Tool("yt-dlp.exe", "yt-dlp/yt-dlp/releases/download/2026.12.12/yt-dlp.exe",
        null, "4ecf269cf8d492df9a1e5c8b52658a2b531bb18cb7739045229707fa3d8c76b6")
        : new Tool("yt-dlp", "yt-dlp/yt-dlp/releases/download/2026.12.12/yt-dlp_linux",
        null, "57fb976d662123be366065e364f0f4a8924007c2988c7b1ca3b309201333cc7a");
    static final Tool DENO = WINDOWS ? new Tool("deno.exe", "denoland/deno/releases/download/v2.9.10/deno-x86_64-pc-windows-msvc.zip",
        "a450f28de01bcad49005eb4a1963883e871c19a0a1f642292882e5d079f3482d",
        "428008ea031e5de664a50d321e1f628bde45d6d40d333e861868b1af412340b2")
        : new Tool("deno", "denoland/deno/releases/download/v2.9.10/deno-x86_64-unknown-linux-gnu.zip",
        "8ce63c0f2940d01c56d01c24669876398f2308ace98791f0648e882e09cb2b63",
        "33a65bff89cc744cdd766078f37b5076e0b1f3b1b3b0c18d1ef1c0025c0638c2");

    private MediaTools() { }

    record Tool(String name, String source, String archiveHash, String hash) {
        Path ensure(Path root) throws Exception {
            String arch = System.getProperty("os.arch").toLowerCase(Locale.ROOT);
            if ((!WINDOWS && !System.getProperty("os.name").equals("Linux"))
                    || !(arch.equals("amd64") || arch.equals("x86_64"))) {
                throw new IOException("Automatic media tools need Windows or Linux x64");
            }
            Path dir = Files.createDirectories(root.resolve(hash.substring(0, 16)));
            Path exe = dir.resolve(name);
            if (Files.isRegularFile(exe) && matches(exe, hash) && Files.isExecutable(exe)) {
                return exe;
            }
            Path download = Files.createTempFile(dir, "download", ".tmp");
            Path staged = Files.createTempFile(dir, "unpack", ".tmp");
            try {
                var http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(15)).build();
                var request = HttpRequest.newBuilder(URI.create(RELEASE + source)).timeout(Duration.ofMinutes(4)).build();
                var response = http.send(request, HttpResponse.BodyHandlers.ofFile(download));
                if (response.statusCode() != 200 || !matches(download, archiveHash == null ? hash : archiveHash)) {
                    throw new IOException("Media download failed verification: " + name);
                }
                if (archiveHash == null) {
                    Files.move(download, staged, StandardCopyOption.REPLACE_EXISTING);
                } else {
                    extract(download, staged);
                }
                if (!matches(staged, hash) || (!WINDOWS && !staged.toFile().setExecutable(true, true))) {
                    throw new IOException("Media executable failed verification: " + name);
                }
                Files.move(staged, exe, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return exe;
            } finally {
                Files.deleteIfExists(download);
                Files.deleteIfExists(staged);
            }
        }

        private void extract(Path archive, Path output) throws IOException {
            try (var input = new BufferedInputStream(Files.newInputStream(archive))) {
                if (source.endsWith(".zip")) {
                    try (var zip = new ZipInputStream(input)) {
                        for (var e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
                            if (e.getName().equals(name) || e.getName().endsWith("/bin/" + name)) {
                                Files.copy(zip, output, StandardCopyOption.REPLACE_EXISTING);
                                return;
                            }
                        }
                    }
                } else {
                    try (var tar = new TarArchiveInputStream(new XZInputStream(input, 131072))) {
                        for (var e = tar.getNextEntry(); e != null; e = tar.getNextEntry()) {
                            if (e.isFile() && e.getName().endsWith("/bin/" + name)) {
                                Files.copy(tar, output, StandardCopyOption.REPLACE_EXISTING);
                                return;
                            }
                        }
                    }
                }
            }
            throw new IOException("Missing media executable: " + name);
        }
    }

    static boolean matches(Path file, String expected) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = Files.newInputStream(file)) {
            byte[] chunk = new byte[65536];
            for (int n; (n = input.read(chunk)) != -1;) {
                digest.update(chunk, 0, n);
            }
        }
        return HexFormat.of().formatHex(digest.digest()).equals(expected);
    }
}
