package minerefinehud.christmas;

import minerefinehud.server.ServerText;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the Christmas event's balances out of the sidebar.
 *
 * Observed in game (2026-12-06), as plain text; the log icons are sprites, which plain text shows
 * as "[item/...]" or drops, and neither is relied on:
 *
 *   "✱ CHRISTMAS", "Oak 339.39K", "Birch 15.37K", "Stars 641.85",
 *   "Next: Birch Axe VII", "15.37K/150K Birch Logs"
 *
 * Every log kind counts as logs alike. No Minecraft types.
 */
public final class ChristmasText {

    public static final String STARS = "Stars";

    // UNVERIFIED: only Oak and Birch have been seen on the sidebar; Acacia and Dark Oak are
    // assumed to show the same way once the player has some.
    public static final List<String> LOGS = List.of("Oak", "Birch", "Acacia", "Dark Oak");

    /** A number the server prints: "339.39K", "641.85", "45,395", "2.5M". */
    private static final String NUMBER = "[0-9][0-9,]*(?:\\.[0-9]+)?[kKmMbBtTqQ]?";

    /**
     * "Dark Oak" first, so its row is never read as an Oak row. The name must end the words before
     * the number, so "15.37K/150K Birch Logs" and "Next: Birch Axe VII" never match.
     */
    private static final Pattern ROW = Pattern.compile(
            "(?<![\\p{L}])(?<name>Dark[\\s_]*Oak|Oak|Birch|Acacia|Stars)\\s+(?<num>" + NUMBER + ")$",
            Pattern.CASE_INSENSITIVE);

    /** Compiled once: the sidebar is read every tick while the panel is on. */
    private static final Pattern NOT_LETTER = Pattern.compile("[^\\p{L}]");
    private static final Pattern SPACING = Pattern.compile("[\\s_]+");

    private ChristmasText() {
    }

    /** What the sidebar says: whether it is the Christmas one, and each balance on it. */
    public record Sidebar(boolean christmas, Map<String, Double> balances) {}

    /**
     * It is the Christmas sidebar when it has the "CHRISTMAS" heading, or failing that a Stars row
     * next to a log row. Order is not relied on: the scoreboard hands its rows over unsorted.
     */
    public static Sidebar sidebar(List<String> lines) {
        Map<String, Double> balances = new LinkedHashMap<>();
        boolean heading = false;
        if (lines != null) {
            for (String raw : lines) {
                String line = ServerText.plainLetters(ServerText.strip(raw));
                String letters = NOT_LETTER.matcher(line).replaceAll("").toUpperCase(Locale.ROOT);
                if (letters.equals("CHRISTMAS")) {
                    heading = true;
                }
                Matcher m = ROW.matcher(line);
                if (m.find()) {
                    String name = canonical(m.group("name"));
                    number(m.group("num")).ifPresent(v -> balances.put(name, v));
                }
            }
        }
        boolean logs = balances.keySet().stream().anyMatch(LOGS::contains);
        boolean christmas = heading || (balances.containsKey(STARS) && logs);
        return new Sidebar(christmas, christmas ? balances : Map.of());
    }

    private static String canonical(String name) {
        String flat = SPACING.matcher(name).replaceAll("").toLowerCase(Locale.ROOT);
        return switch (flat) {
            case "darkoak" -> "Dark Oak";
            case "oak" -> "Oak";
            case "birch" -> "Birch";
            case "acacia" -> "Acacia";
            default -> STARS;
        };
    }

    /** "339.39K" is 339,390, "641.85" is 641.85, "45,395" is 45395. Empty for anything else. */
    public static OptionalDouble number(String raw) {
        if (raw == null) {
            return OptionalDouble.empty();
        }
        String s = raw.trim().replace(",", "");
        if (s.isEmpty()) {
            return OptionalDouble.empty();
        }
        double multiplier = switch (Character.toUpperCase(s.charAt(s.length() - 1))) {
            case 'K' -> 1e3;
            case 'M' -> 1e6;
            case 'B' -> 1e9;
            case 'T' -> 1e12;
            case 'Q' -> 1e15;
            default -> 1.0;
        };
        if (multiplier != 1.0) {
            s = s.substring(0, s.length() - 1);
        }
        try {
            double v = Double.parseDouble(s) * multiplier;
            return v >= 0 && Double.isFinite(v) ? OptionalDouble.of(v) : OptionalDouble.empty();
        } catch (NumberFormatException e) {
            return OptionalDouble.empty();
        }
    }
}
