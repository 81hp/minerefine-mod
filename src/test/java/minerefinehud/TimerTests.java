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
        bossIndexPages();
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

    /** A 54-slot menu with these items; every other slot empty (a null title). */
    private static List<List<?>> menu(Object... slotTitleLore) {
        List<String> titles = new java.util.ArrayList<>(java.util.Collections.nCopies(54, (String) null));
        List<List<String>> lores = new java.util.ArrayList<>(java.util.Collections.nCopies(54, List.<String>of()));
        for (int i = 0; i < slotTitleLore.length; i += 3) {
            int slot = (Integer) slotTitleLore[i];
            titles.set(slot, (String) slotTitleLore[i + 1]);
            @SuppressWarnings("unchecked")
            List<String> lore = (List<String>) slotTitleLore[i + 2];
            lores.set(slot, lore);
        }
        return List.of(titles, lores);
    }

    @SuppressWarnings("unchecked")
    private static List<BossIndex.Arrow> arrowsOf(List<List<?>> menu) {
        return BossIndex.arrows((List<String>) menu.get(0), (List<List<String>>) menu.get(1));
    }

    private static void bossIndexPages() {
        // Real arrows, from screenshots of the index (Nov 2026): the lore is the page it goes to.
        List<String> anubisLore = List.of("Health: 750,000❤", "Total Loot", "★ Threshold at 10% damage dealt", "⌚ 1m 5s");
        var page1 = menu(10, "« Zeus »", List.of("Total Loot", "SPAWNED! (43.86% HP)"),
                53, "§eNext Page →", List.of("§fPage 2/2"));
        var page2 = menu(11, "« Anubis »", anubisLore,
                12, "« The Sphinx »", List.of("Total Loot", "SPAWNED! (12.5% HP)"),
                45, "§e← Previous Page", List.of("§fPage 1/2"));

        List<BossIndex.Arrow> a1 = arrowsOf(page1);
        eq("page 1 has one arrow", 1, a1.size());
        eq("next arrow slot", 53, a1.get(0).slot());
        check("next is next", a1.get(0).next());
        eq("on page 1", 1, BossIndex.currentPage(a1));
        eq("page 1 clicks next", 53, BossIndex.slotToward(a1, java.util.Set.of(1)));

        List<BossIndex.Arrow> a2 = arrowsOf(page2);
        eq("on page 2", 2, BossIndex.currentPage(a2));
        eq("page 2 after page 1: done", -1, BossIndex.slotToward(a2, java.util.Set.of(1, 2)));
        // The server reopens the index on the page last looked at: page 1 must still be read.
        eq("opened on page 2: back to page 1", 45, BossIndex.slotToward(a2, java.util.Set.of(2)));
        eq("page 1 after page 2: done", -1, BossIndex.slotToward(a1, java.util.Set.of(2, 1)));

        // The arrows are no bosses, and the page's bosses still read.
        check("arrow is no boss", BossIndex.entry("§eNext Page →", List.of("§fPage 2/2")).isEmpty());
        eq("anubis on page 2", 65_000L, BossIndex.entry("« Anubis »", anubisLore)
                .map(BossIndex.Entry::respawnMs).orElse(-5L));

        // One page only, or no arrows at all: nothing to click.
        var single = menu(10, "« Zeus »", List.of("Total Loot", "SPAWNED!"));
        eq("single page is page 1", 1, BossIndex.currentPage(arrowsOf(single)));
        eq("single page clicks nothing", -1, BossIndex.slotToward(arrowsOf(single), java.util.Set.of(1)));

        // Three pages, opened in the middle: forward first, then back through the read page.
        var mid = menu(45, "← Previous Page", List.of("Page 1/3"), 53, "Next Page →", List.of("Page 3/3"));
        var last = menu(45, "← Previous Page", List.of("Page 2/3"));
        var first = menu(53, "Next Page →", List.of("Page 2/3"));
        eq("middle page", 2, BossIndex.currentPage(arrowsOf(mid)));
        eq("middle: next first", 53, BossIndex.slotToward(arrowsOf(mid), java.util.Set.of(2)));
        eq("last page", 3, BossIndex.currentPage(arrowsOf(last)));
        eq("last: back toward page 1", 45, BossIndex.slotToward(arrowsOf(last), java.util.Set.of(2, 3)));
        eq("middle again: on to page 1", 45, BossIndex.slotToward(arrowsOf(mid), java.util.Set.of(2, 3)));
        eq("all three read", -1, BossIndex.slotToward(arrowsOf(first), java.util.Set.of(1, 2, 3)));

        // Every page read: back to the page the check started on, so the player's own /bossindex
        // opens where they left it.
        eq("started on 1, at 2: back to 1", 45, BossIndex.slotToward(a2, java.util.Set.of(1, 2), 1));
        eq("started on 1, back at 1: done", -1, BossIndex.slotToward(a1, java.util.Set.of(1, 2), 1));
        eq("started on 2, at 1: back to 2", 53, BossIndex.slotToward(a1, java.util.Set.of(2, 1), 2));
        eq("started on 2, back at 2: done", -1, BossIndex.slotToward(a2, java.util.Set.of(2, 1), 2));
        eq("unread first, home after", 53, BossIndex.slotToward(a1, java.util.Set.of(1), 1));
        eq("no home: stays", -1, BossIndex.slotToward(a2, java.util.Set.of(1, 2), 0));
        eq("single page, home: nothing", -1, BossIndex.slotToward(arrowsOf(single), java.util.Set.of(1), 1));
        // Four pages, opened on page 2: 2 3 4 3 2 1 2, within the click limit of 12.
        var p1of4 = menu(53, "Next Page →", List.of("Page 2/4"));
        var p2of4 = menu(45, "← Previous Page", List.of("Page 1/4"), 53, "Next Page →", List.of("Page 3/4"));
        var p3of4 = menu(45, "← Previous Page", List.of("Page 2/4"), 53, "Next Page →", List.of("Page 4/4"));
        var p4of4 = menu(45, "← Previous Page", List.of("Page 3/4"));
        List<List<List<?>>> pages4 = List.of(p1of4, p2of4, p3of4, p4of4);
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        int at = 2;
        int clicks = 0;
        for (; clicks < 12; clicks++) {
            seen.add(at);
            int slot = BossIndex.slotToward(arrowsOf(pages4.get(at - 1)), seen, 2);
            if (slot < 0) {
                break;
            }
            at += slot == 53 ? 1 : -1;
        }
        eq("four pages: all read", 4, seen.size());
        eq("four pages: ends at home", 2, at);
        eq("four pages: six clicks", 6, clicks);

        // A menu reading older than a kill or spawn heard in chat must not undo it.
        BossTracker t = new BossTracker();
        t.onSpawned("Anubis", 1_000_000L);
        t.onSlain("Anubis", 1_100_000L);
        check("older SPAWNED! after a heard kill changes nothing", !t.onIndexAlive("Anubis", 1_099_850L));
        eq("still dead", BossTracker.Status.DEAD, t.view("Anubis", 1_100_100L).get().status());
        t.onSpawned("Anubis", 1_220_000L);
        check("interval still learned", t.view("Anubis", 1_220_000L).get().intervalMs().isPresent());
        check("older countdown after a heard spawn changes nothing", !t.onIndexRespawnIn("Anubis", 1_000L, 1_219_850L));
        eq("still up", BossTracker.Status.ALIVE, t.view("Anubis", 1_220_100L).get().status());
        // A kill saved with a clock far ahead (another PC): the index still corrects it.
        BossTracker skew = new BossTracker();
        skew.onSlain("Zeus", 9_000_000L);
        check("far-future kill does not block the index", skew.onIndexAlive("Zeus", 1_000_000L));
        // A countdown longer than the learned interval puts no kill in the future.
        BossTracker longer = new BossTracker();
        longer.onSlain("Zeus", 0L);
        longer.onSpawned("Zeus", 120_000L);
        // 20 s longer than the 120 s learned: without the cap the kill would be guessed 20 s ahead,
        // within the "heard after the reading" window, and the next SPAWNED! dropped.
        check("long timer taken", longer.onIndexRespawnIn("Zeus", 140_000L, 200_000L));
        check("kill not in the future", longer.view("Zeus", 200_000L).get().sinceEventMs() >= 0L);
        check("then SPAWNED! is still taken", longer.onIndexAlive("Zeus", 210_000L));
        // A newer reading still counts.
        check("newer countdown is taken", t.onIndexRespawnIn("Anubis", 100_000L, 1_400_000L));
        eq("now dead", BossTracker.Status.DEAD, t.view("Anubis", 1_400_000L).get().status());

        // Look-alikes that are no arrows.
        check("no page lore", BossIndex.arrow(0, "Next Page →", List.of("Click me")).isEmpty());
        check("page 0 is no page", BossIndex.arrow(0, "Next Page →", List.of("Page 0/2")).isEmpty());
        check("page past the end", BossIndex.arrow(0, "Next Page →", List.of("Page 3/2")).isEmpty());
        check("a boss named page", BossIndex.arrow(0, "« Pager »", List.of("Page 2/2")).isEmpty());
        check("null lore", BossIndex.arrow(0, "Next Page →", null).isEmpty());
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
