package minerefinehud;

import minerefinehud.christmas.ChristmasText;
import minerefinehud.christmas.Rates;
import minerefinehud.hud.ChristmasHud;
import minerefinehud.hud.HudModel;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** The Christmas event's sidebar, logs and stars per hour, and its panel. */
public final class ChristmasTests {

    private static int passed = 0;
    private static int failed = 0;

    private static final Set<String> LOGS = Set.copyOf(ChristmasText.LOGS);
    private static final Set<String> STARS = Set.of(ChristmasText.STARS);

    /** The sidebar from the player's screenshot, 2026-12-06, as the scoreboard hands it over. */
    private static final List<String> SIDEBAR = List.of(
            "ᴍɪɴᴇʀᴇғɪɴᴇ",
            "✱ CHRISTMAS",
            "[item/oak_log] Oak 339.39K",
            "[item/birch_log] Birch 15.37K",
            "Stars 641.85",
            "Next: Birch Axe VII",
            "[item/birch_log] 15.37K/150K Birch Logs",
            "ᴍɪɴᴇʀᴇғɪɴᴇ.ᴍɪɴᴇʜᴜᴛ.ɢɢ");

    public static void main(String[] args) {
        sidebar();
        rates();
        panel();

        System.out.println();
        System.out.println("passed: " + passed + "   failed: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void sidebar() {
        ChristmasText.Sidebar s = ChristmasText.sidebar(SIDEBAR);
        yes("sidebar: is Christmas", s.christmas());
        eq("sidebar: oak", 339_390.0, s.balances().get("Oak"));
        eq("sidebar: birch", 15_370.0, s.balances().get("Birch"));
        eq("sidebar: stars", 641.85, s.balances().get("Stars"));
        eq("sidebar: only the three rows, not the axe or the cost line", 3, s.balances().size());

        ChristmasText.Sidebar dark = ChristmasText.sidebar(List.of("CHRISTMAS", "Dark Oak 1.2K", "Acacia 900"));
        eq("sidebar: dark oak is its own row", 1_200.0, dark.balances().get("Dark Oak"));
        yes("sidebar: dark oak is not oak", !dark.balances().containsKey("Oak"));
        eq("sidebar: acacia", 900.0, dark.balances().get("Acacia"));

        ChristmasText.Sidebar colours = ChristmasText.sidebar(List.of("§c§l✱ CHRISTMAS", "§6Oak §f12,345", "§eStars §f1.5K"));
        eq("sidebar: colour codes and commas", 12_345.0, colours.balances().get("Oak"));
        eq("sidebar: stars with K", 1_500.0, colours.balances().get("Stars"));

        eq("sidebar: Q", 1.2e15, ChristmasText.sidebar(List.of("CHRISTMAS", "Oak 1.2Q")).balances().get("Oak"));

        ChristmasText.Sidebar noHeading = ChristmasText.sidebar(List.of("Oak 10", "Stars 2.5"));
        yes("sidebar: stars beside logs is Christmas without the heading", noHeading.christmas());

        ChristmasText.Sidebar mine = ChristmasText.sidebar(List.of("ᴍɪɴᴇʀᴇғɪɴᴇ", "Shale 36.4B", "Oak 10"));
        yes("sidebar: a mine sidebar is not Christmas", !mine.christmas() && mine.balances().isEmpty());
        yes("sidebar: empty", !ChristmasText.sidebar(List.of()).christmas());
        yes("sidebar: null", !ChristmasText.sidebar(null).christmas());
    }

    private static void rates() {
        Rates r = new Rates();
        long t = 1_000_000L;
        r.tick(t, true);
        r.observe("Oak", 339_390.0);
        r.observe("Stars", 641.85);
        eq("rates: first reading is only the baseline", 0.0, r.session(LOGS));

        // Two minutes of chopping: oak up 100, birch appears then rises 50, stars up 8.
        r.observe("Birch", 15_370.0);
        for (int s = 1; s <= 120; s++) {
            r.tick(t + s * 1_000L, true);
        }
        r.observe("Oak", 339_490.0);
        r.observe("Birch", 15_420.0);
        r.observe("Stars", 649.85);
        eq("rates: logs summed over kinds", 150.0, r.session(LOGS));
        near("rates: stars this session", 8.0, r.session(STARS));
        near("rates: logs per hour", 150.0 * 30.0, r.perHour(LOGS, 10 * 60_000L));
        near("rates: stars per hour", 8.0 * 30.0, r.perHour(STARS, 10 * 60_000L));

        // Buying with stars and upgrading the axe with birch: nothing goes down.
        double logsRate = r.perHour(LOGS, 10 * 60_000L);
        double starsRate = r.perHour(STARS, 10 * 60_000L);
        r.observe("Stars", 149.85);
        r.observe("Birch", 420.0);
        near("rates: buying does not lower stars/h", starsRate, r.perHour(STARS, 10 * 60_000L));
        near("rates: spending logs does not lower logs/h", logsRate, r.perHour(LOGS, 10 * 60_000L));
        near("rates: session stars stay", 8.0, r.session(STARS));
        r.observe("Stars", 150.65);
        near("rates: the next gain counts from the lower balance", 8.8, r.session(STARS));

        // Away from the area: time does not count and the first reading back is a baseline.
        r.forgetBaselines();
        long away = r.activeMs();
        r.tick(t + 500_000L, false);
        r.tick(t + 600_000L, false);
        eq("rates: time away does not count", away, r.activeMs());
        r.observe("Oak", 400_000.0);
        eq("rates: logs got elsewhere do not count", 150.0, r.session(LOGS));

        Rates fresh = new Rates();
        fresh.tick(0L, true);
        fresh.tick(30_000L, true);
        yes("rates: nothing shown in the first minute", Double.isNaN(fresh.perHour(LOGS, 600_000L)));

        Rates gap = new Rates();
        gap.tick(0L, true);
        gap.tick(3_600_000L, true);
        eq("rates: a frozen game is not play", 5_000L, gap.activeMs());

        // A row that goes (spent to 0 and hidden) and comes back starts from what it shows then.
        Rates hidden = new Rates();
        hidden.tick(0L, true);
        hidden.observe("Birch", 150_000.0);
        hidden.retainBaselines(Set.of("Oak", "Stars"));
        hidden.observe("Birch", 20.0);
        hidden.observe("Birch", 170.0);
        eq("rates: a row that came back counts from its new figure", 150.0, hidden.session(LOGS));
        hidden.retainBaselines(Set.of("Birch"));
        hidden.observe("Birch", 180.0);
        eq("rates: a row still there keeps its baseline", 160.0, hidden.session(LOGS));

        r.reset();
        eq("rates: reset", 0.0, r.session(LOGS) + r.session(STARS));
    }

    private static void panel() {
        List<HudModel.Line> lines = ChristmasHud.panel(
                new ChristmasHud.Figures(4_820.0, 13_400.0, 312.6, 868.4, true, true));
        yes("panel: header", lines.get(0).text().equals("Christmas"));
        yes("panel: logs/h", lines.stream().anyMatch(l -> l.text().startsWith("Logs/h 4.8k")));
        yes("panel: stars/h", lines.stream().anyMatch(l -> l.text().startsWith("Stars/h 312.6")));
        yes("panel: session", lines.stream().anyMatch(l -> l.text().contains("+13.4k")));

        List<HudModel.Line> waiting = ChristmasHud.panel(
                new ChristmasHud.Figures(Double.NaN, 0.0, Double.NaN, 0.0, true, true));
        yes("panel: waiting", waiting.stream().anyMatch(l -> l.text().equals("Logs/h …")));

        List<HudModel.Line> onlyStars = ChristmasHud.panel(
                new ChristmasHud.Figures(1.0, 1.0, 2.0, 2.0, false, true));
        yes("panel: logs row off", onlyStars.stream().noneMatch(l -> l.text().startsWith("Logs/h")));
        yes("panel: both off says so", ChristmasHud.panel(
                new ChristmasHud.Figures(1.0, 1.0, 2.0, 2.0, false, false)).size() == 2);
    }

    // ------------------------------------------------------------ helpers

    private static void yes(String name, boolean ok) {
        record(name, ok, "");
    }

    private static void eq(String name, Object expected, Object actual) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        record(name, ok, "expected " + expected + ", got " + actual);
    }

    private static void near(String name, double expected, double actual) {
        record(name, Math.abs(expected - actual) < 1e-6 * Math.max(1.0, Math.abs(expected)),
                "expected " + expected + ", got " + actual);
    }

    private static void record(String name, boolean ok, String detail) {
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL " + name + (detail.isEmpty() ? "" : ": " + detail));
        }
    }
}
