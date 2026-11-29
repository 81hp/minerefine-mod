package minerefinehud.progress;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * How much of each mine's resource the player has, as last reported by the server.
 *
 * Keyed by the currency name the shop prints ("Debris" in "Debris x1.96B"), because that is what
 * a price is denominated in, so a price and a balance can always be matched without guessing.
 * Newest reading wins whatever its source, except for mine resources once the inventory has been
 * counted: what is carried is then the balance, exactly, and a resource not carried has 0. A
 * shop's rounded figure or one saved from last session no longer stands in for it.
 */
public final class ResourceBalances {

    public record Reading(long amount, long seenAt) {}

    private final Map<String, Reading> byCurrency = new HashMap<>();

    /** What the inventory holds, keyed like byCurrency, or null before it has been counted. */
    private Map<String, Reading> carried;
    /** The currencies the inventory count speaks for, carried or not. */
    private final Set<String> counted = new HashSet<>();
    private long carriedAt;

    /**
     * The resources carried now, from {@link InventoryResources}. They, and every currency in
     * {@code resources} (the mines' resources, whether carried or not), take their balance from
     * the inventory from now on. Fragments and items keep theirs: they are not counted here.
     *
     * @param resources each mine's resource under every spelling it goes by ("Pine" and
     *                  "Pine Tree", "Sulfur" and "Sulfer"): what is carried under one is the
     *                  balance of all, or the shop's spelling would read 0 with billions carried
     */
    public void setCarried(Map<String, Long> totals, Collection<? extends Collection<String>> resources, long nowMs) {
        Map<String, Long> amounts = new HashMap<>();
        totals.forEach((currency, amount) -> {
            if (currency != null && !currency.isBlank() && amount != null && amount >= 0L) {
                amounts.merge(key(currency), amount, ResourceBalances::add);
            }
        });
        Map<String, Reading> next = new HashMap<>();
        amounts.forEach((k, amount) -> next.put(k, new Reading(amount, nowMs)));
        counted.addAll(amounts.keySet());
        if (resources != null) {
            for (Collection<String> group : resources) {
                Set<String> keys = new HashSet<>();
                for (String name : group) {
                    if (name != null && !name.isBlank() && !key(name).endsWith(" fragment")) {
                        keys.add(key(name));
                    }
                }
                counted.addAll(keys);
                if (keys.stream().anyMatch(amounts::containsKey)) {
                    long sum = keys.stream().mapToLong(k -> amounts.getOrDefault(k, 0L)).reduce(0L, ResourceBalances::add);
                    keys.forEach(k -> next.put(k, new Reading(sum, nowMs)));
                }
            }
        }
        carried = next;
        carriedAt = nowMs;
    }

    private static long add(long a, long b) {
        return a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b;
    }

    /**
     * After a disconnect: the last count becomes an ordinary reading, so the bars keep it until
     * the next server's inventory is counted, rather than going back to an older figure.
     */
    public void clearCarried() {
        if (carried == null) {
            return;
        }
        for (String k : counted) {
            Reading r = carried.get(k);
            byCurrency.put(k, r != null ? r : new Reading(0L, carriedAt));
        }
        carried = null;
        counted.clear();
    }

    public void update(String currency, long amount, long nowMs) {
        if (currency == null || currency.isBlank() || amount < 0L) {
            return;
        }
        byCurrency.put(key(currency), new Reading(amount, nowMs));
    }

    /**
     * Puts back what a currency held before a reading that turned out to be another resource's,
     * or removes it if it held nothing.
     */
    public void restore(String currency, Optional<Reading> before) {
        if (currency == null || currency.isBlank()) {
            return;
        }
        if (before.isPresent()) {
            byCurrency.put(key(currency), before.get());
        } else {
            byCurrency.remove(key(currency));
        }
    }

    public Optional<Reading> get(String currency) {
        if (currency == null) {
            return Optional.empty();
        }
        String k = key(currency);
        if (carried != null && counted.contains(k)) {
            return Optional.of(carried.getOrDefault(k, new Reading(0L, carriedAt)));
        }
        return Optional.ofNullable(byCurrency.get(k));
    }

    /** Every balance known, as {@link #get} reports it. */
    public Map<String, Reading> all() {
        Map<String, Reading> out = new LinkedHashMap<>(byCurrency);
        if (carried != null) {
            for (String k : counted) {
                out.put(k, carried.getOrDefault(k, new Reading(0L, carriedAt)));
            }
        }
        return Map.copyOf(out);
    }

    private static String key(String currency) {
        return currency.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }
}
