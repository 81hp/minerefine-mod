package minerefinehud.update;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/**
 * The small program that finishes an update once Minecraft has closed: Windows will not let a jar
 * be replaced while the game that loaded it is running. client/AutoUpdater starts it from a copy
 * of the mod's jar (so the jar being replaced is not held open by this program either), passes
 * the plan on standard input and closes the game.
 *
 * Then it waits for the game to be gone, moves the old jar aside, puts the new one in its place
 * (or the old one back if that fails), and starts Minecraft again with the command it was
 * started with. Where that is not possible, or the restarted game ends within seconds, it says
 * so in a small window and asks the player to start the game again.
 *
 * No Minecraft, Fabric or Gson in here: only the JDK is on this program's class path.
 */
public final class UpdateHelper {

    /** How long the game gets to close after starting this. It is closing itself, so this is generous. */
    static final long GAME_EXIT_WAIT_MS = 120_000L;
    /** How long a jar may stay locked after the game closed (a virus scanner reading it). */
    static final long LOCK_RETRY_MS = 20_000L;
    /** A restarted game still running after this long counts as started. */
    static final long STARTED_AFTER_MS = 20_000L;
    /** Long enough for the java launcher to have read the argument file on a slow PC. */
    static final long ARGS_READ_MS = 3_000L;

    private UpdateHelper() {
    }

    /** Holds this helper's process number while it runs, in the update folder. */
    public static final String PID_FILE = "helper.pid";
    private static Path pidFile;

    /** Set once the game was told it may close: from then on a failure has to be said in a window. */
    private static boolean gameClosing;

    public static void main(String[] args) {
        int code = 0;
        try {
            code = run();
        } catch (Throwable t) {
            log("helper failed: " + t);
            t.printStackTrace(System.out);
            code = 1;
            if (gameClosing) {
                tell("MineRefine HUD", "MineRefine HUD could not finish updating.\n\n"
                        + "Start Minecraft again from your launcher.");
            }
        }
        if (pidFile != null) {
            quietDelete(pidFile);
        }
        System.out.flush();
        // Swing's threads, if a window was shown, would keep this alive.
        System.exit(code);
    }

    private static int run() throws IOException, InterruptedException {
        Properties p = new Properties();
        p.load(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        // Everything read and checked before the game is told it may close: a plan this cannot
        // carry out must leave the game starting as normal, not closed with nothing said.
        Path ready = path(p, "ready");
        String version = p.getProperty("version", "?");
        Path oldJar = path(p, "oldJar");
        Path newJar = path(p, "newJar");
        Path target = path(p, "targetJar");
        Path backup = path(p, "backupJar");
        Path argFile = path(p, "argFile");
        Path relaunchLog = path(p, "relaunchLog");
        List<String> command = command(p);
        long pid = Long.parseLong(p.getProperty("pid", "-1"));
        // The game keeps running and the jar is swapped when the player quits, for the next launch.
        boolean onExit = Boolean.parseBoolean(p.getProperty("onExit", "false"));
        boolean lastTry = Boolean.parseBoolean(p.getProperty("lastTry", "false"));
        // Held from here: a number alone could name another program once the game has ended.
        Optional<ProcessHandle> game = pid > 0 ? ProcessHandle.of(pid) : Optional.empty();
        log("updating " + oldJar.getFileName() + " to " + target.getFileName() + ", relaunch: "
                + (command.isEmpty() ? "no" : "yes"));

        // Beside the ready file: a game started meanwhile sees this one is still at work.
        pidFile = ready.resolveSibling(PID_FILE);
        // Whole or not at all: a game reading it half written would take this helper for gone.
        Path pidPart = pidFile.resolveSibling(PID_FILE + ".tmp");
        Files.writeString(pidPart, Long.toString(ProcessHandle.current().pid()), StandardCharsets.UTF_8);
        try {
            Files.move(pidPart, pidFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(pidPart, pidFile, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.writeString(ready, "ok", StandardCharsets.UTF_8);
        if (onExit) {
            // However long the player plays. Nothing to say afterwards: the player closed the game,
            // and the next launch shows the changelog (or tries again if the jar could not go in).
            if (game.isEmpty()) {
                // Without the game's handle there is no telling when it has closed; swapping now
                // would pull the jar out from under a running game on Linux and macOS.
                log("cannot follow the game, nothing changed");
                quietDelete(newJar);
                return 1;
            }
            game.get().onExit().join();
            boolean updated = swap(oldJar, newJar, target, backup, LOCK_RETRY_MS);
            log(updated ? "jar replaced after the game closed" : "jar not replaced, old one kept");
            return updated ? 0 : 1;
        }
        gameClosing = true;

        boolean closed = waitForExit(game, GAME_EXIT_WAIT_MS);
        if (!closed) {
            // Closing stopped in a shutdown hook. The game window never opened (this was before
            // it), so the player is left with nothing on screen unless this says so.
            log("the game did not close, nothing changed");
            quietDelete(newJar);
            tell("MineRefine HUD", "MineRefine HUD could not be updated to " + version
                    + ".\n\nStart Minecraft again from your launcher.");
            return 1;
        }
        boolean updated = swap(oldJar, newJar, target, backup, LOCK_RETRY_MS);
        log(updated ? "jar replaced" : "jar not replaced, old one kept");

        String title = "MineRefine HUD";
        if (!command.isEmpty() && relaunch(command, argFile, relaunchLog, p.getProperty("dir"))) {
            log("game restarted");
            return 0;
        }
        tell(title, updated
                ? "MineRefine HUD was updated to " + version + ".\n\nStart Minecraft again from your launcher."
                : "MineRefine HUD could not be updated to " + version + ", the version you had is still "
                + "installed.\n\nStart Minecraft again from your launcher. " + (lastTry
                ? "This was the last try for this version: download it from GitHub by hand to update."
                : "The update is tried again in half an hour."));
        return updated ? 0 : 1;
    }

    /** The relaunch command: the Java program first, then its arguments. Empty when there is none. */
    static List<String> command(Properties p) {
        List<String> out = new ArrayList<>();
        int n;
        try {
            n = Integer.parseInt(p.getProperty("cmd.count", "0"));
        } catch (NumberFormatException e) {
            return out;
        }
        for (int i = 0; i < n; i++) {
            String a = p.getProperty("cmd." + i);
            if (a == null) {
                return new ArrayList<>();
            }
            out.add(a);
        }
        return out;
    }

    private static Path path(Properties p, String key) {
        String v = p.getProperty(key);
        if (v == null || v.isBlank()) {
            throw new IllegalArgumentException("plan has no " + key);
        }
        return Path.of(v);
    }

    static boolean waitForExit(Optional<ProcessHandle> game, long timeoutMs) throws InterruptedException {
        if (game.isEmpty()) {
            return true;
        }
        try {
            game.get().onExit().get(timeoutMs, TimeUnit.MILLISECONDS);
            return true;
        } catch (java.util.concurrent.TimeoutException e) {
            return !game.get().isAlive();
        } catch (java.util.concurrent.ExecutionException e) {
            return !game.get().isAlive();
        }
    }

    /**
     * Puts {@code newJar} at {@code target} in place of {@code oldJar}. The old jar is moved to
     * {@code backup} first and moved back if the new one cannot be put in, so the mods folder
     * ends with exactly one of the two, never neither.
     *
     * @return true when the new jar is in place
     */
    static boolean swap(Path oldJar, Path newJar, Path target, Path backup, long retryMs)
            throws InterruptedException {
        if (!Files.isRegularFile(newJar)) {
            log("downloaded jar is missing");
            return false;
        }
        if (!retry(() -> Files.move(oldJar, backup, StandardCopyOption.REPLACE_EXISTING), retryMs)) {
            log("old jar is still locked");
            quietDelete(newJar);
            return false;
        }
        if (!retry(() -> moveInto(newJar, target), retryMs)) {
            log("could not put the new jar in, restoring the old one");
            quietDelete(newJar);
            if (!retry(() -> Files.move(backup, oldJar, StandardCopyOption.REPLACE_EXISTING), retryMs)) {
                log("could not restore the old jar, it is at " + backup);
            }
            return false;
        }
        quietDelete(backup);
        return true;
    }

    /**
     * Moves within one drive in one step. Across drives (a config folder elsewhere than the mods
     * folder) it is copied under a name Fabric does not load, then renamed, so a half copied jar
     * never sits in the mods folder.
     */
    private static void moveInto(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Path part = to.resolveSibling(to.getFileName() + ".part");
            Files.copy(from, part, StandardCopyOption.REPLACE_EXISTING);
            Files.move(part, to, StandardCopyOption.REPLACE_EXISTING);
            quietDelete(from);
        }
    }

    private interface Step {
        void run() throws IOException;
    }

    private static boolean retry(Step step, long forMs) throws InterruptedException {
        long until = System.currentTimeMillis() + forMs;
        while (true) {
            try {
                step.run();
                return true;
            } catch (IOException | RuntimeException e) {
                if (System.currentTimeMillis() >= until) {
                    log("gave up: " + e);
                    return false;
                }
                Thread.sleep(500L);
            }
        }
    }

    private static void quietDelete(Path p) {
        try {
            Files.deleteIfExists(p);
        } catch (IOException | RuntimeException ignored) {
        }
    }

    /** Windows refuses a command line longer than 32767 characters; this leaves room for quoting. */
    public static final int COMMAND_LINE_LIMIT = 30_000;

    /**
     * Starts the game again. Passed as plain arguments where they fit, which keeps any letter in a
     * path (Windows hands them over as Unicode). Only a command too long for Windows (a big class
     * path) goes through an argument file, which the java launcher reads in the system's code page:
     * when an argument cannot be written in it (a folder named in letters it lacks), there is no
     * relaunch and the player is asked to start the game. The file holds the launcher's login
     * token, so it is deleted again once the game has read it.
     *
     * @return true when the game is still running after {@link #STARTED_AFTER_MS}
     */
    static boolean relaunch(List<String> command, Path argFile, Path logFile, String dir) {
        try {
            if (length(command) <= COMMAND_LINE_LIMIT) {
                return started(new ProcessBuilder(command), logFile, dir, null);
            }
            java.nio.charset.Charset codePage = argFileCharset();
            java.nio.charset.CharsetEncoder encoder = codePage.newEncoder();
            for (String a : command) {
                if (!encoder.canEncode(a)) {
                    log("an argument cannot be written in " + codePage + ", no relaunch");
                    return false;
                }
            }
            quietDelete(argFile);
            // Readable by this user only where the file system has owners and modes (Linux, macOS);
            // on Windows the user's own config folder already keeps others out.
            try {
                Files.createFile(argFile, java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                        java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")));
            } catch (UnsupportedOperationException e) {
                Files.createFile(argFile);
            }
            try (Writer w = Files.newBufferedWriter(argFile, codePage)) {
                for (String a : command.subList(1, command.size())) {
                    w.write(quote(a));
                    w.write('\n');
                }
            }
            return started(new ProcessBuilder(command.get(0), "@" + argFile.toAbsolutePath()), logFile, dir,
                    argFile);
        } catch (IOException | RuntimeException e) {
            log("could not restart the game: " + e);
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            quietDelete(argFile);
        }
    }

    private static boolean started(ProcessBuilder pb, Path logFile, String dir, Path argFile)
            throws IOException, InterruptedException {
        pb.redirectErrorStream(true).redirectOutput(logFile.toFile());
        if (dir != null && !dir.isBlank()) {
            pb.directory(Path.of(dir).toFile());
        }
        Process game = pb.start();
        // The java launcher reads the file before the game's own code runs; the login token in
        // it is not left lying about for the rest of the wait.
        boolean ended = game.waitFor(ARGS_READ_MS, TimeUnit.MILLISECONDS);
        if (argFile != null) {
            quietDelete(argFile);
        }
        ended = ended || game.waitFor(STARTED_AFTER_MS - ARGS_READ_MS, TimeUnit.MILLISECONDS);
        if (ended) {
            log("restarted game ended at once, exit code " + game.exitValue());
        }
        return !ended;
    }

    /** Characters in the command line as Windows counts them, with a space between arguments. */
    static int length(List<String> command) {
        int n = 0;
        for (String a : command) {
            n += a.length() + 3;
        }
        return n;
    }

    /** The code page the java launcher reads @files in: the system's own, not UTF-8. */
    static java.nio.charset.Charset argFileCharset() {
        try {
            String jnu = System.getProperty("sun.jnu.encoding");
            if (jnu != null && !jnu.isBlank()) {
                return java.nio.charset.Charset.forName(jnu);
            }
        } catch (RuntimeException ignored) {
            // Unknown name: the platform default below.
        }
        return java.nio.charset.Charset.defaultCharset();
    }

    /**
     * One argument as the java launcher reads it from an @file: in double quotes, with backslash
     * and quote escaped. Every argument is quoted so spaces in paths need no special case.
     */
    static String quote(String arg) {
        StringBuilder b = new StringBuilder(arg.length() + 2).append('"');
        for (int i = 0; i < arg.length(); i++) {
            char c = arg.charAt(i);
            switch (c) {
                case '\\' -> b.append("\\\\");
                case '"' -> b.append("\\\"");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> b.append(c);
            }
        }
        return b.append('"').toString();
    }

    /** A small window on top of everything; on systems without a desktop only the log says it. */
    static void tell(String title, String message) {
        log("telling the player: " + message.replace('\n', ' '));
        try {
            javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName());
        } catch (Throwable ignored) {
            // The default look is fine.
        }
        try {
            javax.swing.JOptionPane pane = new javax.swing.JOptionPane(message,
                    javax.swing.JOptionPane.INFORMATION_MESSAGE);
            javax.swing.JDialog dialog = pane.createDialog(title);
            dialog.setAlwaysOnTop(true);
            dialog.setVisible(true);
            dialog.dispose();
        } catch (Throwable t) {
            log("no window: " + t);
        }
    }

    private static void log(String line) {
        System.out.println("[" + LocalDateTime.now().withNano(0) + "] " + line);
    }
}
