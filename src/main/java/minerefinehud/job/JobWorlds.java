package minerefinehud.job;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Which dimension a mine belongs to when the bundled data does not list it, by Arreba.
 *
 * Mines added after the spreadsheet (the Sift's, Sphinx Valley's) are only known from their shop.
 * Their dimension is learned from the world tag on what they drop ("SIFTBOUND" is the Sift), and
 * the areas below are known ahead so they sort right before the player has mined there.
 */
public final class JobWorlds {

    private JobWorlds() {
    }

    /**
     * Where an unlisted mine goes when no dimension was learned for it. Only reached for a mine in
     * none of {@link #AREAS} that was given a blank world.
     */
    public static final String DEFAULT = "Sift";

    /**
     * The Sift's mines in the order the game lists them. A group is one mine under the spellings
     * seen for it, so the shop's own spelling is found whichever it is.
     */
    public static final List<List<String>> SIFT = List.of(
            List.of("Shale"), List.of("Sulfer", "Sulfur"), List.of("Charoite"), List.of("Amber"),
            List.of("Thicket"), List.of("Bulb", "Blub"), List.of("Petal"), List.of("Jade"),
            List.of("Ichor"), List.of("Rosewood"), List.of("Siftite"));

    /**
     * Sphinx Valley's mines (November 2026), in the order they unlock: each sword's shop asks for
     * the one before it, Pyramid's for Harmonizer, the Sift's boss. Anubis and Sphinx are its
     * bosses, paid for in fragments, so not mines.
     */
    public static final List<List<String>> SPHINX_VALLEY = List.of(
            List.of("Pyramid"), List.of("Dune"), List.of("Limestone"), List.of("Cobra"), List.of("Palm"),
            List.of("Hieroglyph"), List.of("Tomb"), List.of("Soot"), List.of("Obelisk"), List.of("Curse"),
            List.of("Papyrus"), List.of("Sarcophagus"));

    /** Every area added after the bundled data, oldest first, with its mines. */
    public static final Map<String, List<List<String>>> AREAS;

    private static final Map<String, String> KNOWN = new HashMap<>();

    static {
        Map<String, List<List<String>>> areas = new java.util.LinkedHashMap<>();
        areas.put("Sift", SIFT);
        areas.put("Sphinx Valley", SPHINX_VALLEY);
        AREAS = java.util.Collections.unmodifiableMap(areas);
        AREAS.forEach((world, groups) -> {
            for (List<String> group : groups) {
                for (String name : group) {
                    KNOWN.put(name.toLowerCase(Locale.ROOT), world);
                }
            }
        });
    }

    /** One name for a mine however it is spelled: "Sulfur" and "sulfer" are the same, lower case. */
    public static String canonical(String mine) {
        String key = mine == null ? "" : mine.trim().toLowerCase(Locale.ROOT);
        for (List<List<String>> groups : AREAS.values()) {
            for (List<String> group : groups) {
                for (String name : group) {
                    if (name.equalsIgnoreCase(key)) {
                        return group.get(0).toLowerCase(Locale.ROOT);
                    }
                }
            }
        }
        return key;
    }

    /** "SIFTBOUND" as "Sift"; empty for anything that is not a world tag. */
    public static Optional<String> fromTag(String tag) {
        if (tag == null) {
            return Optional.empty();
        }
        String t = tag.trim().toUpperCase(Locale.ROOT);
        if (!t.endsWith("BOUND") || t.length() <= 5) {
            return Optional.empty();
        }
        String word = t.substring(0, t.length() - 5);
        if (!word.matches("[A-Z]+")) {
            return Optional.empty();
        }
        return Optional.of(word.charAt(0) + word.substring(1).toLowerCase(Locale.ROOT));
    }

    /** Whether the mine is known to be a mine: named here, or one the player has mined in. */
    public static boolean known(String mine, Map<String, String> learned) {
        String key = mine == null ? "" : mine.trim().toLowerCase(Locale.ROOT);
        return KNOWN.containsKey(key) || (learned != null && learned.containsKey(key));
    }

    /**
     * The known area, else the learned one, else {@link #DEFAULT}. A known mine keeps its area
     * whatever was learned: a world tag can be left over from the last area's resource, and the
     * tag only gives one word ("Sphinx" for Sphinx Valley).
     */
    public static String of(String mine, Map<String, String> learned) {
        String key = mine == null ? "" : mine.trim().toLowerCase(Locale.ROOT);
        String known = KNOWN.get(key);
        if (known != null) {
            return known;
        }
        String l = learned == null ? null : learned.get(key);
        if (l != null && !l.isBlank()) {
            return l;
        }
        return DEFAULT;
    }

    /** "ancient debris" as "Ancient Debris", for a mine known only by its shop name. */
    public static String title(String name) {
        StringBuilder out = new StringBuilder();
        for (String w : (name == null ? "" : name.trim()).split("\\s+")) {
            if (w.isEmpty()) {
                continue;
            }
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return out.toString();
    }
}
