package net.createtraincontrol.displayboard.client;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.displayboard.BoardMedia;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.loading.FMLPaths;

/** A server can name a resource, but cannot opt a player into fetching an external origin. */
final class MediaFiles {
    private static final class Network {
        static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build();
        static final java.util.concurrent.ScheduledExecutorService TIMEOUT = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("CRT media timeout").factory());
    }
    private static volatile Set<String> origins = Set.of();

    private MediaFiles() { }

    static void reload() {
        var path = FMLPaths.CONFIGDIR.get().resolve("create_real_trains-media.txt");
        try {
            if (Files.notExists(path)) {
                Files.writeString(path, "# One trusted origin per line, including scheme and port. Restart after editing.\n# https://example.org\n# https://www.youtube.com\n# https://youtube.com\n# https://youtu.be\n");
            }
            origins = Files.readAllLines(path).stream().map(String::strip)
                .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                .map(line -> line.toLowerCase(Locale.ROOT).replaceFirst("/$", "")).collect(Collectors.toUnmodifiableSet());
        } catch (IOException e) {
            origins = Set.of();
            org.slf4j.LoggerFactory.getLogger(MediaFiles.class).warn("Cannot load CRT media origins", e);
        }
    }

    static boolean permits(String url) {
        if (!BoardMedia.validAddress(url)) {
            return false;
        }
        URI uri = URI.create(url);
        return "crt".equals(uri.getScheme())
            || origins.contains((uri.getScheme() + "://" + uri.getRawAuthority()).toLowerCase(Locale.ROOT));
    }

    static byte[] read(String url, int limit) throws Exception {
        URI uri = URI.create(url);
        for (int redirects = 0; redirects <= 5 && permits(uri.toString()); redirects++) {
            if ("crt".equals(uri.getScheme())) {
                var id = CreateTrainControl.location("media" + uri.getPath());
                try (var stream = Minecraft.getInstance().getResourceManager().open(id)) {
                    return bounded(stream, limit);
                }
            }
            var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).build();
            var response = Network.HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (var body = response.body()) {
                if (response.statusCode() >= 300 && response.statusCode() < 400) {
                    uri = uri.resolve(response.headers().firstValue("location").orElseThrow());
                    if ("crt".equals(uri.getScheme())) {
                        break;
                    }
                    continue;
                }
                if (response.statusCode() != 200 || response.headers().firstValueAsLong("content-length").orElse(0) > limit) {
                    throw new IOException("Media unavailable or too large");
                }
                // ofInputStream completes at the headers. Bound a stalled response body separately.
                var timeout = Network.TIMEOUT.schedule(() -> {
                    try {
                        response.body().close();
                    } catch (IOException ignored) {
                    }
                }, 60, TimeUnit.SECONDS);
                try {
                    return bounded(body, limit);
                } finally {
                    timeout.cancel(false);
                }
            }
        }
        throw new IOException("Media origin not enabled");
    }

    private static byte[] bounded(InputStream stream, int limit) throws IOException {
        byte[] bytes = stream.readNBytes(limit + 1);
        if (bytes.length > limit) {
            throw new IOException("Media too large");
        }
        return bytes;
    }
}
