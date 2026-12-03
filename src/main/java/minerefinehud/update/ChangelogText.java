package minerefinehud.update;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a GitHub release's markdown notes into plain lines for the changelog screen.
 *
 * The notes CI writes are "## Changes" with one bullet per commit ("- 1.8.0: resource bars ..."),
 * then a "## Which jar do I need?" table that is the same in every release. Releases before CI
 * wrote them are free text with headings and bold. Minecraft draws neither markdown nor emoji, so
 * both are taken out; bullets become "• ".
 */
public final class ChangelogText {

    /** Starts every bullet line the screen indents. */
    public static final String BULLET = "• ";

    private static final Pattern HEADING = Pattern.compile("^\\s{0,3}(#{1,6})\\s+(.*?)\\s*#*\\s*$");
    private static final Pattern ITEM = Pattern.compile("^(\\s*)[-*+]\\s+(.*)$");
    private static final Pattern LINK = Pattern.compile("!?\\[([^\\]]*)]\\(([^)\\s]*)[^)]*\\)");
    private static final Pattern BOLD = Pattern.compile("(\\*\\*|__)(.+?)\\1");
    private static final Pattern ITALIC = Pattern.compile("(?<![\\w*])\\*(?!\\s)(.+?)(?<!\\s)\\*(?![\\w*])");
    private static final Pattern CODE = Pattern.compile("`([^`]*)`");
    private static final Pattern COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);

    private ChangelogText() {
    }

    /**
     * @param version the release's own version, e.g. "1.8.0": its bullet "1.8.0: ..." loses the
     *                number, which the screen already shows above it
     */
    public static List<String> lines(String markdown, String version) {
        List<String> out = new ArrayList<>();
        if (markdown == null) {
            return out;
        }
        String text = COMMENT.matcher(markdown.replace("\r\n", "\n").replace('\r', '\n')).replaceAll("");
        boolean skipping = false;
        for (String raw : text.split("\n", -1)) {
            Matcher h = HEADING.matcher(raw);
            if (h.matches()) {
                String title = inline(h.group(2));
                String key = title.toLowerCase(Locale.ROOT);
                // The jar table is the same in every release, and "Changes" says nothing the screen
                // does not.
                skipping = key.startsWith("which jar");
                if (!skipping && !key.equals("changes") && !title.isBlank()) {
                    blank(out);
                    out.add(title);
                }
                continue;
            }
            if (skipping) {
                continue;
            }
            String line = raw.stripTrailing();
            if (line.isBlank()) {
                blank(out);
                continue;
            }
            String trimmed = line.strip();
            if (trimmed.startsWith("|") || trimmed.matches("[-=*_ ]{3,}")
                    || trimmed.toLowerCase(Locale.ROOT).startsWith("**full changelog**")) {
                continue;
            }
            Matcher item = ITEM.matcher(line);
            if (item.matches()) {
                String body = inline(item.group(2));
                // Build changes ("CI: ...") were left out of release notes from 1.3.0 on; older
                // releases still list them, and they mean nothing to a player.
                if (body.regionMatches(true, 0, "CI:", 0, 3)) {
                    continue;
                }
                if (version != null && !version.isEmpty() && body.startsWith(version + ":")) {
                    body = body.substring(version.length() + 1).strip();
                }
                if (body.isEmpty()) {
                    continue;
                }
                body = capitalise(body);
                out.add((item.group(1).length() >= 2 ? "  " : "") + BULLET + body);
                continue;
            }
            String plain = inline(trimmed);
            if (!plain.isEmpty()) {
                // Text indented under a bullet stays with it.
                out.add(line.startsWith("  ") && !out.isEmpty() && out.get(out.size() - 1).contains(BULLET)
                        ? "  " + plain : plain);
            }
        }
        while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) {
            out.remove(out.size() - 1);
        }
        while (!out.isEmpty() && out.get(0).isEmpty()) {
            out.remove(0);
        }
        return out;
    }

    /** One blank line between blocks, never two, and none at the top. */
    private static void blank(List<String> out) {
        if (!out.isEmpty() && !out.get(out.size() - 1).isEmpty()) {
            out.add("");
        }
    }

    /** Links to their text, bold, italics and code to plain text, emoji out. */
    static String inline(String s) {
        String t = LINK.matcher(s).replaceAll(m -> Matcher.quoteReplacement(m.group(1).isEmpty() ? m.group(2) : m.group(1)));
        t = BOLD.matcher(t).replaceAll(m -> Matcher.quoteReplacement(m.group(2)));
        t = ITALIC.matcher(t).replaceAll(m -> Matcher.quoteReplacement(m.group(1)));
        t = CODE.matcher(t).replaceAll(m -> Matcher.quoteReplacement(m.group(1)));
        StringBuilder b = new StringBuilder(t.length());
        t.codePoints().forEach(cp -> {
            // Minecraft's font has no emoji and draws a box for each: outside the basic plane,
            // the variation selector that follows many, and the joiner between them.
            if (cp > 0xFFFF || cp == 0xFE0F || cp == 0x200D || Character.isISOControl(cp)) {
                return;
            }
            b.appendCodePoint(cp);
        });
        return b.toString().replaceAll("\\s{2,}", " ").strip();
    }

    private static String capitalise(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }
}
