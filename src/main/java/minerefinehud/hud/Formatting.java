package minerefinehud.hud;

import java.util.Locale;

/** Number and duration formatting, matching the job calculator's own conventions. */
public final class Formatting {

    private static final long MILLION = 1_000_000L;
    private static final long BILLION = 1_000_000_000L;
    private static final long TRILLION = 1_000_000_000_000L;
    private static final long QUADRILLION = 1_000_000_000_000_000L;

    private Formatting() {
    }

    private static final long[] UNITS = { QUADRILLION, TRILLION, BILLION, MILLION };
    private static final String[] SUFFIXES = { "q", "t", "b", "m" };

    /**
     * Block counts the way the site writes them: 1.03t, 3.25b, 1.04m, 12345. A figure that rounds
     * up to the next unit is written in it, 1t rather than 1000b.
     */
    public static String blocks(long value) {
        for (int i = 0; i < UNITS.length; i++) {
            if (value >= UNITS[i] - UNITS[i] / 200_000L) {
                return trim(value / (double) UNITS[i]) + SUFFIXES[i];
            }
        }
        return String.format(Locale.ROOT, "%,d", value);
    }

    /**
     * The resource bars' figures: trillions to the full billion (1.294t, 1.500t) and billions to
     * two decimals (553.40b), zeroes kept so every bar reads alike. Millions and less as
     * {@link #blocks}. Quadrillions stay in t (2,500.000t) so the billions are still there.
     *
     * @param roundUp true for a cost or an amount still needed, false for a balance: a balance
     *                rounded down and a cost rounded up never look equal while the bar is
     *                unfinished, and a balance never claims a unit it has not reached
     */
    public static String barAmount(long value, boolean roundUp) {
        boolean billionsOrMore = roundUp ? value >= BILLION - BILLION / 200_000L : value >= BILLION;
        if (!billionsOrMore) {
            if (!roundUp && value >= BILLION - BILLION / 200_000L) {
                // blocks() would round this up to "1b"; a balance stays at 999.99m until it is one
                return trim(Math.floor(value / 10_000.0) / 100.0) + "m";
            }
            return blocks(value);
        }
        // Written in t only once the b figure would read 1000.00b, so 999.01b is not rounded to 1.000t
        long hundredths = divide(value, BILLION / 100L, roundUp);
        if (hundredths >= 100_000L) {
            long billions = divide(value, BILLION, roundUp);
            return String.format(Locale.ROOT, "%,d.%03dt", billions / 1_000L, billions % 1_000L);
        }
        return String.format(Locale.ROOT, "%d.%02db", hundredths / 100L, hundredths % 100L);
    }

    private static long divide(long value, long unit, boolean roundUp) {
        return value / unit + (roundUp && value % unit != 0L ? 1L : 0L);
    }

    /**
     * Blocks converted to credits.
     *
     * @param blocksPerCreditMillions the site's "block rate" field, in millions of blocks per
     *                                credit. Defaults to 200 there.
     */
    public static String credits(long blocks, double blocksPerCreditMillions) {
        if (blocksPerCreditMillions <= 0.0) {
            return "?";
        }
        double credits = blocks / (blocksPerCreditMillions * MILLION);
        return trim(credits) + "c";
    }

    /** mm:ss, or h:mm:ss once past an hour. Negative inputs are clamped to zero. */
    public static String duration(long millis) {
        long totalSeconds = Math.max(0L, millis) / 1000L;
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;

        if (hours > 0L) {
            return String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.ROOT, "%d:%02d", minutes, seconds);
    }

    /** Up to two decimals, with trailing zeroes removed. */
    private static String trim(double value) {
        String s = String.format(Locale.ROOT, "%.2f", value);
        if (s.contains(".")) {
            s = s.replaceAll("0+$", "");
            s = s.replaceAll("\\.$", "");
        }
        return s;
    }
}
