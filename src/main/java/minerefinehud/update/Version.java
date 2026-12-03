package minerefinehud.update;

import java.util.Arrays;
import java.util.Optional;

/**
 * A plain release number like 1.8.0, read from a tag ("V1.8.0"), the mod's own version, or a jar
 * name's version part ("1.8.0+26.2"). Compared number by number, so 1.10.0 is newer than 1.9.0
 * where comparing text would say otherwise.
 */
public final class Version implements Comparable<Version> {

    private final int[] parts;

    private Version(int[] parts) {
        this.parts = parts;
    }

    /**
     * Empty for anything that is not one to four dot separated numbers after an optional v or V.
     * Whatever follows a + or - (a Minecraft version, "beta") is ignored.
     */
    public static Optional<Version> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String s = text.trim();
        if (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1);
        }
        int cut = s.length();
        for (char c : new char[] { '+', '-', ' ' }) {
            int at = s.indexOf(c);
            if (at >= 0) {
                cut = Math.min(cut, at);
            }
        }
        s = s.substring(0, cut);
        if (s.isEmpty() || s.startsWith(".") || s.endsWith(".")) {
            return Optional.empty();
        }
        String[] bits = s.split("\\.");
        if (bits.length > 4) {
            return Optional.empty();
        }
        int[] parts = new int[bits.length];
        for (int i = 0; i < bits.length; i++) {
            if (bits[i].isEmpty() || bits[i].length() > 6 || !bits[i].chars().allMatch(Character::isDigit)) {
                return Optional.empty();
            }
            parts[i] = Integer.parseInt(bits[i]);
        }
        return Optional.of(new Version(parts));
    }

    @Override
    public int compareTo(Version other) {
        int n = Math.max(parts.length, other.parts.length);
        for (int i = 0; i < n; i++) {
            int a = i < parts.length ? parts[i] : 0;
            int b = i < other.parts.length ? other.parts[i] : 0;
            if (a != b) {
                return Integer.compare(a, b);
            }
        }
        return 0;
    }

    public boolean newerThan(Version other) {
        return compareTo(other) > 0;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Version v && compareTo(v) == 0;
    }

    @Override
    public int hashCode() {
        // 1.8 and 1.8.0 are equal, so trailing zeros must not change the hash.
        int end = parts.length;
        while (end > 0 && parts[end - 1] == 0) {
            end--;
        }
        return Arrays.hashCode(Arrays.copyOf(parts, end));
    }

    @Override
    public String toString() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                b.append('.');
            }
            b.append(parts[i]);
        }
        return b.toString();
    }
}
