package minerefinehud.update;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Word wrap with the game's font widths passed in, so it is tested without the game. A bullet's
 * following lines are indented to its text, not its dot.
 */
public final class TextWrap {

    private TextWrap() {
    }

    public static List<String> wrap(String line, int maxWidth, ToIntFunction<String> width) {
        List<String> out = new ArrayList<>();
        if (line == null || line.isEmpty()) {
            out.add("");
            return out;
        }
        int lead = 0;
        while (lead < line.length() && line.charAt(lead) == ' ') {
            lead++;
        }
        String indent = line.substring(0, lead);
        if (line.startsWith(ChangelogText.BULLET, lead)) {
            indent += " ".repeat(Math.max(1, (width.applyAsInt(ChangelogText.BULLET) + width.applyAsInt(" ") - 1)
                    / Math.max(1, width.applyAsInt(" "))));
        }
        StringBuilder current = new StringBuilder(line.substring(0, lead));
        boolean empty = true;
        String rest0 = line.substring(lead);
        // The dot always stays on the first line with the text, never alone above it.
        if (rest0.startsWith(ChangelogText.BULLET)) {
            current.append(ChangelogText.BULLET);
            rest0 = rest0.substring(ChangelogText.BULLET.length());
        }
        for (String word : rest0.split(" ")) {
            if (word.isEmpty()) {
                continue;
            }
            String tryLine = empty ? current + word : current + " " + word;
            boolean bulletOnly = empty && current.toString().endsWith(ChangelogText.BULLET);
            if (width.applyAsInt(tryLine) <= maxWidth) {
                current = new StringBuilder(tryLine);
                empty = false;
                continue;
            }
            if (!empty && !bulletOnly) {
                out.add(current.toString());
                current = new StringBuilder(indent);
            }
            // A word longer than the whole line (a long link) is cut wherever it has to be.
            String rest = word;
            while (width.applyAsInt(current + rest) > maxWidth && rest.length() > 1) {
                int fit = rest.length() - 1;
                while (fit > 1 && width.applyAsInt(current + rest.substring(0, fit)) > maxWidth) {
                    fit--;
                }
                out.add(current + rest.substring(0, fit));
                current = new StringBuilder(indent);
                rest = rest.substring(fit);
            }
            current.append(rest);
            empty = false;
        }
        out.add(current.toString());
        return out;
    }
}
