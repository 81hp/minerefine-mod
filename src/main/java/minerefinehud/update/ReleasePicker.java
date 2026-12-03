package minerefinehud.update;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Picks the release to update to, and the releases a changelog covers, from GitHub's list.
 */
public final class ReleasePicker {

    private ReleasePicker() {
    }

    /** What to download: the release and its jar for the Minecraft version being played. */
    public record Update(Release release, Version version, Release.Asset asset) {
    }

    /** One version's notes in the changelog. */
    public record Notes(String version, List<String> lines) {
    }

    /** "minerefine-mod-1.8.0+26.2.jar", as the build names it. */
    public static String jarName(String baseName, String version, String minecraft) {
        return baseName + "-" + version + "+" + minecraft + ".jar";
    }

    /**
     * The newest published release that is newer than {@code current} and has a jar for
     * {@code minecraft}, with a SHA-256 to check it against, served from the repo's own release
     * downloads. A newer release without a jar for this Minecraft version (one that dropped it) is
     * passed over for an older one that has it.
     *
     * @param downloadPrefix e.g. "https://github.com/81hp/minerefine-mod/releases/download/":
     *                       anything served from elsewhere is refused
     */
    public static Optional<Update> newest(List<Release> releases, Version current, String baseName,
                                          String minecraft, String downloadPrefix) {
        Update best = null;
        for (Release r : releases) {
            if (r == null || !r.published()) {
                continue;
            }
            Optional<Version> v = Version.parse(r.tag());
            if (v.isEmpty() || !v.get().newerThan(current)) {
                continue;
            }
            if (best != null && !v.get().newerThan(best.version())) {
                continue;
            }
            String want = jarName(baseName, r.versionText(), minecraft);
            for (Release.Asset a : r.assets()) {
                if (a != null && want.equals(a.name()) && trusted(a, downloadPrefix)) {
                    best = new Update(r, v.get(), a);
                    break;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    private static boolean trusted(Release.Asset a, String downloadPrefix) {
        return a.url() != null && under(a.url(), downloadPrefix)
                && a.sha256() != null && a.sha256().matches("[0-9a-f]{64}")
                && a.size() > 0
                // Used as a file name in the mods folder: nothing that could leave it.
                && a.name().matches("[A-Za-z0-9._+-]+") && !a.name().contains("..");
    }

    /**
     * The URL is below the prefix on the same scheme and host once "." and ".." are resolved:
     * ".../releases/download/../../../other/repo/x.jar" starts with the prefix as text, but is not.
     */
    static boolean under(String url, String prefix) {
        try {
            java.net.URI u = java.net.URI.create(url).normalize();
            java.net.URI p = java.net.URI.create(prefix).normalize();
            return u.getScheme() != null && u.getScheme().equalsIgnoreCase(p.getScheme())
                    && u.getRawAuthority() != null && u.getRawAuthority().equalsIgnoreCase(p.getRawAuthority())
                    && u.getRawPath() != null && p.getRawPath() != null
                    && u.getRawPath().startsWith(p.getRawPath()) && !u.getRawPath().contains("/../")
                    && u.getRawQuery() == null && u.getRawFragment() == null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * The notes to show after moving from {@code from} to {@code to}: every published release
     * newer than {@code from} up to and including {@code to}, newest first. Without a {@code from}
     * (the first launch with a changelog, or a downgrade), only {@code to}'s own notes.
     */
    public static List<Notes> changelog(List<Release> releases, Optional<Version> from, Version to) {
        boolean span = from.isPresent() && to.newerThan(from.get());
        List<Release> picked = new ArrayList<>();
        for (Release r : releases) {
            if (r == null || !r.published()) {
                continue;
            }
            Optional<Version> v = Version.parse(r.tag());
            if (v.isEmpty() || v.get().newerThan(to)) {
                continue;
            }
            if (span ? v.get().newerThan(from.get()) : v.get().equals(to)) {
                picked.add(r);
            }
        }
        picked.sort(Comparator.comparing((Release r) -> Version.parse(r.tag()).orElseThrow()).reversed());
        List<Notes> out = new ArrayList<>();
        java.util.Set<Version> seen = new java.util.HashSet<>();
        for (Release r : picked) {
            if (seen.add(Version.parse(r.tag()).orElseThrow())) {
                out.add(new Notes(r.versionText(), ChangelogText.lines(r.body(), r.versionText())));
            }
        }
        return out;
    }

    /** The hex of "sha256:abc..." as GitHub writes an asset's digest, lower case; empty for anything else. */
    public static String sha256Of(String digest) {
        if (digest == null) {
            return "";
        }
        String d = digest.trim().toLowerCase(Locale.ROOT);
        return d.startsWith("sha256:") ? d.substring("sha256:".length()) : "";
    }
}
