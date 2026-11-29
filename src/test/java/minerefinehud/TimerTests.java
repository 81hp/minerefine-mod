package minerefinehud;

import minerefinehud.boss.BossAlerts;
import minerefinehud.boss.BossIndex;
import minerefinehud.boss.BossTracker;
import minerefinehud.boss.RecurringEvent;
import minerefinehud.hud.HudModel;
import minerefinehud.server.ServerName;

import java.util.List;

/** The Reforger, the boss index and the MineRefine sidebar check, from text seen in game. */
public final class TimerTests {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        mineRefineSidebar();
        reforger();
        reforgerRow();
        bossIndexIsRead();
        bossIndexIntervalsAndWatchList();
        bossIndexFixesTimers();
        indexUpBosses();

        System.out.println();
        System.out.println("passed: " + passed + "   failed: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void mineRefineSidebar() {
        // The sidebar title and address are small capitals, the title's "f" a Cyrillic letter.
        List<String> real = List.of("ᴍɪɴᴇʀᴇғɪɴᴇ", "§b", "| 17,430,000 (ʀᴀɴᴋ #36)§7", "| ⛃ ᴄᴏɪɴѕ: 82.6B§5",
                "ᴍɪɴᴇʀᴇꜰɪɴᴇ.ᴍɪɴᴇʜᴜᴛ.ɢɢ§0");
        check("small-caps title is MineRefine", ServerName.isMineRefine(real.get(0)));
        check("any sidebar line names the server", ServerName.anyMineRefine(real.subList(1, real.size())));
        check("another server's sidebar is not MineRefine", !ServerName.anyMineRefine(List.of("ʜʏᴘɪxᴇʟ", "Coins: 5")));
        check("the plain title too", ServerName.isMineRefine("MINEREFINE"));
    }

    private static void reforger() {
        eq("1h 57m 17s", (3600 + 57 * 60 + 17) * 1000L, RecurringEvent.reforgerCountdown("Time Until Reforger: 1h 57m 17s"));
        eq("5m 37s", (5 * 60 + 37) * 1000L, RecurringEvent.reforgerCountdown("Time Until Reforger: 5m 37s"));
        eq("not the reforger", -1L, RecurringEvent.reforgerCountdown("[★1] VIP someone: Time Until Reforger: 1h"));
        check("arrived, with the leading space", RecurringEvent.reforgerArrived(" The Reforger has arrived to town!"));
        check("departed", RecurringEvent.reforgerDeparted(" The Reforger has departed!"));

        RecurringEvent r = RecurringEvent.reforger();
        long t = 1_000_000_000L;
        eq("unknown at first", RecurringEvent.State.UNKNOWN, r.view(t).state());
        r.startsIn(117 * 60_000L, t);
        eq("exact countdown", 117 * 60_000L, r.view(t).ms());
        check("marked exact", r.view(t).exact());
        long arrive = t + 117 * 60_000L;
        r.started(arrive);
        eq("here", RecurringEvent.State.ACTIVE, r.view(arrive + 60_000L).state());
        r.ended(arrive + 15 * 60_000L);
        RecurringEvent.View after = r.view(arrive + 15 * 60_000L);
        eq("back to waiting", RecurringEvent.State.WAITING, after.state());
        eq("next estimated 3h15m after arriving", 180 * 60_000L, after.ms());
        check("an estimate", !after.exact());
        r.started(arrive + 190 * 60_000L);
        eq("cycle learned from two arrivals", 190 * 60_000L, r.cycleMs());

        // A visit missed while away rolls the estimate on by whole cycles.
        long later = arrive + 190 * 60_000L + 2 * 190 * 60_000L + 10 * 60_000L;
        eq("rolled on", 180 * 60_000L, r.view(later).ms());
        RecurringEvent saved = RecurringEvent.reforger();
        saved.importFrom(r.export());
        eq("state survives a save", r.view(later).ms(), saved.view(later).ms());
        RecurringEvent.Saved bad = new RecurringEvent.Saved();
        bad.cycleMs = 10 * 60_000L;
        RecurringEvent sane = RecurringEvent.reforger();
        sane.importFrom(bad);
        eq("a saved cycle out of range is ignored", 195 * 60_000L, sane.cycleMs());
    }

    private static void reforgerRow() {
        List<HudModel.Line> boss = HudModel.bossPanel(List.of(), HudModel.Options.defaults(),
                List.of(HudModel.reforgerLine(new RecurringEvent.View(RecurringEvent.State.WAITING, 7_037_000L, true))));
        eq("reforger shows without bosses", 2, boss.size());
        eq("reforger row", "Reforger: 1:57:17", boss.get(1).text());
        eq("an estimate is marked", "Reforger: ~1:57:17", HudModel.reforgerLine(
                new RecurringEvent.View(RecurringEvent.State.WAITING, 7_037_000L, false)).text());
    }

    private static void bossIndexIsRead() {
        var zeus = BossIndex.entry("« Zeus »", List.of("Health: 1,250,000❤", "Damage: 500", "Speed: 1", "",
                "Total Loot", "■ 7,500 EXP", "■ 150,000 Coins", "■ 20 Tokens", "",
                "★ Threshold at 5% damage dealt", "↳ 9x Fragments for you", "", "SPAWNED! (43.86% HP)", "",
                "CLICK to view rankings rewards!"));
        check("zeus read", zeus.isPresent());
        eq("zeus name", "Zeus", zeus.get().bossName());
        check("zeus up", zeus.get().alive());

        var endor = BossIndex.entry("« Endor »", List.of("Health: 750,000❤", "Total Loot", "■ 15 Tokens",
                "★ Threshold at 10% damage dealt", "⌚ 9m 40s", "CLICK to view rankings rewards!"));
        eq("endor back in 9m 40s", 580_000L, endor.map(BossIndex.Entry::respawnMs).orElse(-5L));
        // A shop item, as saved in unrecognised-shop-items.txt.
        check("a shop item is no boss", BossIndex.entry("Pumpkin Helmet", List.of("",
                " Protection: +1,500‌⛨", " Fortune: +200‌☘", "", "Cost:", "➼ 250 🍬 Candy ❌",
                "", "1/1 Lifetime Stock", "", "You cannot afford this.")).isEmpty());
    }

    private static void bossIndexIntervalsAndWatchList() {
        long s = 1_000L;
        long m = 60_000L;
        eq("1s", java.util.OptionalLong.of(s), minerefinehud.boss.Interval.parse("1s"));
        eq("1 second", java.util.OptionalLong.of(s), minerefinehud.boss.Interval.parse("1 second"));
        eq("90 secs", java.util.OptionalLong.of(90 * s), minerefinehud.boss.Interval.parse("90 secs"));
        eq("5m", java.util.OptionalLong.of(5 * m), minerefinehud.boss.Interval.parse("5m"));
        eq("5 Minutes", java.util.OptionalLong.of(5 * m), minerefinehud.boss.Interval.parse(" 5 Minutes "));
        eq("5min", java.util.OptionalLong.of(5 * m), minerefinehud.boss.Interval.parse("5min"));
        eq("2 hours", java.util.OptionalLong.of(120 * m), minerefinehud.boss.Interval.parse("2 hours"));
        eq("1h30m", java.util.OptionalLong.of(90 * m), minerefinehud.boss.Interval.parse("1h30m"));
        eq("1 hour and 30 minutes", java.util.OptionalLong.of(90 * m),
                minerefinehud.boss.Interval.parse("1 hour and 30 minutes"));
        eq("1h, 2m, 3s", java.util.OptionalLong.of(3600 * s + 123 * s), minerefinehud.boss.Interval.parse("1h, 2m, 3s"));
        eq("1.5h", java.util.OptionalLong.of(90 * m), minerefinehud.boss.Interval.parse("1.5h"));
        eq("a plain number is seconds", java.util.OptionalLong.of(45 * s), minerefinehud.boss.Interval.parse("45"));
        eq("half-typed is nothing", java.util.OptionalLong.empty(), minerefinehud.boss.Interval.parse("5 mi"));
        eq("words are nothing", java.util.OptionalLong.empty(), minerefinehud.boss.Interval.parse("soon"));
        eq("milliseconds are not minutes", java.util.OptionalLong.empty(), minerefinehud.boss.Interval.parse("5ms"));
        eq("empty is nothing", java.util.OptionalLong.empty(), minerefinehud.boss.Interval.parse(""));
        eq("5m back", "5m", minerefinehud.boss.Interval.format(5 * m));
        eq("1h 30m back", "1h 30m", minerefinehud.boss.Interval.format(90 * m));
        eq("45s back", "45s", minerefinehud.boss.Interval.format(45 * s));
        for (long v : new long[] { 30 * s, 125 * s, 90 * m, 3 * 3_600_000L + 5 * s }) {
            eq("reads its own " + v, java.util.OptionalLong.of(v),
                    minerefinehud.boss.Interval.parse(minerefinehud.boss.Interval.format(v)));
        }

        BossTracker t = new BossTracker();
        t.onSpawned("Zeus", 0L);
        t.onSpawned("Guardian 'o Toole", 0L);
        t.onSpawned("Endor", 0L);
        var views = t.views(1_000L);
        var picked = minerefinehud.boss.BossWorlds.watching(views, List.of("zeus", "Guardian o' Toole"));
        eq("only the picked bosses", 2, picked.size());
        check("spelling and case do not matter", picked.stream().anyMatch(v -> v.displayName().startsWith("Guardian")));
        check("an unpicked boss is left out", picked.stream().noneMatch(v -> v.displayName().equals("Endor")));
    }

    private static void bossIndexFixesTimers() {
        BossTracker tracker = new BossTracker();
        long t = 10_000_000L;
        // Never seen: the index gives the timer outright, trusted enough for the reminder.
        tracker.onIndexRespawnIn("Endor", 580_000L, t);
        BossTracker.BossView v = tracker.view("Endor", t).orElseThrow();
        eq("eta from the index", 580_000L, v.etaMs().orElse(-1));
        check("exact enough for the reminder", v.intervalConfident());
        check("re-reading the same timer changes nothing", !tracker.onIndexRespawnIn("Endor", 579_500L, t + 500L));
        BossAlerts alerts = new BossAlerts();
        long due = t + 575_000L;
        eq("reminder rings", 1, alerts.newlyDue(tracker.views(due), due, 10_000L).size());
        tracker.onIndexRespawnIn("Endor", 4_000L, due + 1_000L);
        eq("not again for the same respawn", 0, alerts.newlyDue(tracker.views(due + 1_000L), due + 1_000L, 10_000L).size());

        // A watched kill plus the index's timer is a real interval.
        BossTracker watched = new BossTracker();
        watched.onSlain("Zeus", t);
        watched.onIndexRespawnIn("Zeus", 120_000L, t + 60_000L);
        BossTracker.BossView z = watched.view("Zeus", t + 60_000L).orElseThrow();
        eq("interval learned", 180_000L, z.intervalMs().orElse(-1));
        watched.onSpawned("Zeus", t + 180_000L);
        eq("the spawn does not count it twice", 1, watched.view("Zeus", t + 180_000L).orElseThrow().sampleCount());

        // Alive in the index while the tracker thought it dead.
        watched.onSlain("Zeus", t + 200_000L);
        check("alive from the index", watched.onIndexAlive("Zeus", t + 250_000L));
        eq("now up", BossTracker.Status.ALIVE, watched.view("Zeus", t + 250_000L).orElseThrow().status());

        // The timer survives a save.
        BossTracker restored = new BossTracker();
        restored.importAll(tracker.export());
        check("respawn time saved", restored.view("Endor", t).orElseThrow().etaMs().isPresent());
    }

    /** A boss the index shows spawned stays in the panel, even with alive rows off. */
    private static void indexUpBosses() {
        long t = 50_000_000L;
        HudModel.Options noAlive = new HudModel.Options(true, false, false, 200.0, true, 5,
                HudModel.MineLines.all(), new HudModel.BossLines(false, true), HudModel.ProgressLines.all());
        BossTracker b = new BossTracker();
        b.onSlain("Zeus", t);
        b.onSpawned("Zeus", t + 120_000L);
        b.onSlain("Zeus", t + 140_000L);
        b.onIndexAlive("Zeus", t + 400_000L);
        List<HudModel.Line> panel = HudModel.bossPanel(b.views(t + 401_000L), noAlive);
        check("index-up boss still shown", panel.stream().anyMatch(l -> l.text().equals("Zeus: UP")));
        eq("unknown once its kill went unheard", BossTracker.Status.UNKNOWN,
                b.view("Zeus", t + 400_000L + BossTracker.INDEX_UP_MS + 1_000L).orElseThrow().status());
        b.onSlain("Zeus", t + 420_000L);
        eq("a heard kill gives the countdown back", BossTracker.Status.DEAD,
                b.view("Zeus", t + 430_000L).orElseThrow().status());
        BossTracker heard = new BossTracker();
        heard.onSpawned("Ares", t);
        heard.onIndexAlive("Ares", t + 10_000L);
        check("a spawn heard just now stays a normal alive row",
                HudModel.bossPanel(heard.views(t + 10_000L), noAlive).isEmpty());
        BossTracker stale = new BossTracker();
        stale.onSpawned("Ares", t);
        check("a spawn heard long ago is replaced by the index", stale.onIndexAlive("Ares", t + 3_600_000L));
        b.onIndexAlive("Zeus", t + 500_000L);
        long stillUp = t + 500_000L + BossTracker.INDEX_UP_MS + 1_000L;
        check("the index saying it again renews it", b.onIndexAlive("Zeus", stillUp));
        eq("up again", BossTracker.Status.ALIVE, b.view("Zeus", stillUp).orElseThrow().status());
        b.onIndexAlive("Hera", t);
        BossTracker reloaded = new BossTracker();
        reloaded.importAll(b.export());
        check("index-up survives a save", reloaded.view("Hera", t).orElseThrow().upFromIndex());
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("  ok   " + name);
        } else {
            failed++;
            System.out.println("  FAIL " + name);
        }
    }

    private static void eq(String name, Object expected, Object actual) {
        boolean ok = expected == null ? actual == null : expected.equals(actual)
                || (expected instanceof Number e && actual instanceof Number a && e.doubleValue() == a.doubleValue());
        if (ok) {
            passed++;
            System.out.println("  ok   " + name);
        } else {
            failed++;
            System.out.println("  FAIL " + name + ": expected " + expected + ", got " + actual);
        }
    }
}
