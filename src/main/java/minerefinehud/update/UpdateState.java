package minerefinehud.update;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.Properties;

/**
 * What the updater and the changelog remember between launches, in
 * config/minerefine-hud/update-state.properties. Plain properties rather than config.json: the
 * updater reads it before the game (and Gson's place on the class path) is set up, and a broken
 * file must never stop the game from starting.
 */
public final class UpdateState {

    /**
     * How long an update to one version is not tried again after it was tried. The relaunched game
     * finds the attempt and leaves it; without this, a swap that keeps failing (a jar another
     * program holds open) would close the game on every launch.
     */
    public static final long RETRY_AFTER_MS = 30L * 60L * 1000L;

    /** The mod version the changelog was last shown for (or was current at first launch). */
    public String lastVersion = "";
    /** The version an update was last started for, and when. */
    public String attemptVersion = "";
    public long attemptAt;
    /** How many times in a row an update to attemptVersion was started. */
    public int attempts;

    /**
     * After this many tries at one version the game is no longer closed for it: something keeps
     * the swap from working (a virus scanner, a launcher holding the folder), and closing the game
     * every half hour would only get in the way. A newer release is tried afresh.
     */
    public static final int MAX_ATTEMPTS = 3;

    public static UpdateState load(Path file) {
        UpdateState s = new UpdateState();
        if (!Files.isRegularFile(file)) {
            return s;
        }
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(r);
        } catch (IOException | RuntimeException e) {
            return s;
        }
        s.lastVersion = p.getProperty("lastVersion", "").trim();
        s.attemptVersion = p.getProperty("attemptVersion", "").trim();
        try {
            s.attemptAt = Long.parseLong(p.getProperty("attemptAt", "0").trim());
        } catch (NumberFormatException e) {
            s.attemptAt = 0L;
        }
        try {
            s.attempts = Math.max(0, Integer.parseInt(p.getProperty("attempts", "0").trim()));
        } catch (NumberFormatException e) {
            s.attempts = 0;
        }
        return s;
    }

    /** Written beside and moved over, so a crash half way leaves the old file whole. */
    public boolean save(Path file) {
        Properties p = new Properties();
        p.setProperty("lastVersion", lastVersion == null ? "" : lastVersion);
        p.setProperty("attemptVersion", attemptVersion == null ? "" : attemptVersion);
        p.setProperty("attemptAt", Long.toString(attemptAt));
        p.setProperty("attempts", Integer.toString(attempts));
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                p.store(w, "MineRefine HUD updater. Safe to delete.");
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** False while an update to {@code target} was started less than {@link #RETRY_AFTER_MS} ago. */
    public boolean mayAttempt(Version target, long now) {
        Optional<Version> tried = Version.parse(attemptVersion);
        if (tried.isEmpty() || !tried.get().equals(target)) {
            return true;
        }
        if (attempts >= MAX_ATTEMPTS) {
            return false;
        }
        // A clock set back makes the age negative: treat that as long ago rather than never.
        long age = now - attemptAt;
        return age < 0 || age >= RETRY_AFTER_MS;
    }

    public void attempted(Version target, long now) {
        boolean again = Version.parse(attemptVersion).filter(target::equals).isPresent();
        attempts = again ? attempts + 1 : 1;
        attemptVersion = target.toString();
        attemptAt = now;
    }

    public Optional<Version> last() {
        return Version.parse(lastVersion);
    }
}
