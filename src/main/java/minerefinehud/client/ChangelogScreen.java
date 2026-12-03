package minerefinehud.client;

import minerefinehud.update.ReleasePicker;
import minerefinehud.update.TextWrap;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * What changed in the mod since the version that ran before, from the GitHub release notes:
 * one block per version, newest first, scrolled with the mouse wheel. Opened once by
 * {@link ChangelogClient}.
 *
 * VERSION SENSITIVE for the Screen and Button API only.
 */
public final class ChangelogScreen extends Screen {

    private static final int TOP = 34;
    private static final int LINE_H = 11;
    private static final int PAD = 10;
    private static final int MAX_W = 380;

    private static final int WHITE = 0xFFFFFFFF;
    private static final int MUTED = 0xFFAAAAAA;
    private static final int PANEL = 0xE0182221;

    private final Screen parent;
    private final List<ReleasePicker.Notes> notes;
    private final int accent;
    private final Runnable onRead;

    /** Laid out for the current window width in init. */
    private final List<Row> rows = new ArrayList<>();
    private int scroll;

    private record Row(String text, int color) {
    }

    /** @param onRead run when the player closes it, so it counts as read only then */
    public ChangelogScreen(Screen parent, List<ReleasePicker.Notes> notes, int accent, Runnable onRead) {
        super(Component.literal("What's new in MineRefine HUD"));
        this.parent = parent;
        this.notes = List.copyOf(notes);
        this.accent = accent;
        this.onRead = onRead;
    }

    private int panelWidth() {
        return Math.min(MAX_W, this.width - 40);
    }

    private int viewTop() {
        return TOP;
    }

    private int viewBottom() {
        return this.height - 36;
    }

    @Override
    protected void init() {
        rows.clear();
        int textW = Math.max(40, panelWidth() - PAD * 2);
        for (ReleasePicker.Notes n : notes) {
            if (!rows.isEmpty()) {
                rows.add(new Row("", WHITE));
            }
            rows.add(new Row("Version " + n.version(), accent));
            for (String line : n.lines()) {
                for (String part : TextWrap.wrap(line, textW, this.font::width)) {
                    rows.add(new Row(part, WHITE));
                }
            }
        }
        scroll = clamp(scroll);
        int mid = this.width / 2;
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose())
                .bounds(mid - 60, this.height - 28, 120, 20).build());
    }

    private int contentHeight() {
        return rows.size() * LINE_H + PAD * 2;
    }

    private int clamp(int value) {
        int max = Math.max(0, contentHeight() - (viewBottom() - viewTop()));
        return Math.max(0, Math.min(max, value));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (verticalAmount != 0.0) {
            scroll = clamp(scroll - (int) Math.round(verticalAmount * LINE_H * 3));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // Background is drawn by renderWithTooltip; see HudPositionScreen for why not here.
        super.extractRenderState(context, mouseX, mouseY, delta);
        int mid = this.width / 2;
        context.centeredText(this.font, this.title, mid, 14, WHITE);

        int w = panelWidth();
        int left = mid - w / 2;
        int top = viewTop();
        int bottom = viewBottom();
        int height = Math.min(bottom - top, contentHeight());
        context.fill(left, top, left + w, top + height, PANEL);
        context.fill(left, top, left + w, top + 1, accent);

        // Rows are drawn whole or not at all, so nothing spills past the panel without clipping.
        int y = top + PAD - scroll;
        for (Row row : rows) {
            if (y >= top + 2 && y + LINE_H <= top + height) {
                context.text(this.font, row.text(), left + PAD, y, row.color(), false);
            }
            y += LINE_H;
        }

        // A thin bar on the right when there is more than fits.
        int overflow = contentHeight() - (bottom - top);
        if (overflow > 0) {
            int track = height - 4;
            int thumb = Math.max(12, track * (bottom - top) / contentHeight());
            int at = top + 2 + (track - thumb) * scroll / overflow;
            context.fill(left + w - 4, at, left + w - 2, at + thumb, MUTED);
        }
    }

    @Override
    public void onClose() {
        onRead.run();
        if (this.minecraft != null) {
            Compat.setScreen(this.minecraft, parent);
        }
    }
}
