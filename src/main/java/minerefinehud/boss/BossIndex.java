package minerefinehud.boss;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the /boss index menu: every boss with whether it is up or when it is back.
 *
 * Each boss is an item like this (plain text):
 *
 *   « Zeus »                      « Endor »
 *   Health: 1,250,000❤            Health: 750,000❤
 *   Total Loot                    Total Loot
 *   ★ Threshold at 5% ...         ★ Threshold at 10% ...
 *   SPAWNED! (43.86% HP)          ⌚ 9m 40s
 *
 * An item counts only with "Total Loot" or "Threshold at" in its lore, so nothing else in a menu
 * is taken for a boss. No Minecraft types.
 */
public final class BossIndex {

    /** @param respawnMs time until it is back, or -1 when it is up */
    public record Entry(String bossName, long respawnMs) {

        public boolean alive() {
            return respawnMs < 0L;
        }
    }

    private static final Pattern FORMATTING = Pattern.compile("[§&][0-9A-Fa-fK-Ok-oRr]");
    private static final Pattern TIMER = Pattern.compile(
            "^[^\\p{L}\\p{N}]*((?:\\d+\\s*h\\s*)?(?:\\d+\\s*m\\s*)?(?:\\d+\\s*s)?)\\s*$", Pattern.CASE_INSENSITIVE);

    private BossIndex() {
    }

    private static String clean(String raw) {
        return FORMATTING.matcher(raw == null ? "" : raw).replaceAll("")
                .replaceAll("[\\s\\p{Cf}\\p{Co}]+", " ").trim();
    }

    /** "« Zeus »" is Zeus. */
    static String name(String title) {
        return clean(title).replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}.!']+$", "").trim();
    }

    public static List<Entry> read(List<String> titles, List<List<String>> lores) {
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < titles.size() && i < lores.size(); i++) {
            entry(titles.get(i), lores.get(i)).ifPresent(out::add);
        }
        return out;
    }

    // ------------------------------------------------------------------ pages

    /**
     * The index is split over pages once there are more bosses than fit. Each page has arrows:
     *
     *   Next Page →          ← Previous Page
     *   Page 2/2             Page 1/2
     *
     * The lore names the page the arrow goes to, not the page it is on. The title stays "Boss
     * Index" on every page.
     */
    public record Arrow(int slot, boolean next, int target, int total) {}

    private static final Pattern PAGE = Pattern.compile("(?i)^page\\s*(\\d{1,3})\\s*/\\s*(\\d{1,3})$");

    /** The page arrow in this slot, if it is one. */
    public static java.util.Optional<Arrow> arrow(int slot, String title, List<String> lore) {
        String t = clean(title).toLowerCase(Locale.ROOT);
        boolean next = t.contains("next page");
        if (!next && !t.contains("previous page") || lore == null) {
            return java.util.Optional.empty();
        }
        for (String raw : lore) {
            Matcher m = PAGE.matcher(clean(raw));
            if (m.matches()) {
                int target = Integer.parseInt(m.group(1));
                int total = Integer.parseInt(m.group(2));
                if (target >= 1 && target <= total) {
                    return java.util.Optional.of(new Arrow(slot, next, target, total));
                }
            }
        }
        return java.util.Optional.empty();
    }

    /** Every page arrow in a menu, by slot; a null title is an empty slot. */
    public static List<Arrow> arrows(List<String> titles, List<List<String>> lores) {
        List<Arrow> out = new ArrayList<>();
        for (int i = 0; i < titles.size() && i < lores.size(); i++) {
            if (titles.get(i) != null) {
                arrow(i, titles.get(i), lores.get(i)).ifPresent(out::add);
            }
        }
        return out;
    }

    /** The page these arrows are on: one before where Next goes, one after where Previous goes. */
    public static int currentPage(List<Arrow> arrows) {
        for (Arrow a : arrows) {
            if (a.next()) {
                return a.target() - 1;
            }
        }
        for (Arrow a : arrows) {
            return a.target() + 1;
        }
        return 1;   // no arrows: the only page
    }

    /**
     * The slot to click to get closer to a page not read yet; once every page is read, toward the
     * page the check started on, since the server opens the index again on the page it was left on
     * and the player's own /bossindex must open where they left it. -1 when there is nothing to do.
     *
     * @param read pages already read, the current one included
     * @param home the page the check started on, or 0 for none
     */
    public static int slotToward(List<Arrow> arrows, java.util.Set<Integer> read, int home) {
        int slot = slotToward(arrows, read);
        if (slot >= 0 || arrows.isEmpty() || home <= 0) {
            return slot;
        }
        int current = currentPage(arrows);
        for (Arrow a : arrows) {
            if (a.next() && home > current || !a.next() && home < current) {
                return a.slot();
            }
        }
        return -1;
    }

    /**
     * The slot to click to get closer to a page not read yet, or -1 when every page has been read.
     *
     * @param read pages already read, the current one included
     */
    public static int slotToward(List<Arrow> arrows, java.util.Set<Integer> read) {
        if (arrows.isEmpty()) {
            return -1;
        }
        int current = currentPage(arrows);
        int total = arrows.get(0).total();
        boolean unreadAfter = false;
        boolean unreadBefore = false;
        for (int p = 1; p <= total; p++) {
            if (!read.contains(p)) {
                unreadAfter |= p > current;
                unreadBefore |= p < current;
            }
        }
        // Forward first, so the pages are always walked the same way round.
        for (Arrow a : arrows) {
            if (a.next() && unreadAfter) {
                return a.slot();
            }
        }
        for (Arrow a : arrows) {
            if (!a.next() && unreadBefore) {
                return a.slot();
            }
        }
        return -1;
    }

    public static java.util.Optional<Entry> entry(String title, List<String> lore) {
        if (lore == null) {
            return java.util.Optional.empty();
        }
        boolean isBoss = false;
        long respawn = Long.MIN_VALUE;
        for (String raw : lore) {
            String line = clean(raw);
            String lower = line.toLowerCase(Locale.ROOT);
            if (lower.startsWith("total loot") || lower.contains("threshold at")) {
                isBoss = true;
            }
            if (lower.startsWith("spawned!")) {
                respawn = -1L;
                continue;
            }
            Matcher m = TIMER.matcher(line);
            if (m.matches() && !m.group(1).isBlank()) {
                long ms = RecurringEvent.duration(m.group(1));
                if (ms >= 0L) {
                    respawn = ms;
                }
            }
        }
        String name = name(title);
        if (!isBoss || respawn == Long.MIN_VALUE || name.isEmpty()) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(new Entry(name, respawn));
    }
}
