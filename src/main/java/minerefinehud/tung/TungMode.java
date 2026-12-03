package minerefinehud.tung;

import minerefinehud.hud.HudModel;
import minerefinehud.hud.Theme;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The secret Tung Tung Tung Sahur mode: clicking the word "Rate" in the job calculator turns it on
 * and off. While on, the panels and menus are wood coloured, the panel titles are renamed, a
 * drawing of Tung Tung Tung Sahur stands beside the mine panel and in the menus, and a drum plays
 * when it starts and when a progress bar fills up.
 *
 * Kept in memory only, never in the config: every launch starts in the normal look, and the
 * player's own colours are covered while it is on, never changed.
 */
public final class TungMode {

    private static volatile boolean on;

    private TungMode() {
    }

    public static boolean on() {
        return on;
    }

    /** @return true when the mode is on now */
    public static boolean toggle() {
        on = !on;
        FILLED.reset();
        return on;
    }

    public static void set(boolean value) {
        on = value;
        FILLED.reset();
    }

    /**
     * Forgets the bars seen, on joining a server: a bar left at half and found full on return
     * did not fill up while the player watched.
     */
    public static void forgetBars() {
        FILLED.reset();
    }

    // ------------------------------------------------------------------ titles

    /**
     * Panel titles while the mode is on. Only these exact titles change: the mine panel's title is
     * the mine's name, which the player needs, and any title not listed is left as it is.
     */
    static final Map<String, String> TITLES = Map.of(
            "Bosses", "Sahur Bosses",
            "Progress", "Tung Progress",
            "Stats", "Tung Stats",
            "Rare drops", "Sahur Loot",
            "Beacon Mine", "Beacon Tung",
            "Outposts", "Tung Outposts",
            "Turret levels", "Tung Turrets",
            "MineRefine HUD settings", "Tung Tung Tung Settings");

    /** The title as shown: renamed while the mode is on and the title is one of {@link #TITLES}. */
    public static String title(String text) {
        return on ? renamed(text) : text;
    }

    static String renamed(String text) {
        return text == null ? null : TITLES.getOrDefault(text, text);
    }

    /** The panel's lines with its titles renamed, or the same list when nothing changes. */
    public static List<HudModel.Line> retitle(List<HudModel.Line> lines) {
        if (!on || lines == null) {
            return lines;
        }
        List<HudModel.Line> out = null;
        for (int i = 0; i < lines.size(); i++) {
            HudModel.Line l = lines.get(i);
            if (l.kind() != HudModel.Kind.HEADER) {
                continue;
            }
            String to = renamed(l.text());
            if (to == null || to.equals(l.text())) {
                continue;
            }
            if (out == null) {
                out = new ArrayList<>(lines);
            }
            out.set(i, new HudModel.Line(to, l.style(), l.progress(), l.kind(), l.label(), l.labelStyle(),
                    l.cells(), l.icon()));
        }
        return out == null ? lines : out;
    }

    // ------------------------------------------------------------------ colours

    /** Oak and bark: light wood titles, warm text, a log-brown bar that fades lighter. */
    public static final Theme WOOD = new Theme(
            0xFFE8BC7A, // header
            0xFFCDA67C, // label
            0xFFF6E7CF, // value
            0xFF9BD45E, // good
            0xFFE8743F, // warn
            0xFF9A7A58, // dim
            0xFFA8692F, // bar
            0xFF8CC152, // bar done
            0xFF3A2716, // bar track
            0xFF9C6532, // frame
            0xFFDDA862, // bar end
            0xFF5C3B1C, // frame end
            0xFF2A1A0D); // panel: dark bark instead of black

    /** The menus' accent and background in the mode. */
    public static final int MENU_ACCENT = 0xFFDDA862;
    public static final int MENU_BACKGROUND = 0xFF2E1D10;

    public static Theme theme(Theme normal) {
        return on ? WOOD : normal;
    }

    public static int menuAccent(int normal) {
        return on ? MENU_ACCENT : normal;
    }

    public static int menuBackground(int normal) {
        return on ? MENU_BACKGROUND : normal;
    }

    // ------------------------------------------------------------------ the character

    /**
     * Tung Tung Tung Sahur is an original drawing made for the mod, drawn by tools/draw_tung.py
     * into assets/minerefine-hud/textures/gui/tung.png at this size. Drawn scaled down, so it
     * stays smooth at every GUI scale.
     */
    public static final int TEXTURE_W = 128;
    public static final int TEXTURE_H = 176;
    /** Smaller than this and the face is a smudge. */
    public static final int MIN_HEIGHT = 16;

    /** The picture's width at this height, keeping its shape. */
    public static int widthFor(int height) {
        return Math.max(1, Math.round(height * (float) TEXTURE_W / TEXTURE_H));
    }

    /** Where the picture goes: top left corner and size, in GUI pixels. */
    public record Box(int x, int y, int width, int height) {}

    /** Gap between the panel and the picture. */
    static final int BESIDE_GAP = 2;

    /**
     * The picture beside a panel, as tall as the panel: on its left, or on its right when the
     * panel is against the left edge. Empty when it fits on neither side.
     */
    public static java.util.Optional<Box> beside(int px, int py, int pw, int ph, int screenW, int screenH) {
        int height = Math.min(Math.max(ph, MIN_HEIGHT), screenH);
        int width = widthFor(height);
        int x = px - width - BESIDE_GAP;
        if (x < 0) {
            x = px + pw + BESIDE_GAP;
            if (x + width > screenW) {
                return java.util.Optional.empty();
            }
        }
        int y = Math.max(0, Math.min(py, screenH - height));
        return java.util.Optional.of(new Box(x, y, width, height));
    }

    // ------------------------------------------------------------------ bars filling up

    private static final FullWatch FILLED = new FullWatch();

    /**
     * True once, the moment a bar's fill reaches 100% while the mode is on. A bar first seen
     * already full (a mine just walked into, the mode just turned on) does not count: it did not
     * fill up, it was full.
     *
     * @param key the bar, with whatever tells it apart from another of the same name (the mine)
     */
    public static boolean filledUp(String key, double fraction) {
        return on && FILLED.filledUp(key, fraction);
    }

    /** Remembers each bar's last fill to see it cross 100%. */
    static final class FullWatch {
        /** A bar is full at this or above: a fill computed from prices can end at 0.9999999. */
        static final double FULL = 0.9999;
        /** Plenty for every bar of every mine; past it, old ones are forgotten. */
        static final int MAX_BARS = 256;

        private final Map<String, Double> last = new HashMap<>();

        synchronized boolean filledUp(String key, double fraction) {
            if (key == null || Double.isNaN(fraction)) {
                return false;
            }
            if (last.size() >= MAX_BARS && !last.containsKey(key)) {
                last.clear();
            }
            Double before = last.put(key, fraction);
            return before != null && before < FULL && fraction >= FULL;
        }

        synchronized void reset() {
            last.clear();
        }
    }
}
