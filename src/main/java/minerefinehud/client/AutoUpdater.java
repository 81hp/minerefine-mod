package minerefinehud.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import minerefinehud.update.Release;
import minerefinehud.update.ReleasePicker;
import minerefinehud.update.UpdateHelper;
import minerefinehud.update.UpdateState;
import minerefinehud.update.Version;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.CustomValue;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Updates the mod from GitHub before the game window opens.
 *
 * On every launch (Fabric's pre-launch, before Minecraft itself starts) it asks GitHub for the
 * newest release. When one is newer than the running mod and has a jar for this Minecraft version,
 * the jar is downloaded and checked against GitHub's SHA-256, then UpdateHelper is started and the
 * game closes. The helper swaps the jar once the game is gone and starts the game again with the
 * same command. Where the game cannot be started again that way (Lunar Client, see
 * {@link #relaunch()}), the game is not closed: the helper swaps the jar when the player quits.
 *
 * Anything going wrong here (offline, GitHub slow or down, an odd launcher, no write access)
 * leaves the game to start as normal: an update is never worth a launch that fails.
 */
public final class AutoUpdater implements PreLaunchEntrypoint {

    private static final Logger LOG = LoggerFactory.getLogger("MineRefine HUD updater");

    /** The whole check. Past it, the game starts as it would without the updater. */
    static final Duration CHECK_TIMEOUT = Duration.ofSeconds(3);
    /** About 600 KB; this is generous for a slow line and still bounded. */
    static final Duration DOWNLOAD_TIMEOUT = Duration.ofSeconds(30);
    /** Bigger than any real jar of this mod by a wide margin: a sanity bound on the download. */
    static final long MAX_JAR_BYTES = 20L * 1024L * 1024L;
    /** How long the helper gets to confirm it has read the plan before the update is called off. */
    static final long HELPER_READY_MS = 10_000L;
    /** How long closing may take before the JVM is stopped outright. */
    static final long EXIT_WATCHDOG_MS = 10_000L;

    /** fabric.mod.json's custom value naming the Minecraft version the jar was built for. */
    static final String BUILD_MINECRAFT_KEY = "minerefine-hud:jar_minecraft";

    /**
     * archives_base_name: release jars are "minerefine-mod-1.8.0+26.2.jar". Matched by the name
     * the build gives them, whatever the player renamed theirs to.
     */
    static final String JAR_BASE_NAME = "minerefine-mod";

    /** The class Fabric starts the client with. The relaunch always starts this one directly. */
    static final String KNOT = "net.fabricmc.loader.impl.launch.knot.KnotClient";

    /**
     * Main classes whose game can be started again with Knot and the same class path: Fabric's
     * own (vanilla launcher, CurseForge, Modrinth App, ATLauncher, GDLauncher), and Prism's and
     * MultiMC's wrappers, which call Knot with the arguments Fabric then reports.
     * Any other (Lunar Client's own) gets the "start the game again" window instead.
     */
    // UNVERIFIED: Prism/MultiMC relaunch, tested only through the class path check in relaunch().
    static final Set<String> RELAUNCHABLE = Set.of(KNOT, "org.prismlauncher.EntryPoint", "org.multimc.EntryPoint");

    @Override
    public void onPreLaunch() {
        try {
            run();
        } catch (Throwable t) {
            LOG.warn("Update check skipped: {}", t.toString());
        }
    }

    private void run() throws Exception {
        FabricLoader loader = FabricLoader.getInstance();
        if (loader.isDevelopmentEnvironment() && !Boolean.getBoolean("minerefine.update.inDev")) {
            return;
        }
        Path dir = loader.getConfigDir().resolve(MinerefineHudClient.MOD_ID);
        Path work = dir.resolve("update");
        // A helper from a game still open (Lunar runs several at once, and on Lunar the helper
        // waits for that game to close) needs its download and its copy of the jar: leave them,
        // and leave the update to it.
        if (helperRunning(work)) {
            LOG.info("An update is already waiting for another open game to close");
            return;
        }
        cleanUp(work);
        if (!enabled(dir.resolve("config.json"))) {
            LOG.info("Auto-update is off in the settings");
            return;
        }

        ModContainer self = loader.getModContainer(MinerefineHudClient.MOD_ID).orElseThrow();
        Optional<Version> current = Version.parse(self.getMetadata().getVersion().getFriendlyString());
        String minecraft = buildMinecraft(self);
        Optional<Path> jar = ownJar(self);
        if (current.isEmpty() || minecraft.isEmpty() || jar.isEmpty()) {
            LOG.info("Not updating: the running mod is not a plain jar in a mods folder");
            return;
        }

        List<Release> releases = GitHubReleases.fetch(CHECK_TIMEOUT, GitHubReleases.FOR_UPDATE);
        Optional<ReleasePicker.Update> update = ReleasePicker.newest(releases, current.get(), JAR_BASE_NAME, minecraft,
                GitHubReleases.DOWNLOAD_PREFIX);
        if (update.isEmpty()) {
            return;
        }
        ReleasePicker.Update up = update.get();
        Path stateFile = dir.resolve("update-state.properties");
        UpdateState state = UpdateState.load(stateFile);
        long now = System.currentTimeMillis();
        if (!state.mayAttempt(up.version(), now)) {
            LOG.info(state.attempts >= UpdateState.MAX_ATTEMPTS
                    ? "Update to {} failed {} times, not trying it again; launching {}"
                    : "Update to {} was tried less than half an hour ago ({} tries), launching {}",
                    up.version(), state.attempts, current.get());
            return;
        }

        // Recorded before anything can fail: a download that times out or a jar that is refused
        // must not hold up every launch after it, only one each half hour. The version running now
        // is remembered too, so the changelog after the update lists everything since it.
        state.attempted(up.version(), now);
        if (state.last().isEmpty()) {
            state.lastVersion = current.get().toString();
        }
        if (!state.save(stateFile)) {
            // Unrecorded, a swap that keeps failing would close the game on every launch.
            LOG.warn("Cannot record the update attempt, not updating");
            return;
        }

        LOG.info("Updating MineRefine HUD {} to {}", current.get(), up.version());
        Files.createDirectories(work);
        Path part = work.resolve(up.asset().name() + ".part");
        Path oldJar = jar.get();
        Path target = oldJar.resolveSibling(up.asset().name());
        if (!work.equals(part.getParent()) || !oldJar.getParent().equals(target.getParent())) {
            LOG.warn("Release jar name {} leaves its folder, not updating", up.asset().name());
            return;
        }
        if (!download(up.asset(), part) || !holdsVersion(part, up.release().versionText())) {
            Files.deleteIfExists(part);
            return;
        }

        Path helperJar = work.resolve("helper-" + now + ".jar");
        Files.copy(oldJar, helperJar, StandardCopyOption.REPLACE_EXISTING);

        List<String> command = relaunch();
        // Where the game cannot be started again (Lunar Client), it is not closed at all: the
        // helper waits for the player to quit and swaps the jar then, for the next launch.
        boolean onExit = command.isEmpty();
        Properties plan = new Properties();
        plan.setProperty("onExit", Boolean.toString(onExit));
        plan.setProperty("lastTry", Boolean.toString(state.attempts >= UpdateState.MAX_ATTEMPTS));
        Path ready = work.resolve("helper.ready");
        Files.deleteIfExists(ready);
        plan.setProperty("ready", ready.toString());
        plan.setProperty("pid", Long.toString(ProcessHandle.current().pid()));
        plan.setProperty("version", up.release().versionText());
        plan.setProperty("oldJar", oldJar.toString());
        plan.setProperty("newJar", part.toString());
        plan.setProperty("targetJar", target.toString());
        plan.setProperty("backupJar", work.resolve(oldJar.getFileName() + ".old").toString());
        plan.setProperty("argFile", work.resolve("relaunch.args").toString());
        plan.setProperty("relaunchLog", work.resolve("relaunch.log").toString());
        plan.setProperty("dir", System.getProperty("user.dir", ""));
        plan.setProperty("cmd.count", Integer.toString(command.size()));
        for (int i = 0; i < command.size(); i++) {
            plan.setProperty("cmd." + i, command.get(i));
        }

        if (!startHelper(helperJar, plan, ready, work.resolve("helper.log"))) {
            LOG.warn("Update helper did not start, launching {}", current.get());
            Files.deleteIfExists(part);
            return;
        }
        if (onExit) {
            LOG.info("MineRefine HUD {} is downloaded and is put in when the game closes", up.version());
            return;
        }
        LOG.info("Closing to finish the update to {}, the game starts again by itself", up.version());
        // A shutdown hook of another mod that never returns would keep this JVM, with no window,
        // alive: the helper waits for it to end. Past this, it ends regardless.
        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(EXIT_WATCHDOG_MS);
            } catch (InterruptedException ignored) {
            }
            Runtime.getRuntime().halt(0);
        }, "MineRefine HUD update exit");
        watchdog.setDaemon(true);
        watchdog.start();
        System.exit(0);
    }

    /** The Auto-update setting, read straight from config.json: the mod's config is not loaded yet. */
    static boolean enabled(Path configFile) {
        try {
            if (!Files.isRegularFile(configFile)) {
                return true;
            }
            JsonElement root = JsonParser.parseString(Files.readString(configFile, StandardCharsets.UTF_8));
            if (root.isJsonObject()) {
                JsonElement on = root.getAsJsonObject().get("autoUpdate");
                // As Gson reads it for the settings: true/false, or the same as text.
                if (on != null && on.isJsonPrimitive()) {
                    String v = on.getAsString().trim();
                    if (v.equalsIgnoreCase("false")) {
                        return false;
                    }
                    if (v.equalsIgnoreCase("true")) {
                        return true;
                    }
                }
            }
        } catch (Exception e) {
            // A config the mod cannot read loads as defaults later, so the default applies here too.
        }
        return true;
    }

    /**
     * The Minecraft version in the jar's name ("26.1.2"), written into fabric.mod.json by the
     * build. Not the running game's: the 26.1.2 jar also runs on 26.1 and 26.1.1.
     */
    static String buildMinecraft(ModContainer self) {
        CustomValue v = self.getMetadata().getCustomValue(BUILD_MINECRAFT_KEY);
        return v != null && v.getType() == CustomValue.CvType.STRING ? v.getAsString().trim() : "";
    }

    /** The jar the mod was loaded from, when it is a plain file the updater can replace. */
    static Optional<Path> ownJar(ModContainer self) {
        ModOrigin origin = self.getOrigin();
        if (origin.getKind() != ModOrigin.Kind.PATH || origin.getPaths().size() != 1) {
            return Optional.empty();
        }
        Path p = origin.getPaths().get(0).toAbsolutePath().normalize();
        String name = p.getFileName() == null ? "" : p.getFileName().toString();
        if (!Files.isRegularFile(p) || !name.endsWith(".jar") || p.getParent() == null
                || !Files.isWritable(p.getParent())) {
            return Optional.empty();
        }
        return Optional.of(p);
    }

    private static boolean download(Release.Asset asset, Path part) throws IOException, InterruptedException {
        if (asset.size() > MAX_JAR_BYTES) {
            LOG.warn("Release jar is {} bytes, not downloading", asset.size());
            return false;
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(asset.url()))
                .timeout(DOWNLOAD_TIMEOUT)
                .header("User-Agent", GitHubReleases.USER_AGENT)
                .header("Accept", "application/octet-stream")
                .GET()
                .build();
        // Streamed by hand: the request's own timeout only covers the wait for an answer, and a
        // cancelled HttpClient download keeps writing. Past the deadline the stream is closed,
        // which ends a read that is waiting on a stalled line; past the size GitHub gave, it stops.
        HttpResponse<InputStream> r;
        long deadline = System.currentTimeMillis() + DOWNLOAD_TIMEOUT.toMillis();
        java.util.concurrent.CompletableFuture<HttpResponse<InputStream>> pending = GitHubReleases.client(CHECK_TIMEOUT)
                .sendAsync(request, HttpResponse.BodyHandlers.ofInputStream());
        try {
            r = pending.get(DOWNLOAD_TIMEOUT.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException | java.util.concurrent.ExecutionException e) {
            pending.cancel(true);
            LOG.warn("Download failed: {}", e.toString());
            return false;
        }
        try (InputStream body = r.body()) {
            if (r.statusCode() != 200) {
                LOG.warn("Download answered {}", r.statusCode());
                return false;
            }
            Thread stopper = new Thread(() -> {
                try {
                    Thread.sleep(Math.max(1L, deadline - System.currentTimeMillis()));
                    body.close();
                } catch (InterruptedException | IOException ignored) {
                }
            }, "MineRefine HUD download timeout");
            stopper.setDaemon(true);
            stopper.start();
            long written = 0L;
            try (java.io.OutputStream out = Files.newOutputStream(part)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = body.read(buf)) > 0) {
                    written += n;
                    if (written > asset.size() || System.currentTimeMillis() > deadline) {
                        LOG.warn("Download too big or too slow, stopped");
                        return false;
                    }
                    out.write(buf, 0, n);
                }
            } catch (IOException e) {
                LOG.warn("Download failed: {}", e.toString());
                return false;
            } finally {
                stopper.interrupt();
            }
        }
        long size = Files.size(part);
        if (size != asset.size()) {
            LOG.warn("Downloaded {} bytes, GitHub said {}", size, asset.size());
            return false;
        }
        String sha = sha256(part);
        if (!sha.equals(asset.sha256())) {
            LOG.warn("Downloaded jar does not match GitHub's checksum");
            return false;
        }
        return true;
    }

    static String sha256(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    /** The download is this mod at that version, not some other jar uploaded under the name. */
    static boolean holdsVersion(Path jar, String version) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry entry = zip.getEntry("fabric.mod.json");
            if (entry == null || entry.getSize() > 64 * 1024) {
                return false;
            }
            try (InputStream in = zip.getInputStream(entry)) {
                JsonObject meta = JsonParser.parseString(new String(in.readNBytes(64 * 1024), StandardCharsets.UTF_8))
                        .getAsJsonObject();
                boolean ok = MinerefineHudClient.MOD_ID.equals(meta.get("id").getAsString())
                        && version.equals(meta.get("version").getAsString());
                if (!ok) {
                    LOG.warn("Downloaded jar is not MineRefine HUD {}", version);
                }
                return ok;
            }
        } catch (Exception e) {
            LOG.warn("Downloaded jar cannot be read: {}", e.toString());
            return false;
        }
    }

    /**
     * The command to start this same game again, or empty when it cannot be rebuilt here.
     *
     * Rebuilt rather than read back: Java cannot read its own command line on Windows. The JVM
     * options and class path come from the running JVM, the game arguments (login included) from
     * Fabric, and the main class is always Fabric's Knot, which every launcher in
     * {@link #RELAUNCHABLE} ends up in. Only when Knot's own jar is on the class path, so the
     * rebuilt command can find it.
     */
    static List<String> relaunch() {
        try {
            if (Boolean.getBoolean("minerefine.update.noRelaunch")) {
                // For testing the Lunar path (update when the game closes) on any launcher.
                return List.of();
            }
            String main = System.getProperty("sun.java.command", "").trim().split("\\s+", 2)[0];
            if (!RELAUNCHABLE.contains(main)) {
                LOG.info("Launched through {}, the game will not restart by itself", main.isEmpty() ? "?" : main);
                return List.of();
            }
            Optional<String> java = ProcessHandle.current().info().command();
            String classPath = System.getProperty("java.class.path", "");
            if (java.isEmpty() || classPath.isBlank() || !onClassPath(classPath)) {
                return List.of();
            }
            List<String> cmd = new ArrayList<>();
            cmd.add(windowless(java.get()));
            cmd.addAll(ManagementFactory.getRuntimeMXBean().getInputArguments());
            cmd.add("-cp");
            cmd.add(classPath);
            cmd.add(KNOT);
            cmd.addAll(List.of(FabricLoader.getInstance().getLaunchArguments(false)));
            return cmd;
        } catch (Throwable t) {
            LOG.info("Cannot rebuild the launch command: {}", t.toString());
            return List.of();
        }
    }

    /** True when the jar or folder Knot was loaded from is one of the class path's entries. */
    private static boolean onClassPath(String classPath) {
        try {
            Class<?> knot = ClassLoader.getSystemClassLoader().loadClass(KNOT);
            if (knot.getProtectionDomain().getCodeSource() == null) {
                return false;
            }
            Path from = Path.of(knot.getProtectionDomain().getCodeSource().getLocation().toURI())
                    .toAbsolutePath().normalize();
            for (String entry : classPath.split(java.io.File.pathSeparator)) {
                if (!entry.isBlank() && Path.of(entry).toAbsolutePath().normalize().equals(from)) {
                    return true;
                }
            }
        } catch (Exception | LinkageError e) {
            return false;
        }
        return false;
    }

    /** java.exe opens a console window beside the game on Windows; javaw.exe beside it does not. */
    private static String windowless(String java) {
        Path p = Path.of(java);
        String name = p.getFileName() == null ? "" : p.getFileName().toString();
        if (name.equalsIgnoreCase("java.exe")) {
            Path w = p.resolveSibling("javaw.exe");
            if (Files.isRegularFile(w)) {
                return w.toString();
            }
        }
        return java;
    }

    /**
     * Starts UpdateHelper from the copy of this jar with the same Java, hands it the plan and
     * waits until it says it has it. Its output goes to helper.log rather than a pipe, which would
     * break once the game is gone.
     */
    private static boolean startHelper(Path helperJar, Properties plan, Path ready, Path log) {
        Process helper = null;
        try {
            String java = windowless(ProcessHandle.current().info().command()
                    .orElse(Path.of(System.getProperty("java.home"), "bin", "java").toString()));
            helper = new ProcessBuilder(java, "-cp", helperJar.toString(), UpdateHelper.class.getName())
                    .redirectErrorStream(true)
                    .redirectOutput(log.toFile())
                    .start();
            try (Writer w = new OutputStreamWriter(helper.getOutputStream(), StandardCharsets.UTF_8)) {
                plan.store(w, null);
            }
            long until = System.currentTimeMillis() + HELPER_READY_MS;
            while (System.currentTimeMillis() < until) {
                if (Files.exists(ready)) {
                    return true;
                }
                if (!helper.isAlive()) {
                    return false;
                }
                Thread.sleep(50L);
            }
            helper.destroy();
            return false;
        } catch (IOException | RuntimeException e) {
            LOG.warn("Cannot start the update helper: {}", e.toString());
            if (helper != null) {
                helper.destroy();
            }
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (helper != null) {
                helper.destroy();
            }
            return false;
        }
    }

    /** True while the helper whose process number is in helper.pid is still running. */
    static boolean helperRunning(Path work) {
        try {
            Path pid = work.resolve(UpdateHelper.PID_FILE);
            if (!Files.isRegularFile(pid)) {
                return false;
            }
            long n = Long.parseLong(Files.readString(pid, StandardCharsets.UTF_8).trim());
            java.time.Instant written = Files.getLastModifiedTime(pid).toInstant();
            // Started before the file was written: after a reboot the number can belong to some
            // other program, which would otherwise hold off every update while it runs.
            return ProcessHandle.of(n).filter(ProcessHandle::isAlive)
                    .map(h -> h.info().startInstant().map(s -> !s.isAfter(written.plusSeconds(2))).orElse(true))
                    .orElse(false);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /**
     * What an earlier update left: helper copies, an unfinished download and, above all, a
     * relaunch argument file, which holds the login token if a relaunch stopped half way.
     */
    private static void cleanUp(Path work) {
        if (!Files.isDirectory(work)) {
            return;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(work)) {
            for (Path f : files) {
                String n = f.getFileName().toString();
                if (n.endsWith(".part") || (n.startsWith("helper-") && n.endsWith(".jar"))
                        || n.equals("relaunch.args") || n.equals("helper.ready")
                        || n.equals(UpdateHelper.PID_FILE)) {
                    try {
                        Files.deleteIfExists(f);
                    } catch (IOException e) {
                        // Still held by a helper that is finishing; next launch takes it.
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {
        }
    }
}
