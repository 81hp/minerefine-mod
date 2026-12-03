package minerefinehud;

import minerefinehud.hud.HudModel;
import minerefinehud.hud.HudStyle;
import minerefinehud.hud.PanelPainter;
import minerefinehud.hud.Theme;
import minerefinehud.tung.TungMode;

import java.util.List;

/** The secret Tung Tung Tung mode: what it renames, recolours, where it draws and when it drums. */
public final class TungTests {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        startsOff();
        togglesOnAndOff();
        renamesOnlyListedTitles();
        retitleLeavesOtherLinesAlone();
        coloursOnlyWhileOn();
        oldThemesStayBlack();
        painterUsesWoodBackground();
        pictureFitsBesidePanels();
        textureMatchesCode();
        filledUpOnlyOnCrossing();
        filledUpForgetsOnToggle();
        TungMode.set(false);
        System.out.println("passed: " + passed + "   failed: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void startsOff() {
        check("off at launch", !TungMode.on());
        check("titles untouched while off", TungMode.title("Bosses").equals("Bosses"));
    }

    private static void togglesOnAndOff() {
        TungMode.set(false);
        check("first click turns it on", TungMode.toggle());
        check("on", TungMode.on());
        check("second click turns it off", !TungMode.toggle());
        check("off", !TungMode.on());
    }

    private static void renamesOnlyListedTitles() {
        TungMode.set(true);
        String[][] pairs = {
                {"Bosses", "Sahur Bosses"}, {"Progress", "Tung Progress"}, {"Stats", "Tung Stats"},
                {"Rare drops", "Sahur Loot"}, {"Beacon Mine", "Beacon Tung"}, {"Outposts", "Tung Outposts"},
                {"Turret levels", "Tung Turrets"}, {"MineRefine HUD settings", "Tung Tung Tung Settings"},
        };
        for (String[] p : pairs) {
            check(p[0] + " -> " + p[1], TungMode.title(p[0]).equals(p[1]));
        }
        check("a mine's name stays", TungMode.title("Jade Mine").equals("Jade Mine"));
        check("case matters, no partial match", TungMode.title("bosses").equals("bosses")
                && TungMode.title("Bosses (all)").equals("Bosses (all)"));
        check("null stays null", TungMode.title(null) == null);
        TungMode.set(false);
    }

    private static void retitleLeavesOtherLinesAlone() {
        List<HudModel.Line> lines = List.of(
                HudModel.Line.header("Stats", "item:nether_star"),
                HudModel.Line.of("Bosses", HudModel.Style.LABEL),
                HudModel.Line.of("Jade Mine", HudModel.Style.HEADER));
        TungMode.set(false);
        check("off: the same list back", TungMode.retitle(lines) == lines);
        TungMode.set(true);
        List<HudModel.Line> out = TungMode.retitle(lines);
        check("header renamed", out.get(0).text().equals("Tung Stats"));
        check("header keeps its icon", out.get(0).icon().equals("item:nether_star"));
        check("header keeps its kind", out.get(0).kind() == HudModel.Kind.HEADER);
        check("a non-header line with a title's text stays", out.get(1).text().equals("Bosses"));
        check("the mine's header stays", out.get(2).text().equals("Jade Mine"));
        check("input not changed", lines.get(0).text().equals("Stats"));
        List<HudModel.Line> mine = List.of(HudModel.Line.of("Jade Mine", HudModel.Style.HEADER));
        check("nothing to rename: same list", TungMode.retitle(mine) == mine);
        check("null passes", TungMode.retitle(null) == null);
        TungMode.set(false);
    }

    private static void coloursOnlyWhileOn() {
        Theme mine = Theme.defaults();
        TungMode.set(false);
        check("off: the player's theme", TungMode.theme(mine) == mine);
        check("off: the player's accent", TungMode.menuAccent(0xFF123456) == 0xFF123456);
        check("off: the player's background", TungMode.menuBackground(0xFF654321) == 0xFF654321);
        TungMode.set(true);
        check("on: wood", TungMode.theme(mine) == TungMode.WOOD);
        check("on: wood accent", TungMode.menuAccent(0xFF123456) == TungMode.MENU_ACCENT);
        check("on: wood background", TungMode.menuBackground(0xFF654321) == TungMode.MENU_BACKGROUND);
        check("wood bar fades", TungMode.WOOD.barFades());
        check("wood panel is not black", TungMode.WOOD.panel() != Theme.BLACK);
        TungMode.set(false);
    }

    private static void oldThemesStayBlack() {
        check("defaults are on black", Theme.defaults().panel() == Theme.BLACK);
        check("background at 60% unchanged", Theme.defaults().panelBackground(60) == Theme.background(60));
    }

    private static void painterUsesWoodBackground() {
        List<HudModel.Line> lines = List.of(HudModel.Line.of("Bosses", HudModel.Style.HEADER),
                HudModel.Line.of("Ruby Golem 3m", HudModel.Style.VALUE));
        for (HudStyle.Background bg : HudStyle.Background.values()) {
            PanelPainter.Painted normal = PanelPainter.paint(lines, HudStyle.defaults(), bg, 60, Theme.defaults(),
                    String::length);
            PanelPainter.Painted wood = PanelPainter.paint(lines, HudStyle.defaults(), bg, 60, TungMode.WOOD,
                    String::length);
            boolean normalBark = has(normal, TungMode.WOOD.panelBackground(60));
            boolean woodBark = has(wood, TungMode.WOOD.panelBackground(60));
            check(bg + ": normal theme has no bark", !normalBark);
            check(bg + ": wood theme uses bark", bg == HudStyle.Background.NONE ? !woodBark : woodBark);
            check(bg + ": same size", normal.width() == wood.width() && normal.height() == wood.height());
        }
    }

    private static boolean has(PanelPainter.Painted p, int color) {
        for (PanelPainter.Op op : p.ops()) {
            if (op instanceof PanelPainter.Fill f && f.color() == color) {
                return true;
            }
            if (op instanceof PanelPainter.Round r && r.top() == color) {
                return true;
            }
        }
        return false;
    }

    private static void pictureFitsBesidePanels() {
        check("width keeps the shape", TungMode.widthFor(176) == 128 && TungMode.widthFor(44) == 32);
        check("width never 0", TungMode.widthFor(1) >= 1);

        // A mine panel on the right side of a 480x270 GUI: the picture on its left, as tall as it.
        TungMode.Box b = TungMode.beside(380, 10, 96, 60, 480, 270).orElseThrow();
        check("left of the panel", b.x() + b.width() <= 380 && b.x() >= 0);
        check("as tall as the panel", b.height() == 60 && b.width() == TungMode.widthFor(60));
        check("level with the panel", b.y() == 10);

        // Against the left edge: on the right instead.
        TungMode.Box r = TungMode.beside(2, 10, 96, 60, 480, 270).orElseThrow();
        check("right of a panel at the left edge", r.x() >= 98 && r.x() + r.width() <= 480);

        // A panel filling the whole width: nowhere to go.
        check("no room on either side", TungMode.beside(0, 0, 480, 60, 480, 270).isEmpty());

        // A tiny panel still gets a readable picture.
        TungMode.Box t = TungMode.beside(300, 10, 50, 9, 480, 270).orElseThrow();
        check("never smaller than the minimum", t.height() == TungMode.MIN_HEIGHT);

        // Near the bottom: kept on screen.
        TungMode.Box low = TungMode.beside(300, 260, 50, 40, 480, 270).orElseThrow();
        check("kept on screen at the bottom", low.y() + low.height() <= 270 && low.y() >= 0);

        // Taller than the screen: clamped.
        TungMode.Box tall = TungMode.beside(300, 0, 50, 500, 480, 270).orElseThrow();
        check("never taller than the screen", tall.height() == 270 && tall.y() == 0);
    }

    private static void textureMatchesCode() {
        // On the class path under Gradle; from the project folder under tools/run-core-tests.sh.
        String name = "assets/minerefine-hud/textures/gui/tung.png";
        try (var in = TungTests.class.getClassLoader().getResource(name) != null
                ? TungTests.class.getClassLoader().getResourceAsStream(name)
                : java.nio.file.Files.newInputStream(java.nio.file.Path.of("src/main/resources", name))) {
            byte[] head = in.readNBytes(24);
            boolean isPng = head.length == 24 && (head[0] & 0xFF) == 0x89 && head[1] == 'P' && head[2] == 'N'
                    && head[3] == 'G';
            int w = java.nio.ByteBuffer.wrap(head, 16, 4).getInt();
            int h = java.nio.ByteBuffer.wrap(head, 20, 4).getInt();
            check("tung.png is a PNG", isPng);
            check("tung.png is the size the code draws", w == TungMode.TEXTURE_W && h == TungMode.TEXTURE_H);
        } catch (java.io.IOException e) {
            check("tung.png is in the assets: " + e, false);
        }
    }

    private static void filledUpOnlyOnCrossing() {
        TungMode.set(false);
        check("off: never", !TungMode.filledUp("a", 0.5) && !TungMode.filledUp("a", 1.0));
        TungMode.set(true);
        check("first seen full: no drum", !TungMode.filledUp("Jade|Sword", 1.0));
        check("stays full: no drum", !TungMode.filledUp("Jade|Sword", 1.0));
        check("first seen half: no drum", !TungMode.filledUp("Jade|Pickaxe", 0.5));
        check("still half: no drum", !TungMode.filledUp("Jade|Pickaxe", 0.6));
        check("reaches full: drum", TungMode.filledUp("Jade|Pickaxe", 1.0));
        check("next frame full: no second drum", !TungMode.filledUp("Jade|Pickaxe", 1.0));
        check("drops (bought), then fills again: drum again",
                !TungMode.filledUp("Jade|Pickaxe", 0.1) && TungMode.filledUp("Jade|Pickaxe", 1.0));
        check("rounding just under 1 counts as full",
                !TungMode.filledUp("Jade|Axe", 0.4) && TungMode.filledUp("Jade|Axe", 0.99999));
        check("another mine's bar is its own", !TungMode.filledUp("Ruby|Pickaxe", 1.0));
        check("NaN ignored", !TungMode.filledUp("Jade|Boots", Double.NaN));
        check("null key ignored", !TungMode.filledUp(null, 1.0));
        TungMode.set(false);
    }

    private static void filledUpForgetsOnToggle() {
        TungMode.set(true);
        TungMode.filledUp("Jade|Helmet", 0.5);
        TungMode.toggle();
        TungMode.toggle();
        check("after turning off and on, a full bar is first seen again", !TungMode.filledUp("Jade|Helmet", 1.0));
        for (int i = 0; i < 300; i++) {
            TungMode.filledUp("bar" + i, 0.5);
        }
        check("many bars: still works", !TungMode.filledUp("new", 0.2) && TungMode.filledUp("new", 1.0));
        TungMode.set(false);
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
