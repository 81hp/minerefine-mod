package minerefinehud.christmas;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Logs and stars per hour, from how the sidebar balances go up.
 *
 * Every rise of a balance is a gain. A fall is spending (an axe upgrade, a purchase with stars)
 * and is ignored, so buying never lowers a rate or the session total; the next gain is counted
 * from the new, lower balance. The rate is the gains of the last few minutes over the time spent
 * in the Christmas area in those minutes, so time spent elsewhere does not drag it down, and the
 * first reading after arriving only sets a baseline: whatever changed while away is not a gain
 * made here.
 *
 * The sidebar rounds big balances ("339.39K" moves in steps of 10, "1.23M" in steps of 10,000), so
 * a rate is only as fine as the steps over its window; a longer "Rates over" smooths it.
 *
 * The same thinking as the Halloween event's rates, which worked through that whole event.
 * No Minecraft types; times are epoch milliseconds from the caller.
 */
public final class Rates {

    /** Gains older than this, in active time, are dropped. The longest window offered. */
    public static final long MAX_WINDOW_MS = 60L * 60_000L;

    /** Below this much active time the rate is too jumpy to show. */
    public static final long MIN_SPAN_MS = 60_000L;

    /** A tick gap longer than this is a pause (a loading screen, the game frozen), not play. */
    private static final long MAX_TICK_GAP_MS = 5_000L;

    private record Gain(long at, String currency, double amount) {}

    private final Map<String, Double> last = new HashMap<>();
    private final Deque<Gain> gains = new ArrayDeque<>();
    private final Map<String, Double> session = new LinkedHashMap<>();
    private long activeMs;
    private long lastTick = -1L;

    /** Call regularly. Time only counts while {@code active}, i.e. in the Christmas area. */
    public void tick(long now, boolean active) {
        if (lastTick >= 0L && active) {
            long gap = now - lastTick;
            if (gap > 0L) {
                activeMs += Math.min(gap, MAX_TICK_GAP_MS);
            }
        }
        lastTick = now;
        while (!gains.isEmpty() && gains.peekFirst().at() < activeMs - MAX_WINDOW_MS) {
            gains.removeFirst();
        }
    }

    /** A balance as read now. The first reading of a currency only sets the baseline. */
    public void observe(String currency, double amount) {
        Double prev = last.put(currency, amount);
        if (prev != null && amount > prev + 1e-9) {
            double gain = amount - prev;
            gains.addLast(new Gain(activeMs, currency, gain));
            session.merge(currency, gain, Double::sum);
        }
    }

    /** Forget the baselines, e.g. on leaving the area, so changes made elsewhere never count. */
    public void forgetBaselines() {
        last.clear();
    }

    /**
     * Forget the baseline of every balance not on the sidebar now. A row that goes (spent to 0,
     * or pushed off) and comes back starts from what it shows then, not from a stale old figure
     * that would hide the logs chopped in between. Never the other way: a row missing for one
     * redraw costs at most one gain, it can never add a whole balance as a gain.
     */
    public void retainBaselines(Set<String> present) {
        last.keySet().retainAll(present);
    }

    /** Start the rates and session totals over. */
    public void reset() {
        last.clear();
        gains.clear();
        session.clear();
        activeMs = 0L;
    }

    /** Per hour over the last {@code windowMs} of active time, or NaN while there is too little. */
    public double perHour(Set<String> currencies, long windowMs) {
        long span = Math.min(windowMs, activeMs);
        if (span < MIN_SPAN_MS) {
            return Double.NaN;
        }
        long from = activeMs - span;
        double sum = 0.0;
        for (Gain g : gains) {
            if (g.at() >= from && currencies.contains(g.currency())) {
                sum += g.amount();
            }
        }
        return sum * 3_600_000.0 / span;
    }

    /** Gained since the session started, summed over {@code currencies}. */
    public double session(Set<String> currencies) {
        double sum = 0.0;
        for (Map.Entry<String, Double> e : session.entrySet()) {
            if (currencies.contains(e.getKey())) {
                sum += e.getValue();
            }
        }
        return sum;
    }

    public long activeMs() {
        return activeMs;
    }
}
