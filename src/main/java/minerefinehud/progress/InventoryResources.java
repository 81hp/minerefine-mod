package minerefinehud.progress;

import minerefinehud.mine.MineCatalog;
import minerefinehud.mine.ResourcePickups;
import minerefinehud.server.ServerText;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every mine resource the player carries, counted exactly from the stacks in the inventory.
 *
 * Resources are always in the inventory, compressed by the server as they pile up, and each
 * compressed item says what one of it is worth. Confirmed in game:
 *
 *   "Ultra Compressed Obelisk"      lore "16,777,216 ᴏʙᴇʟɪꜱᴋ"
 *   "Very Compressed Pine Tree"     lore "4,096 ᴘɪɴᴇ ᴛʀᴇᴇ"
 *   "Wood"                          no number at all: one plain item is one resource
 *
 * So a balance is the sum of (worth of one item x stack size) over every stack, whichever tiers
 * happen to be there. This replaced reading the mining total off the action bar, which had to
 * guess whose total it was from the block icon and filed one mine's total under another.
 */
public final class InventoryResources {

    /** One kind of item: the resource it is and what one of it is worth. */
    public record Unit(String currency, long each) {}

    /**
     * What one item of each tier is worth when its lore does not say, as the server's tiers go:
     * every tier is 64 of the one below.
     */
    private static final Map<String, Long> TIER_WORTH = Map.of(
            "", 64L,
            "very", 4_096L,
            "super", 262_144L,
            "ultra", 16_777_216L,
            "mega", 1_073_741_824L,
            "giga", 68_719_476_736L);

    /** "Ultra Compressed Obelisk": the tier words, if any, and the resource. */
    private static final Pattern COMPRESSED = Pattern.compile(
            "^(?<tier>(?:\\p{L}+\\s+)*?)compressed\\s+(?<base>.+)$", Pattern.CASE_INSENSITIVE);

    /** A world tag on its own line, "ᴏᴠᴇʀᴡᴏʀʟᴅ" or "ꜱᴘʜɪɴх" once read as capitals. */
    private static final Pattern TAG_LINE = Pattern.compile("^\\p{Lu}{3,}$");

    /** "16,777,216 OBELISK": the worth of one item, then the resource in capitals. */
    private static final Pattern WORTH_LINE = Pattern.compile(
            "^(?<n>[0-9]{1,3}(?:[,.][0-9]{3})+|[0-9]+)\\s+(?<name>\\p{Lu}[\\p{Lu}0-9 '\\-]*)$");

    private static final Pattern BOSS_FRAGMENT = Pattern.compile(".*\\sfragments?$", Pattern.CASE_INSENSITIVE);

    private static final Pattern SPACES = Pattern.compile("\\s+");

    private Map<String, Long> lastScan;
    private Map<String, Long> settled;

    /**
     * The resource an item is and its worth per item, or empty if it is not a resource.
     *
     * A compressed item is a resource when its lore states its worth; the stated worth wins over
     * the tier table, so a tier the server adds later is counted right without an update. One
     * without that line still counts by the table if it is a known mine's. A plain item counts as
     * one if it is named exactly as a mine and carries a world tag line, as "Wood" carries
     * "ᴏᴠᴇʀᴡᴏʀʟᴅ": a vanilla diamond is called "Diamond" too, and items paid with, such as a
     * Hieroglyph Tablet, are tagged as well. {@link #totals} also counts a plain item of any
     * resource carried compressed.
     *
     * @param known every mine's resource by name, lower case, the Sift's and Sphinx Valley's
     *              included, which the catalog does not list
     */
    public static Optional<Unit> unitOf(String name, List<String> lore, MineCatalog catalog, java.util.Set<String> known) {
        if (name == null) {
            return Optional.empty();
        }
        return unitOfClean(ResourcePickups.cleanName(name), lore, catalog, known);
    }

    public static Optional<Unit> unitOf(String name, List<String> lore, MineCatalog catalog) {
        return unitOf(name, lore, catalog, java.util.Set.of());
    }

    private static Optional<Unit> unitOfClean(String clean, List<String> lore, MineCatalog catalog,
                                              java.util.Set<String> known) {
        if (clean.isEmpty() || clean.contains("[")) {
            return Optional.empty();
        }
        Matcher c = COMPRESSED.matcher(clean);
        if (!c.matches()) {
            if (BOSS_FRAGMENT.matcher(clean).matches() || !hasTagLine(lore)
                    || !(catalog.exactly(clean).isPresent() || (known != null && known.contains(key(clean))))) {
                return Optional.empty();
            }
            return Optional.of(new Unit(clean, 1L));
        }
        String base = c.group("base").trim();
        String tier = SPACES.matcher(c.group("tier").toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
        if (base.isEmpty() || BOSS_FRAGMENT.matcher(base).matches()) {
            return Optional.empty();
        }
        Optional<Unit> stated = statedWorth(lore, base);
        if (stated.isPresent()) {
            return stated;
        }
        Long table = TIER_WORTH.get(tier);
        if (table == null) {
            return Optional.empty();
        }
        return resource(base, lore, catalog, known).map(r -> new Unit(r, table));
    }

    private static Optional<String> resource(String name, List<String> lore, MineCatalog catalog,
                                             java.util.Set<String> known) {
        Optional<String> r = ResourcePickups.resourceName(name, lore, catalog);
        if (r.isPresent()) {
            return r;
        }
        return known != null && known.contains(key(name)) ? Optional.of(name) : Optional.empty();
    }

    private static boolean hasTagLine(List<String> lore) {
        if (lore == null) {
            return false;
        }
        for (String raw : lore) {
            // UNVERIFIED: only Wood's plain tooltip has been seen; other plain resources are taken
            // to carry their world tag the same way. Without it they still count beside a
            // compressed item of theirs.
            if (TAG_LINE.matcher(ServerText.smallCapsAsCapitals(ServerText.strip(raw))).matches()) {
                return true;
            }
        }
        return false;
    }

    /**
     * The worth line in a compressed item's lore. The resource is the item's own name without its
     * tier, as for its plain items, so the tiers of one resource always add up under one name.
     */
    private static Optional<Unit> statedWorth(List<String> lore, String base) {
        if (lore == null) {
            return Optional.empty();
        }
        for (String raw : lore) {
            String line = SPACES.matcher(ServerText.smallCapsAsCapitals(ServerText.strip(raw))).replaceAll(" ").trim();
            Matcher m = WORTH_LINE.matcher(line);
            if (!m.matches()) {
                continue;
            }
            long each = parseGrouped(m.group("n"));
            if (each <= 0L) {
                continue;
            }
            // UNVERIFIED: the worth line is taken to name the item's own resource, as on every item
            // seen (Obelisk, Pine Tree); a line naming another would still be counted as the item.
            return Optional.of(new Unit(base, each));
        }
        return Optional.empty();
    }

    /** "16,777,216" or "16.777.216": digits only, -1 when beyond a long. */
    private static long parseGrouped(String n) {
        String digits = n.replace(",", "").replace(".", "");
        if (digits.length() > 18) {
            return -1L;
        }
        return Long.parseLong(digits);
    }

    /**
     * Every resource carried and how much of it, by currency as the item spells it. A plain item
     * that the catalog does not know still counts when a compressed item of the same resource is
     * carried, which proves it is one.
     */
    public static Map<String, Long> totals(List<ResourcePickups.Item> items, MineCatalog catalog) {
        return totals(items, catalog, java.util.Set.of());
    }

    public static Map<String, Long> totals(List<ResourcePickups.Item> items, MineCatalog catalog,
                                           java.util.Set<String> known) {
        Map<String, Long> byKey = new LinkedHashMap<>();
        Map<String, String> spelling = new LinkedHashMap<>();
        Map<String, Long> unplaced = new LinkedHashMap<>();
        if (items == null) {
            return Map.of();
        }
        for (ResourcePickups.Item item : items) {
            if (item == null || item.count() <= 0) {
                continue;
            }
            String clean = item.name() == null ? "" : ResourcePickups.cleanName(item.name());
            Optional<Unit> unit = unitOfClean(clean, item.lore(), catalog, known);
            if (unit.isEmpty()) {
                if (!clean.isEmpty() && !clean.contains("[") && !COMPRESSED.matcher(clean).matches()) {
                    unplaced.merge(key(clean), (long) item.count(), InventoryResources::add);
                }
                continue;
            }
            String k = key(unit.get().currency());
            spelling.putIfAbsent(k, unit.get().currency());
            byKey.merge(k, times(unit.get().each(), item.count()), InventoryResources::add);
        }
        unplaced.forEach((k, count) -> {
            if (byKey.containsKey(k)) {
                byKey.merge(k, count, InventoryResources::add);
            }
        });
        Map<String, Long> out = new LinkedHashMap<>();
        byKey.forEach((k, total) -> out.put(spelling.get(k), total));
        return out;
    }

    /**
     * Totals from this scan, once they can be trusted. Empty while nothing changed.
     *
     * The server merges 64 of a tier into one of the next, and a scan between the two slot
     * updates would see a resource short by a whole stack's worth for a moment. So a resource
     * going down is only taken when the scan before saw it down too; going up is taken at once.
     * Waiting for two equal scans instead froze the bars for as long as the player kept mining,
     * since every scan then differs from the one before.
     *
     * An inventory with nothing at all in it is passed over: a player on MineRefine always has a
     * pickaxe, so that is one not synced yet, right after joining or a world change. One with
     * items but no resource is only taken when {@code noneAllowed}, after a shop was open: in a
     * hub or lobby every bar would read 0 and be saved that way.
     */
    public Optional<Map<String, Long>> observe(List<ResourcePickups.Item> items, MineCatalog catalog,
                                               java.util.Set<String> known, boolean noneAllowed) {
        if (items == null || items.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Long> now = totals(items, catalog, known);
        Map<String, Long> before = lastScan;
        lastScan = now;
        if (now.equals(settled) || (now.isEmpty() && !noneAllowed)) {
            return Optional.empty();
        }
        if (settled != null) {
            for (String currency : droppedBelow(settled, now)) {
                if (before == null || !droppedBelow(settled, before).contains(currency)) {
                    return Optional.empty();
                }
            }
        } else if (before == null || !droppedBelow(before, now).isEmpty()) {
            // The first count: taken from the second scan on, unless it fell since the first.
            return Optional.empty();
        }
        settled = now;
        return Optional.of(now);
    }

    /** The resources {@code scan} has less of than {@code base}, missing ones counting as 0. */
    private static java.util.Set<String> droppedBelow(Map<String, Long> base, Map<String, Long> scan) {
        java.util.Set<String> out = new java.util.HashSet<>();
        base.forEach((currency, amount) -> {
            if (scan.getOrDefault(currency, 0L) < amount) {
                out.add(currency);
            }
        });
        return out;
    }

    /** The last settled totals, empty before any. */
    public Map<String, Long> settled() {
        return settled == null ? Map.of() : settled;
    }

    public boolean hasSettled() {
        return settled != null;
    }

    /** Forget the inventory, after a disconnect: the next one may be another server's. */
    public void reset() {
        lastScan = null;
        settled = null;
    }

    private static String key(String currency) {
        return SPACES.matcher(currency.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }

    private static long times(long each, int count) {
        return each > Long.MAX_VALUE / Math.max(1, count) ? Long.MAX_VALUE : each * count;
    }

    private static long add(long a, long b) {
        return a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b;
    }
}
