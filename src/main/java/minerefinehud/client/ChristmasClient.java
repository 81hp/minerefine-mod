package minerefinehud.client;

import minerefinehud.christmas.ChristmasText;
import minerefinehud.christmas.Rates;
import minerefinehud.hud.ChristmasHud;
import minerefinehud.hud.HudModel;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Christmas event's logs and stars per hour, read from the sidebar. The thinking is in
 * {@link ChristmasText}, {@link Rates} and {@link ChristmasHud}; this only feeds them the sidebar
 * and says when the player is in the Christmas area.
 */
final class ChristmasClient {

    private static final Set<String> LOGS = Set.copyOf(ChristmasText.LOGS);
    private static final Set<String> STARS = Set.of(ChristmasText.STARS);

    /** A sidebar that redraws for a moment does not count as leaving the area. */
    private static final long GRACE_MS = 3_000L;
    /** The sidebar is read twice a second, not every tick, like the Halloween panels did. */
    private static final long READ_EVERY_MS = 500L;
    /** The panel's figures are worked out once a second, not every frame. */
    private static final long FIGURES_EVERY_MS = 1_000L;

    private final ModConfig config;
    private final Rates rates = new Rates();
    /** When the Christmas sidebar was last seen; 0 for not since joining. */
    private long lastSeenAt;
    private boolean inChristmas;
    private long lastReadAt;
    private List<HudModel.Line> cached = List.of();
    private long cachedAt;
    /** The settings the cached lines were made with, so a change shows at once. */
    private String cachedFor = "";

    ChristmasClient(ModConfig config) {
        this.config = config;
    }

    void register() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    /** A new server or a relog: whatever changed while away is not chopped here. */
    void onJoin() {
        leave();
    }

    private void tick(Minecraft client) {
        long now = System.currentTimeMillis();
        // Read with the panel off too: mining detection must know the player is chopping logs here,
        // not mining a mine (birch logs were learned as "harmonizer gem-ulet").
        if (client == null || client.player == null || !ServerCheck.active(config)) {
            leave();
            rates.tick(now, false);
            return;
        }
        if (now - lastReadAt < READ_EVERY_MS && now >= lastReadAt) {
            return;
        }
        lastReadAt = now;
        ChristmasText.Sidebar sidebar = ChristmasText.sidebar(SidebarReader.sidebarLines(client));
        if (sidebar.christmas()) {
            lastSeenAt = now;
            inChristmas = true;
        } else if (inChristmas && now - lastSeenAt > GRACE_MS) {
            leave();
        }
        rates.tick(now, inChristmas);
        if (sidebar.christmas()) {
            rates.retainBaselines(sidebar.balances().keySet());
            for (Map.Entry<String, Double> b : sidebar.balances().entrySet()) {
                rates.observe(b.getKey(), b.getValue());
            }
        }
    }

    private void leave() {
        if (inChristmas || lastSeenAt != 0L) {
            rates.forgetBaselines();
        }
        inChristmas = false;
        lastSeenAt = 0L;
    }

    /** Whether the player is in the Christmas area now, whether or not the panel is on. */
    boolean inArea() {
        return inChristmas;
    }

    /** Lines for the live HUD: empty outside the Christmas area or with the panel off. */
    List<HudModel.Line> panel() {
        if (!config.christmasEnabled || !inChristmas) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        String settings = config.xmasRateMinutes + "|" + config.xmasLogRate + "|" + config.xmasStarRate;
        if (cached.isEmpty() || now - cachedAt >= FIGURES_EVERY_MS || now < cachedAt || !settings.equals(cachedFor)) {
            cached = preview();
            cachedAt = now;
            cachedFor = settings;
        }
        return cached;
    }

    /** The panel as it is now, also outside the area, for the move screen. */
    List<HudModel.Line> preview() {
        long window = config.xmasRateMinutes * 60_000L;
        return ChristmasHud.panel(new ChristmasHud.Figures(
                rates.perHour(LOGS, window), rates.session(LOGS),
                rates.perHour(STARS, window), rates.session(STARS),
                config.xmasLogRate, config.xmasStarRate));
    }

    /** Example rows for the Panels tab. */
    static List<HudModel.Line> sample() {
        return ChristmasHud.panel(new ChristmasHud.Figures(4_820.0, 13_400.0, 312.6, 868.4, true, true));
    }

    void resetRates() {
        rates.reset();
        cached = List.of();
    }

    /** For /mrhud debug. */
    List<String> debugLines() {
        List<String> out = new ArrayList<>();
        long window = config.xmasRateMinutes * 60_000L;
        out.add(" christmas: " + (inChristmas ? "in the area" : "not in the area") + (config.christmasEnabled ? "" : " (panel off)")
                + ", " + (rates.activeMs() / 1000L) + "s measured, logs " + Math.round(rates.perHour(LOGS, window))
                + "/h (+" + Math.round(rates.session(LOGS)) + "), stars "
                + String.format(java.util.Locale.ROOT, "%.1f", rates.perHour(STARS, window))
                + "/h (+" + String.format(java.util.Locale.ROOT, "%.2f", rates.session(STARS)) + ")");
        return out;
    }
}
