package minerefinehud.hud;

import minerefinehud.hud.HudModel.Line;
import minerefinehud.hud.HudModel.Style;

import java.util.ArrayList;
import java.util.List;

/** What the Christmas panel says: logs and stars per hour while chopping. No Minecraft types. */
public final class ChristmasHud {

    private ChristmasHud() {
    }

    /**
     * @param logsPerHour  every log kind together per hour, NaN while too little is measured
     * @param logsSession  logs gained this session
     * @param starsPerHour stars per hour, NaN while too little is measured
     * @param starsSession stars gained this session
     * @param showLogs     the Logs/h row is on
     * @param showStars    the Stars/h row is on
     */
    public record Figures(double logsPerHour, double logsSession, double starsPerHour, double starsSession,
                          boolean showLogs, boolean showStars) {}

    public static List<Line> panel(Figures f) {
        List<Line> lines = new ArrayList<>();
        lines.add(Line.header("Christmas", "item:oak_log"));
        if (!f.showLogs() && !f.showStars()) {
            lines.add(Line.of("Logs/h and Stars/h are off", Style.DIM));
            return lines;
        }
        if (f.showLogs()) {
            lines.add(ExtrasHud.figures(HudModel.Kind.ROW, "Logs/h", "", rate(f.logsPerHour()),
                    session(f.logsSession())));
        }
        if (f.showStars()) {
            lines.add(ExtrasHud.figures(HudModel.Kind.ROW, "Stars/h", "", rate(f.starsPerHour()),
                    session(f.starsSession())));
        }
        return lines;
    }

    /** "…" for the first minute, while one lucky log would swing it. */
    private static String rate(double perHour) {
        return Double.isNaN(perHour) ? "…" : ExtrasHud.compact(Math.max(0.0, perHour));
    }

    /** "+2.3k" gained this session, or nothing before the first gain. */
    private static String session(double gained) {
        return gained > 0.0 ? "+" + ExtrasHud.compact(gained) : "";
    }
}
