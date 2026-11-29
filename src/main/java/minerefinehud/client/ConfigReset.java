package minerefinehud.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The Extras tab's "Reset config": config.json is deleted the next time the game starts, before
 * it is read, so the mod starts as on a fresh install. Not deleted at the click, because the
 * running mod saves its learned state all the time and would write the old file straight back.
 * Prices and boss timers are their own files and stay.
 */
public final class ConfigReset {

    /** Left in the config folder by the button; its being there is the whole message. */
    static final String MARKER = "reset-config-on-launch";

    private ConfigReset() {
    }

    public static boolean marked(Path dir) {
        try {
            return dir != null && Files.exists(dir.resolve(MARKER));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Asks for the reset at the next launch, or takes the request back.
     *
     * @return whether it is asked for now, as it turned out
     */
    public static boolean mark(Path dir, boolean on) {
        if (dir == null) {
            return false;
        }
        try {
            Path marker = dir.resolve(MARKER);
            if (on) {
                Files.createDirectories(dir);
                if (!Files.exists(marker)) {
                    Files.createFile(marker);
                }
            } else {
                Files.deleteIfExists(marker);
            }
        } catch (IOException | RuntimeException e) {
            // Could not write to the config folder: say what is true, nothing was asked for.
        }
        return marked(dir);
    }

    /**
     * At launch, before the config is loaded: deletes config.json if a reset was asked for.
     * A copy is kept beside it, named for when, so a second reset never writes over the first's.
     *
     * @return true when the config was reset
     */
    public static boolean applyAtLaunch(Path dir) {
        if (!marked(dir)) {
            return false;
        }
        Path config = dir.resolve("config.json");
        try {
            // The request first: left behind, it would reset every launch from now on.
            Files.delete(dir.resolve(MARKER));
        } catch (IOException | RuntimeException e) {
            return false;
        }
        try {
            if (!Files.exists(config)) {
                return true;
            }
            String when = java.time.LocalDateTime.now()
                    .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
            Files.move(config, dir.resolve("config.json.before-reset-" + when));
            return true;
        } catch (IOException | RuntimeException e) {
            // No copy could be made (a locked file, a name taken): the reset was still asked for.
            try {
                Files.deleteIfExists(config);
                return true;
            } catch (IOException | RuntimeException again) {
                return false;
            }
        }
    }
}
