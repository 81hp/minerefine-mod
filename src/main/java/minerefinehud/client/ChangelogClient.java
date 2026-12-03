package minerefinehud.client;

import minerefinehud.update.Release;
import minerefinehud.update.ReleasePicker;
import minerefinehud.update.UpdateState;
import minerefinehud.update.Version;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntSupplier;

/**
 * Opens the changelog once on the title screen, the first time the game runs a new version of the
 * mod, however it got there (the updater or a jar swapped by hand). It lists every release since
 * the version that ran before, newest first, read from GitHub.
 *
 * The version is only marked as seen once the notes were read: offline, the changelog waits for
 * the next launch instead of being skipped.
 */
public final class ChangelogClient {

    private final Path stateFile;
    private final IntSupplier accent;
    private Version current;
    private boolean done;
    private CompletableFuture<List<Release>> pending;
    /** The main menu that was showing when the notes were asked for. */
    private Screen menu;

    public ChangelogClient(Path configDir, IntSupplier accent) {
        this.stateFile = configDir.resolve("update-state.properties");
        this.accent = accent;
    }

    public void register() {
        FabricLoader loader = FabricLoader.getInstance();
        // The game tests start from the title screen and must not find a window in the way.
        if (loader.isDevelopmentEnvironment() && !Boolean.getBoolean("minerefine.changelog.inDev")) {
            return;
        }
        Optional<Version> running = loader.getModContainer(MinerefineHudClient.MOD_ID)
                .flatMap(m -> Version.parse(m.getMetadata().getVersion().getFriendlyString()));
        if (running.isEmpty()) {
            return;
        }
        current = running.get();
        if (UpdateState.load(stateFile).last().filter(current::equals).isPresent()) {
            return;
        }
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    /**
     * The vanilla title screen, or a main menu that replaces it: Lunar Client and menu mods put
     * their own screen there. Out of a world, a screen that is not Minecraft's own is taken for
     * one; Minecraft's other screens out of a world (connecting, loading, options) are not.
     */
    // UNVERIFIED: Lunar's main menu class, checked by this rule rather than by name.
    static boolean mainMenu(Minecraft client, Screen screen) {
        if (screen instanceof TitleScreen) {
            return true;
        }
        return screen != null && client.level == null && !(screen instanceof ChangelogScreen)
                && !screen.getClass().getName().startsWith("net.minecraft.");
    }

    private void tick(Minecraft client) {
        if (done) {
            return;
        }
        Screen screen = Compat.screen(client);
        if (!mainMenu(client, screen)) {
            return;
        }
        if (pending == null) {
            menu = screen;
            pending = GitHubReleases.fetchAsync(Duration.ofSeconds(10), GitHubReleases.FOR_CHANGELOG);
            return;
        }
        // Over the menu that was up when the notes were asked for, or the vanilla title screen:
        // not over a screen opened since (Lunar's own "connecting" screen is not Minecraft's
        // either), which the game would replace before the notes were read.
        if (!pending.isDone() || (screen != menu && !(screen instanceof TitleScreen))) {
            return;
        }
        done = true;
        List<Release> releases;
        try {
            releases = pending.join();
        } catch (RuntimeException e) {
            // Offline or GitHub down: shown on a later launch instead.
            return;
        }
        // Only once the running version's release is there to read: a build not on GitHub yet (or
        // a list cut short) is shown on a later launch instead of being marked as seen.
        boolean listed = releases.stream().anyMatch(r -> r.published()
                && Version.parse(r.tag()).filter(current::equals).isPresent());
        if (!listed) {
            return;
        }
        List<ReleasePicker.Notes> notes = ReleasePicker.changelog(releases, UpdateState.load(stateFile).last(), current)
                .stream()
                .filter(n -> !n.lines().isEmpty())
                .toList();
        if (notes.isEmpty()) {
            markSeen();
            return;
        }
        // Seen once closed: replaced by something else first, it is shown again next launch.
        Compat.setScreen(client, new ChangelogScreen(screen, notes, accent.getAsInt(), this::markSeen));
    }

    private void markSeen() {
        // Loaded again rather than kept: the updater may have written its own fields since.
        UpdateState state = UpdateState.load(stateFile);
        state.lastVersion = current.toString();
        state.save(stateFile);
    }
}
