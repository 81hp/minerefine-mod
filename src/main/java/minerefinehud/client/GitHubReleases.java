package minerefinehud.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import minerefinehud.update.Release;
import minerefinehud.update.ReleasePicker;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Reads the mod's releases from GitHub, for the updater and the changelog. No login: the public
 * API allows 60 calls an hour per address, and a launch makes one, two when the version changed.
 */
public final class GitHubReleases {

    public static final String REPO = "81hp/minerefine-mod";
    /**
     * Where releases are listed, and the only place jars are downloaded from. Both can be pointed
     * at a local test server with -Dminerefine.releasesUrl and -Dminerefine.downloadPrefix; only
     * someone who can already change the game's start command can do that.
     */
    private static final String URL = System.getProperty("minerefine.releasesUrl",
            "https://api.github.com/repos/" + REPO + "/releases");

    /**
     * Newest first. The updater only needs the newest that has a jar for this Minecraft version;
     * the changelog reaches further back for a player who skipped many versions. Each release is
     * about 8 KB of JSON, so asking for all of them would outgrow the launch check's 3 seconds.
     */
    public static final int FOR_UPDATE = 10;
    public static final int FOR_CHANGELOG = 50;
    public static final String DOWNLOAD_PREFIX = System.getProperty("minerefine.downloadPrefix",
            "https://github.com/" + REPO + "/releases/download/");

    /** No e-mail or name in here: GitHub only asks that the client is named. */
    static final String USER_AGENT = "minerefine-hud-updater";

    private GitHubReleases() {
    }

    static HttpClient client(Duration connect) {
        return HttpClient.newBuilder()
                .connectTimeout(connect)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    private static HttpRequest request(Duration timeout, int count) {
        String url = URL + (URL.contains("?") ? "&" : "?") + "per_page=" + count;
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(timeout)
                .header("Accept", "application/vnd.github+json")
                // Java's client does not ask for compression itself; the list shrinks about tenfold.
                .header("Accept-Encoding", "gzip")
                .header("User-Agent", USER_AGENT)
                .GET()
                .build();
    }

    /** Blocking, for the updater before the game starts. Throws on anything but a 200 with JSON. */
    public static List<Release> fetch(Duration timeout, int count) throws IOException, InterruptedException {
        // The request's own timeout only covers the wait for an answer; this bounds the whole call.
        CompletableFuture<List<Release>> pending = fetchAsync(timeout, count);
        try {
            return pending.get(timeout.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException | java.util.concurrent.ExecutionException e) {
            pending.cancel(true);
            throw new IOException("GitHub release list: " + e);
        }
    }

    /** In the background, for the changelog on the title screen. */
    public static CompletableFuture<List<Release>> fetchAsync(Duration timeout, int count) {
        return client(timeout).sendAsync(request(timeout, count), HttpResponse.BodyHandlers.ofByteArray())
                .thenApply(r -> {
                    if (r.statusCode() != 200) {
                        throw new IllegalStateException("GitHub answered " + r.statusCode());
                    }
                    return parse(text(r));
                });
    }

    private static String text(HttpResponse<byte[]> r) {
        byte[] body = r.body();
        boolean gzip = r.headers().firstValue("Content-Encoding").map(e -> e.trim().equalsIgnoreCase("gzip"))
                .orElse(false);
        if (!gzip) {
            return new String(body, java.nio.charset.StandardCharsets.UTF_8);
        }
        try (java.util.zip.GZIPInputStream in = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(body))) {
            // Bounded: a list of this size is well under it, a compressed bomb is not.
            byte[] out = in.readNBytes(16 * 1024 * 1024);
            return new String(out, java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("GitHub sent a broken compressed answer", e);
        }
    }

    /**
     * GitHub's release list; a release or asset with fields missing is left out. Anything but a
     * list (an error message, an empty answer) throws, so it is never read as "no releases".
     */
    public static List<Release> parse(String json) {
        List<Release> out = new ArrayList<>();
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonArray()) {
            throw new IllegalStateException("GitHub's answer is not a release list");
        }
        for (JsonElement e : root.getAsJsonArray()) {
            if (!e.isJsonObject()) {
                continue;
            }
            JsonObject r = e.getAsJsonObject();
            String tag = string(r, "tag_name");
            if (tag.isEmpty()) {
                continue;
            }
            List<Release.Asset> assets = new ArrayList<>();
            if (r.get("assets") instanceof JsonArray list) {
                for (JsonElement a : list) {
                    if (a.isJsonObject()) {
                        JsonObject o = a.getAsJsonObject();
                        long size = o.get("size") != null && o.get("size").isJsonPrimitive()
                                && o.get("size").getAsJsonPrimitive().isNumber() ? o.get("size").getAsLong() : 0L;
                        assets.add(new Release.Asset(string(o, "name"), string(o, "browser_download_url"),
                                ReleasePicker.sha256Of(string(o, "digest")), size));
                    }
                }
            }
            out.add(new Release(tag, bool(r, "draft"), bool(r, "prerelease"), string(r, "body"), assets));
        }
        return out;
    }

    private static String string(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    private static boolean bool(JsonObject o, String key) {
        JsonElement e = o.get(key);
        // Unknown counts as yes: an unreadable draft flag must not get a draft installed.
        return e == null || !e.isJsonPrimitive() || e.getAsBoolean();
    }
}
