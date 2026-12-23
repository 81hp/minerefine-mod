package minerefinehud.client;

import minerefinehud.hud.HudLayout;
import minerefinehud.hud.HudModel;
import minerefinehud.hud.HudStyle;
import minerefinehud.hud.PanelPainter;
import minerefinehud.hud.Theme;
import minerefinehud.progress.ProgressPlanner;
import minerefinehud.progress.ProgressSlot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Every setting that is not a position, in one screen, applied the moment it changes.
 *
 * VERSION SENSITIVE for the Screen, Button and EditBox API only. Built from vanilla widgets on
 * purpose: no Cloth Config or Mod Menu dependency to keep in step with Lunar. The look tabs
 * (Style, Colours, Panels) draw their own buttons, sliders and colour picker from plain
 * rectangles and text, which every supported version draws the same way, and show the panels
 * changing as each setting changes. The screen only reads and writes {@link ModConfig}; nothing
 * here decides what the HUD says.
 */
public final class SettingsScreen extends Screen {

    private enum Tab {
        GENERAL("General"), STYLE("Style"), COLOURS("Colours"), PANELS("Panels"), MINE("Mine"),
        BOSSES("Bosses"), PROGRESS("Progress"), CHRISTMAS("Christmas"), EXTRAS("Extras"), TIMERS("Timers");

        final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    /** Example panels to preview the looks on, from {@code SamplePanels}. */
    public record Previews(List<HudModel.Line> mine, List<HudModel.Line> bosses, List<HudModel.Line> progress,
                           List<HudModel.Line> alert, List<HudModel.Line> mining, List<HudModel.Line> stats, List<HudModel.Line> drops,
                           List<HudModel.Line> beacon, List<HudModel.Line> outposts) {}

    private static final int COLUMN_WIDTH = 150;
    /** The "EXP/h" button, which shares its place with the wider "Tokens/h". */
    private static final int XP_WIDTH = 66;
    private static final int ROW_HEIGHT = 22;
    private static final int TOP = 56;

    // The look tabs' own controls, in the design page's colours.
    private static final int UI_CARD = 0xD0141D1C;
    private static final int UI_RAISED = 0xFF1B2726;
    private static final int UI_LINE = 0xFF283836;
    private static final int UI_FG = 0xFFE3ECE8;
    private static final int UI_MUTED = 0xFF8FA49E;
    private static final int UI_OFF = 0xFF4A5856;

    /** The row, hover and line colours, in wood while the Tung Tung Tung mode is on. */
    private static int uiRaised() {
        return minerefinehud.tung.TungMode.on() ? 0xFF3A2614 : UI_RAISED;
    }

    private static int uiHover(int normal) {
        // Wood at the same see-through as the colour it stands in for.
        return minerefinehud.tung.TungMode.on() ? (normal & 0xFF000000) | 0x4E341C : normal;
    }

    private static int uiLine() {
        return minerefinehud.tung.TungMode.on() ? 0xFF54381F : UI_LINE;
    }
    private static final int DEFAULT_ACCENT = 0xFFFFD24A;
    private static final int DEFAULT_MENU_BACKGROUND = 0xFF182221;

    /** Quick picks, the design page's. */
    private static final int[] ACCENTS = { 0xFFFFD24A, 0xFF7FE3FF, 0xFFFF8AD8, 0xFF9BFF6B, 0xFFFF9F43, 0xFFFFFFFF };
    private static final int[] FRAMES = { 0xFFFFD24A, 0xFF7A3CFF, 0xFF4FC3D9, 0xFFFF5C7A, 0xFF5CE65C, 0xFFFFFFFF };
    private static final int[] PALETTE = { 0xFFFFD24A, 0xFFFF9F43, 0xFFFF6B6B, 0xFFFF8AD8, 0xFFC86BFF,
            0xFF7A3CFF, 0xFF4FC3D9, 0xFF7FE3FF, 0xFF5CE65C, 0xFF9BFF6B,
            0xFFFFFFFF, 0xFFBFBFBF, 0xFF8A8A8A, 0xFF3A3A3A, 0xFF000000 };

    private final Screen parent;
    private final ModConfig config;
    /** Saves and nudges the HUD to recompute, called after every change. */
    private final Runnable onChange;
    private final Runnable openPositions;
    private final Supplier<Previews> previews;
    /** Every boss that can be picked to watch. */
    private final Supplier<List<String>> bossNames;
    /** Mining rate, stats and rare drops, for their resets and pickers. */
    private final ExtrasClient extras;
    /** "Reset all drops" was clicked once: the next click wipes them. */
    private boolean confirmWipe;
    /** Forgets every boss and reads /bossindex again. */
    private final Runnable resetBosses;
    /** "Reset learned bosses" was clicked once: the next click forgets them. */
    private boolean confirmBossReset;
    /** The bosses were just reset: the button says so until the screen is left. */
    private boolean bossesReset;
    /** Forgets what was learned for one Sphinx Valley mine, or every one when empty. */
    private final java.util.function.Consumer<Optional<String>> resetSphinx;
    private final Runnable resetChristmasRates;
    /** Which Sphinx Valley mine the reset is for: 0 for all of them, else its place in the list + 1. */
    private int sphinxPick;
    /** "Reset config" was clicked once: the next click asks for it. */
    private boolean confirmConfigReset;
    /** The Sphinx reset was clicked once: the next click forgets. */
    private boolean confirmSphinxReset;
    /** What was just reset, for the button to say so until something else is picked. */
    private String sphinxResetDone;

    private Tab tab = Tab.GENERAL;

    /** The tab buttons, which the screen draws itself as pills, and the Done button as the main one. */
    private final java.util.Map<Button, Tab> tabButtons = new java.util.LinkedHashMap<>();
    private Button doneButton;
    /** How far each toggle's switch has slid, 0 off to 1 on. */
    private final java.util.Map<Button, Float> slide = new java.util.IdentityHashMap<>();
    /** Where the row of tabs starts and how wide it is. */
    private int tabsX;
    private int tabsW;

    private record Label(String text, int x, int y) {}

    private final List<Label> labels = new ArrayList<>();

    /** The look tabs' own controls, drawn and clicked by this screen. */
    private final List<Control> controls = new ArrayList<>();
    /** The slider or picker being dragged, saved when it is let go. */
    private Control dragging;

    /** The Style tab's list scrolls when it does not fit; this is how far, in pixels. */
    private int scroll;
    private int listTop;
    private int listBottom;
    private int listHeight;
    private int listX;
    private int listWidth;
    private boolean draggingScrollbar;

    /** Which preview the Style tab shows: 0 the main panels, 1 mine, 2 bosses, 3 bars. */
    private int previewChoice;
    /** Where this tab's preview goes; width 0 for none. */
    private int stageX;
    private int stageY;
    private int stageW;
    private int stageH;

    /** The Colours tab's colour being edited, and the picker's position for it. */
    private int colourIndex;
    private double pickHue;
    private double pickSat;
    private double pickVal;
    private EditBox hexBox;
    private boolean settingHex;

    /** The Panels tab's panel being edited. */
    private int panelIndex;

    public SettingsScreen(Screen parent, ModConfig config, Runnable onChange, Runnable openPositions,
                          Supplier<Previews> previews,
                          Supplier<List<String>> bossNames, ExtrasClient extras, Runnable resetBosses,
                          java.util.function.Consumer<Optional<String>> resetSphinx,
                          Runnable resetChristmasRates) {
        super(Component.literal("MineRefine HUD settings"));
        this.parent = parent;
        this.config = config;
        this.onChange = onChange;
        this.openPositions = openPositions;
        this.previews = previews;
        this.bossNames = bossNames;
        this.extras = extras;
        this.resetBosses = resetBosses;
        this.resetSphinx = resetSphinx;
        this.resetChristmasRates = resetChristmasRates;
    }

    /** The menu's accent colour, from the setting. */
    private int accent() {
        return minerefinehud.tung.TungMode.menuAccent(Theme.parseOr(config.menuAccent, DEFAULT_ACCENT));
    }

    /** Dark or light text that reads on the accent colour. */
    private int ink() {
        int a = accent();
        return Smooth.contrast(a) == 0xFFFFFFFF ? 0xFFFFFFFF : 0xFF1A1500;
    }

    /** The menu is a window in the middle, not the whole screen. */
    private int winW() {
        return Math.min(this.width - 16, 540);
    }

    private int winX() {
        return (this.width - winW()) / 2;
    }

    /** Inner left and right edges of the window, for the tabs that fill it. */
    private int winLeft() {
        return winX() + 8;
    }

    private int winRight() {
        return winX() + winW() - 8;
    }

    private int left() {
        return this.width / 2 - COLUMN_WIDTH - 5;
    }

    private int right() {
        return this.width / 2 + 5;
    }

    private int x(int column) {
        return column == 0 ? left() : right();
    }

    private static int y(int row) {
        return TOP + row * ROW_HEIGHT;
    }

    /** Bottom of the room a tab can use, clear of the Done button. */
    private int contentBottom() {
        return this.height - 34;
    }

    private boolean lookTab() {
        return tab == Tab.STYLE || tab == Tab.COLOURS || tab == Tab.PANELS;
    }

    @Override
    protected void init() {
        labels.clear();
        controls.clear();
        tabButtons.clear();
        slide.clear();
        dragging = null;
        draggingScrollbar = false;
        hexBox = null;
        stageW = 0;
        listHeight = 0;

        // Each tab as wide as its name needs plus an even share of what is left, so every name
        // stays readable at GUI scale 4; on the narrowest screen the margins round the names shrink.
        Tab[] tabs = Tab.values();
        int room = Math.min(winW() - 16, tabs.length * 66);
        int names = 0;
        for (Tab t : tabs) {
            names += this.font.width(t.label);
        }
        int gaps = 2 * (tabs.length - 1);
        int margin = Math.max(2, Math.min(10, (room - names - gaps) / tabs.length));
        int[] widths = new int[tabs.length];
        int natural = gaps;
        for (int i = 0; i < tabs.length; i++) {
            widths[i] = this.font.width(tabs[i].label) + margin;
            natural += widths[i];
        }
        int share = Math.max(0, (room - natural) / tabs.length);
        int total = natural + share * tabs.length;
        int tabX = this.width / 2 - total / 2;
        tabsX = tabX;
        tabsW = total;
        for (int i = 0; i < tabs.length; i++) {
            Tab t = tabs[i];
            int tw = widths[i] + share;
            Button b = Button.builder(Component.literal(t.label), w -> openTab(t))
                    .bounds(tabX, 28, tw, 20).build();
            b.active = t != tab;
            tabButtons.put(b, t);
            addRenderableWidget(b);
            tabX += tw + 2;
        }

        switch (tab) {
            case GENERAL -> general();
            case STYLE -> style();
            case COLOURS -> colours();
            case PANELS -> panels();
            case MINE -> mine();
            case BOSSES -> bosses();
            case PROGRESS -> progress();
            case CHRISTMAS -> christmas();
            case EXTRAS -> extras();
            case TIMERS -> timers();
        }

        doneButton = Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(this.width / 2 - 100, this.height - 28, 200, 20).build();
        addRenderableWidget(doneButton);

        // The buttons keep their clicks and tooltips; what is seen of them is drawn by skin().
        for (var child : this.children()) {
            if (child instanceof Button b) {
                b.setAlpha(0f);
            }
        }
    }

    private void openTab(Tab t) {
        tab = t;
        confirmWipe = false;
        confirmBossReset = false;
        confirmSphinxReset = false;
        confirmConfigReset = false;
        scroll = 0;
        rebuildWidgets();
    }

    // ------------------------------------------------------------------ tabs

    private void general() {
        toggle(0, 0, "Overlay", () -> config.enabled, v -> config.enabled = v);
        toggle(1, 0, "Mine panel", () -> config.showMine, v -> config.showMine = v);
        toggle(0, 1, "Boss panel", () -> config.showBosses, v -> config.showBosses = v);
        toggle(1, 1, "Costs in credits", () -> config.showCredits, v -> config.showCredits = v);
        toggleAt(x(0), y(3), "Only on MineRefine", () -> config.onlyOnMineRefine, v -> config.onlyOnMineRefine = v)
                .setTooltip(Tooltip.create(Component.literal("Panels, sounds and learning work only on MineRefine, "
                        + "known by its name in the sidebar or tab list, and stay off on every other server. "
                        + "Off: the mod works everywhere. Right now: "
                        + (ServerCheck.onMineRefine() ? "this is MineRefine."
                        : "MineRefine's name has not been seen since you joined."))));

        labels.add(new Label("Block rate (millions per credit)", x(0), y(2) + 6));
        EditBox rate = field(x(1), y(2), 60, String.valueOf(config.blocksPerCreditMillions), 10,
                s -> s.matches("[0-9]*\\.?[0-9]*"),
                s -> {
                    try {
                        double v = Double.parseDouble(s);
                        if (v > 0.0) {
                            config.blocksPerCreditMillions = v;
                            onChange.run();
                        }
                    } catch (NumberFormatException ignored) {
                        // Half-typed, e.g. "2." or empty. Keep the last good value.
                    }
                });
        addRenderableWidget(rate);

        // One cell for both. Under 100 wide the switch is drawn as a dot (see skin), which leaves
        // the box room for four digits.
        int guardWidth = Math.min(99, this.font.width("Salvage guard") + 22);
        Button guard = toggleAt(x(1), y(3), guardWidth, "Salvage guard", () -> config.salvageGuard,
                v -> config.salvageGuard = v);
        guard.setTooltip(Tooltip.create(Component.literal("In the salvage menu, a turret in your inventory "
                + "bigger than the size in the box has to be clicked twice within 3 seconds before it moves. "
                + "The first click only plays a warning sound and says so in chat. Hotbar and drop keys "
                + "do not move such a turret there at all.")));
        EditBox guardSize = field(x(1) + guardWidth + 4, y(3), COLUMN_WIDTH - guardWidth - 4,
                String.valueOf(config.salvageGuardSize), 4, s -> s.matches("[0-9]*"),
                s -> {
                    // Emptied: back to the default, not whatever digit was deleted last. Deleting
                    // "1000" passes through 100, 10 and 1 on the way.
                    config.salvageGuardSize = s.isEmpty()
                            ? minerefinehud.turret.SalvageGuard.DEFAULT_SIZE : Integer.parseInt(s);
                    onChange.run();
                });
        guardSize.setTooltip(Tooltip.create(Component.literal("Turrets above this size need the second click. "
                + "A turret of exactly this size does not.")));
        addRenderableWidget(guardSize);

        addRenderableWidget(Button.builder(Component.literal("Move and resize panels..."), b -> {
                    onChange.run();
                    openPositions.run();
                })
                .bounds(x(0), y(4), COLUMN_WIDTH, 20).build());
        String running = net.fabricmc.loader.api.FabricLoader.getInstance()
                .getModContainer(MinerefineHudClient.MOD_ID)
                .map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
        toggleAt(x(1), y(4), "Auto-update", () -> config.autoUpdate, v -> config.autoUpdate = v)
                .setTooltip(Tooltip.create(Component.literal("When Minecraft starts, checks GitHub for a newer "
                        + "MineRefine HUD. If there is one, the game closes, the mod is updated and the game starts "
                        + "again by itself. On launchers where it cannot start again (Lunar), the game is not closed: "
                        + "the update is put in when you quit, for your next launch. "
                        + "No internet: the game starts as normal. You have " + running + ".")));
        addRenderableWidget(Button.builder(Component.literal("Change how the HUD looks..."), b -> openTab(Tab.STYLE))
                .bounds(x(0), y(5), COLUMN_WIDTH * 2 + 10, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Turret size calculator..."), b -> {
                    onChange.run();
                    if (this.minecraft != null) {
                        Compat.setScreen(this.minecraft, new TurretScreen(this));
                    }
                })
                .bounds(x(0), y(6), COLUMN_WIDTH * 2 + 10, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Job calculator..."), b -> {
                    onChange.run();
                    if (this.minecraft != null) {
                        Compat.setScreen(this.minecraft, new JobScreen(this, config, onChange));
                    }
                })
                .bounds(x(0), y(7), COLUMN_WIDTH, 20).build());
        // Beside the job calculator: row 3 holds Only on MineRefine and the salvage guard.
        Button schedule = addRenderableWidget(Button.builder(Component.literal("Outpost schedule..."), b -> {
                    onChange.run();
                    if (this.minecraft != null) {
                        Compat.setScreen(this.minecraft, new OutpostScheduleScreen(this, config, onChange,
                                extras::requestOutposts));
                    }
                })
                .bounds(x(1), y(7), COLUMN_WIDTH, 20).build());
        schedule.setTooltip(Tooltip.create(Component.literal("When each outpost opens over the next day, "
                + "in your own clock. Uses the times read from /outpost; if there are none or they are old, "
                + "/outpost is read once you are back in the game.")));
    }

    private void mine() {
        toggle(0, 0, "Sword", () -> config.showSword, v -> config.showSword = v);
        toggle(1, 0, "Tool", () -> config.showTool, v -> config.showTool = v);
        toggle(0, 1, "Armour", () -> config.showArmor, v -> config.showArmor = v);
        toggle(1, 1, "Armour as pieces", () -> config.showArmorPieces, v -> config.showArmorPieces = v);
        toggle(0, 2, "Charm", () -> config.showCharm, v -> config.showCharm = v);
        toggle(1, 2, "Mine total", () -> config.showMineTotal, v -> config.showMineTotal = v);
        toggle(0, 3, "Item in hand", () -> config.showHeldUpgrade, v -> config.showHeldUpgrade = v);
        toggleAt(x(1), y(3), "Price change chat", () -> config.priceChangeChat, v -> config.priceChangeChat = v)
                .setTooltip(Tooltip.create(Component.literal("Says in chat when a shop price you saw before "
                        + "has changed, e.g. \"Hieroglyph helmet III: 110.9B -> 104.5B\". The panels use the "
                        + "new prices either way.")));

        // Only some players' Sphinx Valley data was filed under the wrong mines (before 1.7.0),
        // so it is theirs to reset, one mine or all, rather than done for everyone.
        List<String> sphinx = new java.util.ArrayList<>();
        minerefinehud.job.JobWorlds.SPHINX_VALLEY.forEach(sphinx::addAll);
        sphinxPick = Math.floorMod(sphinxPick, sphinx.size() + 1);
        String picked = sphinxPick == 0 ? "All Sphinx Valley" : sphinx.get(sphinxPick - 1);
        Button pick = addRenderableWidget(Button.builder(Component.literal("Reset: " + picked), b -> {
                    sphinxPick = (sphinxPick + 1) % (sphinx.size() + 1);
                    confirmSphinxReset = false;
                    sphinxResetDone = null;
                    rebuildWidgets();
                })
                .bounds(x(0), y(5), COLUMN_WIDTH, 20).build());
        pick.setTooltip(Tooltip.create(Component.literal("Which Sphinx Valley mine to reset. Click to pick "
                + "another; all of them is first.")));
        String resetLabel = picked.equals(sphinxResetDone) ? "Done: open its shop"
                : confirmSphinxReset ? "Click again to reset" : "Reset learned mine";
        Button reset = addRenderableWidget(Button.builder(Component.literal(resetLabel), b -> {
                    if (confirmSphinxReset) {
                        resetSphinx.accept(sphinxPick == 0 ? Optional.empty() : Optional.of(picked));
                        confirmSphinxReset = false;
                        sphinxResetDone = picked;
                    } else {
                        confirmSphinxReset = true;
                        sphinxResetDone = null;
                    }
                    rebuildWidgets();
                })
                .bounds(x(1), y(5), COLUMN_WIDTH, 20).build());
        reset.setTooltip(Tooltip.create(Component.literal("For when a Sphinx Valley mine shows as another one "
                + "or as unknown. Forgets which blocks, place and balance were learned for it, and nothing "
                + "else: other mines and areas, settings and prices stay. Then open that mine's shop and "
                + "mine near it to learn it again. Asks twice.")));
    }

    private void bosses() {
        Button dims = toggleAt(x(0), y(0), "Only this dimension", () -> !config.showAllBossWorlds,
                v -> config.showAllBossWorlds = !v);
        dims.setTooltip(Tooltip.create(Component.literal("With bosses picked to watch, those show from every "
                + "dimension instead.")));
        cycle(1, 0, "Max shown", () -> config.maxBosses, v -> config.maxBosses = v,
                new int[] { 1, 2, 3, 4, 5, 6, 8, 10, 15 }, String::valueOf);
        toggle(0, 1, "Alive timers", () -> config.showBossUpTimers, v -> config.showBossUpTimers = v);
        toggle(1, 1, "Still learning", () -> config.showBossLearning, v -> config.showBossLearning = v);

        Button reminder = toggleAt(x(0), y(3), "Respawn reminder", () -> config.bossReminder,
                v -> config.bossReminder = v);
        reminder.setTooltip(Tooltip.create(Component.literal("Reminders wait until a timer is measured (no ?). "
                + "Opening /bossindex corrects every timer at once.")));
        cycle(1, 3, "Remind", () -> config.bossReminderSeconds, v -> config.bossReminderSeconds = v,
                new int[] { 5, 10, 15, 20, 30, 45, 60 }, v -> v + "s before");
        toggle(0, 4, "Reminder sound", () -> config.bossReminderSound, v -> config.bossReminderSound = v);
        cycle(1, 4, "Volume", () -> config.bossReminderVolume, v -> config.bossReminderVolume = v,
                new int[] { 25, 50, 75, 100 }, v -> v + "%");

        toggle(0, 2, "Reforger timer", () -> config.reforgerTimer, v -> config.reforgerTimer = v);
        Button check = toggleAt(x(1), y(2), "Check on join", () -> config.reforgerAutoCheck,
                v -> config.reforgerAutoCheck = v);
        check.setTooltip(Tooltip.create(Component.literal("Runs /nextreforger by itself after you join and "
                + "after the Reforger leaves, and hides that answer. Typed by you, it shows as usual.")));
        toggle(0, 5, "Reforger alert", () -> config.reforgerAlert, v -> config.reforgerAlert = v);
        addRenderableWidget(Button.builder(Component.literal(watchLabel()), b -> {
                    onChange.run();
                    if (this.minecraft != null) {
                        Compat.setScreen(this.minecraft, new BossPickScreen(this, config, bossNames.get(), onChange));
                    }
                })
                .bounds(x(1), y(5), COLUMN_WIDTH, 20).build());

        Button auto = toggleAt(x(0), y(6), "Auto /bossindex", () -> config.bossIndexAuto,
                v -> config.bossIndexAuto = v);
        auto.setTooltip(Tooltip.create(Component.literal("Runs /bossindex by itself every so often and reads "
                + "it without opening it on your screen, so every boss timer stays right in every dimension. "
                + "It is a real command sent as you; it waits while you have a menu or chat open, "
                + "right after any other command, and on an Expedition.")));
        labels.add(new Label("Every", x(1), y(6) + 6));
        int labelWidth = this.font.width("Every") + 6;
        EditBox every = field(x(1) + labelWidth, y(6), COLUMN_WIDTH - labelWidth,
                minerefinehud.boss.Interval.format(config.bossIndexEveryMs), 24, s -> true, s ->
                        minerefinehud.boss.Interval.parse(s).ifPresent(ms -> {
                            config.bossIndexEveryMs = Math.max(BossIndexPoller.MIN_INTERVAL_MS, ms);
                            onChange.run();
                        }));
        every.setTooltip(Tooltip.create(Component.literal("How often: 30s, 1 minute, 5m, 1h 30m, 2 hours... "
                + "Shortest 30 seconds. Something it cannot read keeps the last good time.")));
        addRenderableWidget(every);

        String resetLabel = bossesReset ? "Reset, reading /bossindex..."
                : confirmBossReset ? "Click again to forget them" : "Reset learned bosses";
        Button reset = addRenderableWidget(Button.builder(Component.literal(resetLabel), b -> {
                    if (bossesReset) {
                        return;
                    }
                    if (confirmBossReset) {
                        resetBosses.run();
                        confirmBossReset = false;
                        bossesReset = true;
                        onChange.run();
                    } else {
                        confirmBossReset = true;
                    }
                    rebuildWidgets();
                })
                .bounds(x(0), y(7), COLUMN_WIDTH * 2 + 10, 20).build());
        reset.setTooltip(Tooltip.create(Component.literal("Forgets every boss and timer the mod has learned "
                + "(also ones picked up on another server) and reads /bossindex once to learn them again. "
                + "Your picked bosses stay picked. Asks twice.")));
    }

    /** Mining per hour, stats from /stats, rare drops: three optional panels. */
    private void extras() {
        Button mining = toggleAt(x(0), y(0), "Mining per hour", () -> config.showMiningRate,
                v -> config.showMiningRate = v);
        mining.setTooltip(Tooltip.create(Component.literal("A panel with what you mine per hour, worked out "
                + "from what each block adds to the balance on the action bar and how long it took, what you "
                + "mined this session, and how long until each progress bar paid in that resource fills.")));
        cycle(1, 0, "Rate from", () -> config.mineRateBlocks, v -> config.mineRateBlocks = v,
                new int[] { 1, 3, 5, 10, 20, 50 }, v -> v == 1 ? "last block" : "last " + v + " blocks");

        // Two narrow buttons in one place: every row of this tab is taken.
        Button xp = toggleAt(x(0), y(1), XP_WIDTH, "EXP/h",
                () -> config.showXp, v -> config.showXp = v);
        xp.setTooltip(Tooltip.create(Component.literal("Adds a row with the EXP you get per hour while mining, "
                + "and what you earned this session, to the Mining panel. Read from the +EXP on the action bar "
                + "and measured over time (\"Rate over\", or the last minute when that is off).")));
        Button tokens = toggleAt(x(0) + XP_WIDTH + 4, y(1), COLUMN_WIDTH - XP_WIDTH - 4, "Tokens/h",
                () -> config.showTokens, v -> config.showTokens = v);
        tokens.setTooltip(Tooltip.create(Component.literal("Adds a row with the tokens you get per hour while "
                + "mining, and what you earned this session, to the Mining panel. Read from the +Tokens on the "
                + "action bar and measured over time (\"Rate over\", or the last minute when that is off).")));
        Button window = cycle(1, 1, "Rate over", () -> config.mineRateSeconds, v -> config.mineRateSeconds = v,
                new int[] { 0, 30, 60, 120, 300, 600 },
                v -> v == 0 ? "off" : v < 60 ? v + " sec" : v / 60 + " min");
        window.setTooltip(Tooltip.create(Component.literal("Mats, EXP and tokens per hour from what you got in the "
                + "last 30 seconds, 1, 2, 5 or 10 minutes, over that time, so one lucky Fortune roll does not "
                + "swing it. A few seconds after you stop mining it holds, so you can read it. Off uses \"Rate from\".")));

        Button stats = toggleAt(x(0), y(2), "Stats panel", () -> config.showStats, v -> config.showStats = v);
        stats.setTooltip(Tooltip.create(Component.literal("Your stats from /stats: Fortune, Luck and the rest. "
                + "Read whenever you open /stats, and by the automatic check if it is on.")));
        Button auto = toggleAt(x(1), y(2), "Auto /stats", () -> config.statsAuto, v -> config.statsAuto = v);
        auto.setTooltip(Tooltip.create(Component.literal("While the stats panel is on, runs /stats by itself "
                + "every so often and reads it without opening it on your screen, like the automatic "
                + "/bossindex. It waits while you have a menu or chat open, right after any other command, "
                + "and on an Expedition.")));

        labels.add(new Label("Every", x(0), y(3) + 6));
        int labelWidth = this.font.width("Every") + 6;
        EditBox every = field(x(0) + labelWidth, y(3), COLUMN_WIDTH - labelWidth,
                minerefinehud.boss.Interval.format(config.statsEveryMs), 24, s -> true, s ->
                        minerefinehud.boss.Interval.parse(s).ifPresent(ms -> {
                            config.statsEveryMs = Math.max(StatsPoller.MIN_INTERVAL_MS, ms);
                            onChange.run();
                        }));
        every.setTooltip(Tooltip.create(Component.literal("How often /stats is checked: 1m, 5 minutes, 1h... "
                + "Shortest 1 minute.")));
        addRenderableWidget(every);
        List<String> statNames = extras.statNames();
        Button pickStats = addRenderableWidget(Button.builder(Component.literal(statsLabel(statNames)), b -> {
                    onChange.run();
                    if (this.minecraft != null) {
                        Compat.setScreen(this.minecraft, new PickScreen(this, "Stats shown",
                                "Ticked stats show in the panel.",
                                "No stats yet: open /stats once, or turn on Auto /stats.",
                                statNames,
                                n -> !config.statsHiddenSet().contains(n.toLowerCase(java.util.Locale.ROOT)),
                                n -> {
                                    String key = n.toLowerCase(java.util.Locale.ROOT);
                                    if (!config.statsHidden.removeIf(h -> h.equalsIgnoreCase(key))) {
                                        config.statsHidden.add(key);
                                    }
                                },
                                "Show all", () -> config.statsHidden.clear(), onChange));
                    }
                })
                .bounds(x(1), y(3), COLUMN_WIDTH, 20).build());
        pickStats.active = !statNames.isEmpty();

        Button drops = toggleAt(x(0), y(4), "Rare drops panel", () -> config.showDrops, v -> config.showDrops = v);
        drops.setTooltip(Tooltip.create(Component.literal("Counts every \"RARITY! You found ...\" drop from chat, "
                + "also when SecondChat shows it. The same words typed by a player never count.")));
        List<String> rarities = extras.raritiesSeen();
        addRenderableWidget(Button.builder(Component.literal(raritiesLabel(rarities)), b -> {
                    onChange.run();
                    if (this.minecraft != null) {
                        Compat.setScreen(this.minecraft, new PickScreen(this, "Rarities shown",
                                "Ticked rarities show in the panel. Hidden ones are still counted.", "",
                                rarities, r -> !config.dropsHiddenSet().contains(r),
                                r -> {
                                    if (!config.dropsHiddenRarities.removeIf(h -> h.equalsIgnoreCase(r))) {
                                        config.dropsHiddenRarities.add(r);
                                    }
                                },
                                "Show all", () -> config.dropsHiddenRarities.clear(), onChange));
                    }
                })
                .bounds(x(1), y(4), COLUMN_WIDTH, 20).build());

        cycle(0, 5, "Items listed", () -> config.dropsRows, v -> config.dropsRows = v,
                new int[] { 3, 5, 8, 10, 15, 20 }, String::valueOf);
        cycle(1, 5, "Latest drops", () -> config.dropsRecent, v -> config.dropsRecent = v,
                new int[] { 0, 1, 3, 5, 10 }, v -> v == 0 ? "off" : String.valueOf(v));

        Button session = addRenderableWidget(Button.builder(Component.literal("New session"), b -> {
                    extras.resetDropSession();
                    extras.resetMiningRate();
                    onChange.run();
                })
                .bounds(x(0), y(6), COLUMN_WIDTH, 20).build());
        session.setTooltip(Tooltip.create(Component.literal("Starts the session drop counts and the mining rate "
                + "over. All-time drop counts stay.")));
        Button wipe = addRenderableWidget(Button.builder(Component.literal(confirmWipe
                        ? "Click again to wipe" : "Reset all drops"), b -> {
                    if (confirmWipe) {
                        extras.resetAllDrops();
                        confirmWipe = false;
                        onChange.run();
                    } else {
                        confirmWipe = true;
                    }
                    rebuildWidgets();
                })
                .bounds(x(1), y(6), COLUMN_WIDTH, 20).build());
        wipe.setTooltip(Tooltip.create(Component.literal("Forgets every drop ever counted. Asks twice.")));

        // Below the rest, or on a window too short for a ninth row, where "Move and resize
        // panels..." was: the General tab has that one too.
        boolean roomBelow = y(8) + 20 <= contentBottom();
        if (roomBelow) {
            addRenderableWidget(Button.builder(Component.literal("Move and resize panels..."), b -> {
                        onChange.run();
                        openPositions.run();
                    })
                    .bounds(x(0), y(7), COLUMN_WIDTH, 20).build());
        }
        java.nio.file.Path dir = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()
                .resolve(MinerefineHudClient.MOD_ID);
        boolean resetAsked = ConfigReset.marked(dir);
        String resetLabel = resetAsked ? "Restart to reset" : confirmConfigReset ? "Click again" : "Reset config";
        Button reset = addRenderableWidget(Button.builder(Component.literal(resetLabel), b -> {
                    if (resetAsked) {
                        ConfigReset.mark(dir, false);
                    } else if (confirmConfigReset) {
                        ConfigReset.mark(dir, true);
                        confirmConfigReset = false;
                    } else {
                        confirmConfigReset = true;
                    }
                    rebuildWidgets();
                })
                .bounds(x(0), roomBelow ? y(8) : y(7),
                        roomBelow ? COLUMN_WIDTH * 2 + 10 : COLUMN_WIDTH, 20).build());
        reset.setTooltip(Tooltip.create(Component.literal(resetAsked
                ? "The config is reset the next time Minecraft starts. Click to take it back."
                : "Starts the mod over as on a fresh install: every setting, panel position and everything "
                + "learned about mines goes, in every area. Prices read from shops and boss timers stay. "
                + "Happens the next time Minecraft starts; until then a click takes it back. The old file "
                + "is kept beside it as config.json.before-reset-<date>. Asks twice.")));
        Button levels = toggleAt(x(1), y(7), "Turret levels",
                () -> config.showTurretLevels, v -> config.showTurretLevels = v);
        levels.setTooltip(Tooltip.create(Component.literal(
                "The last 5 turret level-ups from chat, like jade 117->118.")));
    }

    /** The Christmas event: logs and stars per hour while chopping. */
    private void christmas() {
        Button panel = toggleAt(x(0), y(0), "Christmas panel", () -> config.christmasEnabled,
                v -> config.christmasEnabled = v);
        panel.setTooltip(Tooltip.create(Component.literal("A panel with your logs and stars per hour, shown "
                + "while the sidebar says CHRISTMAS. Read from how the sidebar's numbers go up; spending them "
                + "never lowers the rates.")));
        addRenderableWidget(Button.builder(Component.literal("Move Christmas panel..."), b -> {
                    onChange.run();
                    openPositions.run();
                })
                .bounds(x(1), y(0), COLUMN_WIDTH, 20).build());

        Button logs = toggleAt(x(0), y(1), "Logs/h", () -> config.xmasLogRate, v -> config.xmasLogRate = v);
        logs.setTooltip(Tooltip.create(Component.literal("Oak, Birch, Acacia and Dark Oak logs per hour, all "
                + "counted together, and how many this session.")));
        Button window = cycle(1, 1, "Rates over", () -> config.xmasRateMinutes, v -> config.xmasRateMinutes = v,
                new int[] { 5, 10, 15, 30, 60 }, v -> v + " min");
        window.setTooltip(Tooltip.create(Component.literal("The rates are what you got in the last this many "
                + "minutes in the Christmas area. Shows \"…\" for the first minute.")));

        Button stars = toggleAt(x(0), y(2), "Stars/h", () -> config.xmasStarRate, v -> config.xmasStarRate = v);
        stars.setTooltip(Tooltip.create(Component.literal("Stars per hour, and how many this session.")));
        Button reset = addRenderableWidget(Button.builder(Component.literal("Reset rates"), b -> {
                    resetChristmasRates.run();
                    onChange.run();
                })
                .bounds(x(1), y(2), COLUMN_WIDTH, 20).build());
        reset.setTooltip(Tooltip.create(Component.literal("Starts Logs/h, Stars/h and the session totals over.")));
    }

    /** The two countdown panels, Beacon Mine and the outposts. By Arreba. */
    private void timers() {
        Button beacon = toggleAt(x(0), y(0), "Beacon Mine timer", () -> config.showBeacon, v -> config.showBeacon = v);
        beacon.setTooltip(Tooltip.create(Component.literal("Counts down to the Beacon Mine reset, started by the "
                + "server's \"Beacon Mine has reset!\" line in chat. Shows \"waiting for a reset\" until the first "
                + "one.")));
        cycle(1, 0, "Warn", () -> config.beaconWarnSeconds, v -> config.beaconWarnSeconds = v,
                new int[] { 0, 10, 15, 20, 30 }, v -> v == 0 ? "off" : v + "s before");

        Button outposts = toggleAt(x(0), y(1), "Outpost timers", () -> config.showOutposts, v -> config.showOutposts = v);
        outposts.setTooltip(Tooltip.create(Component.literal("When each outpost opens, read from /outpost without "
                + "opening it on your screen. An outpost is open for a five minute battle, then closed for four "
                + "hours; the times are counted on from the last reading and checked again after each battle.")));
        cycle(1, 1, "Warn", () -> config.outpostWarnSeconds, v -> config.outpostWarnSeconds = v,
                new int[] { 0, 30, 60, 120, 300 },
                v -> v == 0 ? "off" : v >= 60 ? (v / 60) + "m before" : v + "s before");

        Button auto = toggleAt(x(0), y(2), "Auto /outpost", () -> config.outpostAuto, v -> config.outpostAuto = v);
        auto.setTooltip(Tooltip.create(Component.literal("While the outpost panel is on, runs /outpost by itself "
                + "every so often and reads it without opening it on your screen. It waits while you have a menu "
                + "or chat open, right after any other command, and on an Expedition.")));
        labels.add(new Label("Every", x(1), y(2) + 6));
        int labelWidth = this.font.width("Every") + 6;
        EditBox every = field(x(1) + labelWidth, y(2), COLUMN_WIDTH - labelWidth,
                minerefinehud.boss.Interval.format(config.outpostEveryMs), 24, s -> true, s ->
                        minerefinehud.boss.Interval.parse(s).ifPresent(ms -> {
                            config.outpostEveryMs = Math.max(OutpostPoller.MIN_INTERVAL_MS, ms);
                            onChange.run();
                        }));
        every.setTooltip(Tooltip.create(Component.literal("How often /outpost is checked: 15m, 1 hour... "
                + "Shortest 1 minute.")));
        addRenderableWidget(every);

        Button now = addRenderableWidget(Button.builder(Component.literal("Check /outpost now"), b -> {
                    onChange.run();
                    extras.checkOutpostsNow();
                })
                .bounds(x(0), y(3), COLUMN_WIDTH, 20).build());
        now.setTooltip(Tooltip.create(Component.literal("Reads /outpost as soon as it is allowed, "
                + "with the outpost panel on.")));

        addRenderableWidget(Button.builder(Component.literal("Move and resize panels..."), b -> {
                    onChange.run();
                    openPositions.run();
                })
                .bounds(x(0), y(4), COLUMN_WIDTH * 2 + 10, 20).build());
    }

    private String statsLabel(List<String> known) {
        if (known.isEmpty()) {
            return "Stats shown: none read";
        }
        java.util.Set<String> hidden = config.statsHiddenSet();
        int shown = 0;
        for (String n : known) {
            if (!hidden.contains(n.toLowerCase(java.util.Locale.ROOT))) {
                shown++;
            }
        }
        return "Stats shown: " + shown + "/" + known.size() + "...";
    }

    private String raritiesLabel(List<String> all) {
        java.util.Set<String> hidden = config.dropsHiddenSet();
        int shown = 0;
        for (String r : all) {
            if (!hidden.contains(r)) {
                shown++;
            }
        }
        return "Rarities: " + shown + "/" + all.size() + "...";
    }

    private String watchLabel() {
        int n = config.watchedBosses.size();
        return n == 0 ? "Choose bosses..." : "Watching " + n + (n == 1 ? " boss..." : " bosses...");
    }

    private void progress() {
        List<ModConfig.Bar> bars = config.progressBars;
        ProgressSlot[] slots = ProgressSlot.values();

        for (int i = 0; i < bars.size(); i++) {
            ModConfig.Bar bar = bars.get(i);
            int row = y(i);

            // Bosses sell swords, pickaxes, armour and charms, never an axe, a shovel or a Total.
            boolean bossable = bar.choice().map(SettingsScreen::bossesSell).orElse(false);
            int itemWidth = bossable ? COLUMN_WIDTH - 46 : COLUMN_WIDTH;
            addRenderableWidget(Button.builder(Component.literal("Item: " + niceSlot(bar.slot)), b -> {
                        int at = bar.choice().map(Enum::ordinal).orElse(-1);
                        do {
                            at = (at + 1) % slots.length;
                        } while (bar.boss && !bossesSell(slots[at]));
                        bar.slot = slots[at].name();
                        onChange.run();
                        rebuildWidgets();   // the Amount box comes and goes with Total
                    })
                    .bounds(x(0), row, itemWidth, 20).build());
            if (bossable) {
                addRenderableWidget(Button.builder(Component.literal(bar.boss ? "Boss" : "Mine"), b -> {
                            bar.boss = !bar.boss;
                            onChange.run();
                            rebuildWidgets();
                        })
                        .bounds(x(0) + COLUMN_WIDTH - 42, row, 42, 20).build());
            }

            // A whole mine is bought once, so a Total bar has no amount. It has, in that spot,
            // whether gear already bought comes off it.
            if (bar.choice().map(ProgressSlot::isTotal).orElse(false)) {
                addRenderableWidget(Button.builder(Component.literal(bar.minusOwned ? "Minus bought" : "Full price"),
                                b -> {
                                    bar.minusOwned = !bar.minusOwned;
                                    onChange.run();
                                    rebuildWidgets();   // the explanation under the bars changes too
                                })
                        .bounds(x(1), row, 82, 20).build());
            } else {
                labels.add(new Label("Amount", x(1), row + 6));
                addRenderableWidget(field(x(1) + 40, row, 40, String.valueOf(bar.quantity), 3,
                        s -> s.matches("[0-9]{0,3}"),
                        s -> {
                            if (!s.isEmpty()) {
                                bar.quantity = Math.max(1, Math.min(ProgressPlanner.ProgressView.MAX_QUANTITY,
                                        Integer.parseInt(s)));
                                onChange.run();
                            }
                        }));
            }

            addRenderableWidget(Button.builder(Component.literal("Remove"), b -> {
                        bars.remove(bar);
                        onChange.run();
                        rebuildWidgets();
                    })
                    .bounds(x(1) + 86, row, 64, 20).build());
        }

        int below = y(bars.size());
        if (bars.isEmpty()) {
            labels.add(new Label("No progress bars yet.", x(0), below + 6));
        }
        Button add = Button.builder(Component.literal("Add bar"), b -> {
                    bars.add(new ModConfig.Bar(ProgressSlot.SWORD.name(), 1));
                    onChange.run();
                    rebuildWidgets();
                })
                .bounds(x(1), below, COLUMN_WIDTH, 20).build();
        add.active = bars.size() < ModConfig.MAX_BARS;
        addRenderableWidget(add);
        // Beside Add bar, where nothing else goes once there is a bar, so it never needs a row of
        // its own that six bars at GUI scale 4 would push into the Done button.
        if (bars.stream().anyMatch(b -> !b.boss && b.choice().map(s -> s == ProgressSlot.PICKAXE).orElse(false))) {
            Button swap = Button.builder(onOff("Axe/shovel mines", config.pickaxeSwapsAtToolMines), b -> {
                        config.pickaxeSwapsAtToolMines = !config.pickaxeSwapsAtToolMines;
                        b.setMessage(onOff("Axe/shovel mines", config.pickaxeSwapsAtToolMines));
                        onChange.run();
                    })
                    .bounds(x(0), below, COLUMN_WIDTH, 20).build();
            swap.setTooltip(Tooltip.create(Component.literal("ON: the Pickaxe bar shows the shovel or axe of a mine on the way "
                    + "to the next pickaxe mine, then carries on to the pickaxe. OFF: it skips those mines.")));
            addRenderableWidget(swap);
        }

        // Three to a row, so six bars plus these still clear the Done button at GUI scale 4. The
        // bar itself is switched off with the Style tab's "Progress bar: None".
        int after = below + ROW_HEIGHT;
        int third = (COLUMN_WIDTH * 2 + 10 - 8) / 3;
        toggleAt(x(0), after, third, "Text", () -> config.showProgressText, v -> config.showProgressText = v);
        Button needed = toggleAt(x(0) + third + 4, after, third, "Needed", () -> config.showNeeded,
                v -> config.showNeeded = v);
        needed.setTooltip(Tooltip.create(Component.literal("A line under each bar with what is still needed, "
                + "\"180m still needed\". How the bar looks is in the Style tab.")));
        addRenderableWidget(Button.builder(goalLabel(), b -> {
                    config.progressToMax = !config.progressToMax;
                    onChange.run();
                    rebuildWidgets();   // the explanation under it changes too
                })
                .bounds(x(0) + 2 * (third + 4), after, third, 20).build());
        int explain = after + ROW_HEIGHT + 6;
        labels.add(new Label(config.progressToMax
                ? "Each bar counts every tier left to max the piece at its mine."
                : "Each bar counts only the next tier.", x(0), explain));
        // Only with room above the Done button, which six bars at GUI scale 4 do not leave.
        if (explain + 12 + 10 < this.height - 28) {
            List<ModConfig.Bar> totals = bars.stream()
                    .filter(b -> b.choice().map(ProgressSlot::isTotal).orElse(false)).toList();
            if (!totals.isEmpty()) {
                labels.add(new Label(totals.get(0).minusOwned
                        ? "Total: Minus bought takes gear already bought off it."
                        : "Total: Full price is the whole mine, as in the mine panel.", x(0), explain + 12));
            }
        }
    }

    // ----------------------------------------------------------------- style

    /**
     * Every look setting from the design page, in a list that scrolls on a small screen, with the
     * panels drawn beside it so each change shows straight away.
     */
    private void style() {
        listTop = TOP - 4;
        listBottom = contentBottom();
        listX = winLeft();
        listWidth = Math.max(180, Math.min(250, (winW() - 24) * 45 / 100));
        int w = listWidth - 14;   // room for the scrollbar
        int[] y = { listTop + 4 };

        HudStyle.Preset[] presets = HudStyle.Preset.values();
        addListed(y, new Segments("Preset", names(presets, p -> p.label),
                () -> config.matchingPreset().map(Enum::ordinal).orElse(-1),
                i -> config.applyPreset(presets[i]), i -> true,
                i -> presets[i].description + " Sets everything below, colours too.",
                () -> config.matchingPreset().isPresent() ? "" : "custom"), w);

        HudStyle.Background[] backgrounds = HudStyle.Background.values();
        addListed(y, new Segments("Panel background", names(backgrounds, b -> b.label),
                () -> sameBackground() == null ? -1 : sameBackground().ordinal(),
                i -> setBackground(config.allLooks(), backgrounds[i]), i -> true,
                i -> backgroundTip(backgrounds[i]) + " Sets every panel; the Panels tab sets them one at a time.",
                () -> sameBackground() == null ? "differs per panel" : ""), w);

        addListed(y, new Slider("Background opacity", 0, 100, 5,
                () -> config.mineLook.opacity,
                v -> config.allLooks().forEach(l -> l.opacity = (int) Math.round(v)),
                v -> sameOpacity() ? Math.round(v) + "%" : "mixed",
                () -> sameBackground() != HudStyle.Background.NONE), w);

        addListed(y, new Slider("HUD size", ModConfig.MIN_HUD_SCALE, ModConfig.MAX_HUD_SCALE, 0.05,
                () -> config.hudScale, v -> config.hudScale = v,
                v -> String.format(Locale.ROOT, "%.2fx", v), () -> true)
                .tip("Grows or shrinks every panel at once. Each panel also has a size of its own, "
                        + "in the Panels tab or by scrolling over it in the move screen."), w);

        addListed(y, styleChoice("Titles", HudStyle.Titles.values(), t -> t.label,
                () -> config.style().titles(), v -> config.setStyle(config.style().withTitles(v)),
                v -> switch (v) {
                    case PLAIN -> "Just the title, in the accent colour.";
                    case UNDERLINE -> "A line in the frame colour under each title.";
                    case BAND -> "A tinted band in the frame colour behind each title.";
                }), w);
        addListed(y, styleChoice("Numbers", HudStyle.Numbers.values(), n -> n.label,
                () -> config.style().numbers(), v -> config.setStyle(config.style().withNumbers(v)),
                v -> v == HudStyle.Numbers.INLINE ? "\"Sword: 20.24b\": each figure right after its label."
                        : "Labels on the left, figures in right-aligned columns, credits in a quieter column."), w);
        addListed(y, styleChoice("Gear labels", HudStyle.GearLabels.values(), g -> g.label,
                () -> config.style().gearLabels(), v -> config.setStyle(config.style().withGearLabels(v)),
                v -> switch (v) {
                    case WORDS -> "Gear names: Sword, Pickaxe, Armor.";
                    case ICONS -> "Item icons instead of gear names, so the mine panel is narrower.";
                    case BOTH -> "An item icon in front of each gear name and progress bar.";
                }), w);
        addListed(y, styleChoice("Boss status", HudStyle.BossStatus.values(), b -> b.label,
                () -> config.style().bossStatus(), v -> config.setStyle(config.style().withBossStatus(v)),
                v -> switch (v) {
                    case TEXT -> "The whole row in the status colour.";
                    case DOTS -> "A coloured dot in front of each boss.";
                    case CHIPS -> "UP and DUE NOW on a coloured chip.";
                }), w);
        addListed(y, styleChoice("Progress bar", HudStyle.BarStyle.values(), b -> b.label,
                () -> config.style().bar(), v -> {
                    HudStyle s = config.style().withBar(v);
                    // Keep the percentage somewhere this bar can show it.
                    if (!HudStyle.percentFits(s.percent(), v)) {
                        s = s.withPercent(v == HudStyle.BarStyle.NONE ? HudStyle.Percent.TEXT : HudStyle.Percent.AFTER);
                    }
                    config.setStyle(s);
                },
                v -> switch (v) {
                    case THIN -> "A slim bar.";
                    case THICK -> "A tall bar that can hold the percentage.";
                    case SEGMENTED -> "Ten blocks that fill one by one.";
                    case NONE -> "No bar, only the text.";
                }), w);
        HudStyle.Percent[] percents = HudStyle.Percent.values();
        addListed(y, new Segments("Percentage", names(percents, p -> p.label),
                () -> config.style().percent().ordinal(),
                i -> config.setStyle(config.style().withPercent(percents[i])),
                i -> HudStyle.percentFits(percents[i], config.style().bar()),
                i -> {
                    if (!HudStyle.percentFits(percents[i], config.style().bar())) {
                        return percents[i] == HudStyle.Percent.INSIDE ? "Needs the thick bar." : "Needs a bar.";
                    }
                    String where = switch (percents[i]) {
                        case OFF -> "No percentage.";
                        case TEXT -> "After the amounts: \"1.66b/1.84b  90%\".";
                        case AFTER -> "To the right of the bar.";
                        case INSIDE -> "Inside the thick bar.";
                    };
                    return where + " Rounded down, so it only says 100% once you can afford it.";
                }, () -> ""), w);
        addListed(y, styleChoice("Bar colour", HudStyle.BarColor.values(), b -> b.label,
                () -> config.style().barColor(), v -> config.setStyle(config.style().withBarColor(v)),
                v -> v == HudStyle.BarColor.ACCENT ? "Every bar in the bar colour (Colours tab)."
                        : "Red when empty, through yellow, to green. A finished bar always uses the finished colour."), w);
        addListed(y, styleChoice("Spacing", HudStyle.Spacing.values(), s -> s.label,
                () -> config.style().spacing(), v -> config.setStyle(config.style().withSpacing(v)),
                v -> "Room around and between the rows."), w);

        addListed(y, new Heading("Show"), w);
        addListed(y, new Check("Credits column", () -> config.showCredits, v -> config.showCredits = v)
                .tip("Mine costs in credits too, at the block rate set in General."), w);
        addListed(y, new Check("Text shadow", () -> config.textShadow,
                v -> config.setStyle(config.style().withShadow(v)))
                .tip("Minecraft's dark shadow under the text. Keeps it readable without a background."), w);
        addListed(y, new Check("Amount still needed under bars", () -> config.showNeeded, v -> config.showNeeded = v)
                .tip("\"180m still needed\" under each progress bar that is not finished yet."), w);

        addListed(y, new SwatchRow("Accent (titles, totals, bars)", ACCENTS,
                () -> config.theme().header(), c -> {
                    config.colorHeader = Theme.format(c);
                    config.colorBar = Theme.format(c);
                }, 0), w);
        addListed(y, new SwatchRow("Frame (borders, bands)", FRAMES,
                () -> config.theme().frame(), c -> config.colorFrame = Theme.format(c), 2), w);
        addListed(y, new Action("Every colour, with a colour picker...", () -> openTab(Tab.COLOURS)).quiet(), w);

        listHeight = y[0] - listTop;
        clampScroll();

        String[] views = { "Main panels", "Mine", "Bosses", "Bars" };
        Segments pick = new Segments("", views, () -> previewChoice, i -> previewChoice = i, i -> true,
                i -> i == 0 ? "Preview the mine, boss and bar panels together."
                        : "Preview this panel alone, at its real size if it fits.", () -> "");
        int sx = listX + listWidth + 10;
        pick.place(sx, listTop, Math.min(winRight() - sx, 220));
        pick.saves = false;
        controls.add(pick);
        stage(sx, listTop + pick.h + 4, winRight(), listBottom);
    }

    private <E extends Enum<E>> Segments styleChoice(String title, E[] values, Function<E, String> label,
                                                     Supplier<E> get, Consumer<E> set, Function<E, String> tip) {
        return new Segments(title, names(values, label), () -> get.get().ordinal(), i -> set.accept(values[i]),
                i -> true, i -> tip.apply(values[i]), () -> "");
    }

    private static <T> String[] names(T[] values, Function<T, String> label) {
        String[] out = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            out[i] = label.apply(values[i]);
        }
        return out;
    }

    private static String backgroundTip(HudStyle.Background b) {
        return switch (b) {
            case NONE -> "No panel, only the text.";
            case SHADE -> "A dark see-through shade.";
            case TOOLTIP -> "Like Minecraft's item tooltips: notched corners and a fading edge in the frame colour.";
            case FRAMED -> "A dark shade with a thin border in the frame colour.";
            case SMOOTH -> "A soft rounded panel with a tinted title, like the Beacon timer.";
        };
    }

    /** A background picked from None gets an opacity, or it would look like nothing happened. */
    private static void setBackground(List<ModConfig.Look> looks, HudStyle.Background b) {
        for (ModConfig.Look look : looks) {
            look.setBackground(b);
            if (b != HudStyle.Background.NONE && look.opacity == 0) {
                look.opacity = 60;
            }
        }
    }

    /** The background every panel shares, or null when they differ. */
    private HudStyle.Background sameBackground() {
        HudStyle.Background first = config.mineLook.backgroundStyle();
        return config.allLooks().stream().allMatch(l -> l.backgroundStyle() == first) ? first : null;
    }

    private boolean sameOpacity() {
        return config.allLooks().stream().allMatch(l -> l.opacity == config.mineLook.opacity);
    }

    /** Adds a control to the scrolling list, under the one before. */
    private void addListed(int[] y, Control c, int width) {
        c.place(listX + 6, y[0], width);
        c.scrolls = true;
        controls.add(c);
        y[0] += c.h + 7;
    }

    private void clampScroll() {
        int max = Math.max(0, listHeight - (listBottom - listTop));
        scroll = Math.max(0, Math.min(max, scroll));
    }

    private boolean listScrolls() {
        return tab == Tab.STYLE && listHeight > listBottom - listTop;
    }

    private void stage(int x1, int y1, int x2, int y2) {
        stageX = x1;
        stageY = y1;
        stageW = Math.max(0, x2 - x1);
        stageH = Math.max(0, y2 - y1);
    }

    // --------------------------------------------------------------- colours

    private record ColourEntry(String name, String help, Supplier<String> get, Consumer<String> set, int fallback) {}

    private List<ColourEntry> colourEntries() {
        Theme d = Theme.defaults();
        return List.of(
                new ColourEntry("Accent", "Panel titles and the mine total.", () -> config.colorHeader,
                        v -> config.colorHeader = v, d.header()),
                new ColourEntry("Bar", "Progress bars while they fill, when the bar colour is \"One colour\".",
                        () -> config.colorBar, v -> config.colorBar = v, d.barFill()),
                new ColourEntry("Frame", "Panel borders, title bands and underlines.", () -> config.colorFrame,
                        v -> config.colorFrame = v, d.frame()),
                new ColourEntry("Bar finished", "A bar you can afford.", () -> config.colorBarDone,
                        v -> config.colorBarDone = v, d.barDone()),
                new ColourEntry("Bar track", "The empty part of a bar.", () -> config.colorBarTrack,
                        v -> config.colorBarTrack = v, d.barTrack()),
                new ColourEntry("Labels", "Gear names when the numbers are lined up.", () -> config.colorLabel,
                        v -> config.colorLabel = v, d.label()),
                new ColourEntry("Values", "Costs, timers and other figures.", () -> config.colorValue,
                        v -> config.colorValue = v, d.value()),
                new ColourEntry("Good", "Bosses that are up, finished bars.", () -> config.colorGood,
                        v -> config.colorGood = v, d.good()),
                new ColourEntry("Warnings", "Bosses due now, the respawn reminder.", () -> config.colorWarn,
                        v -> config.colorWarn = v, d.warn()),
                new ColourEntry("Dim text", "Hints, credits, bosses still being learned.", () -> config.colorDim,
                        v -> config.colorDim = v, d.dim()),
                new ColourEntry("Menu accent", "This settings menu: the tabs, switches, sliders and the Done button.",
                        () -> config.menuAccent, v -> config.menuAccent = v, DEFAULT_ACCENT),
                new ColourEntry("Menu background", "This settings menu's background.",
                        () -> config.menuBackground, v -> config.menuBackground = v, DEFAULT_MENU_BACKGROUND));
    }

    private int entryColour(ColourEntry e) {
        return Theme.parseOr(e.get().get(), e.fallback());
    }

    private int pickedColour() {
        return entryColour(colourEntries().get(colourIndex));
    }

    /**
     * The colours on the left; a picker for the chosen one in the middle (a square for strength
     * and brightness, a hue slider, a hex box and quick swatches); the panels on the right.
     */
    private void colours() {
        List<ColourEntry> entries = colourEntries();
        colourIndex = Math.max(0, Math.min(entries.size() - 1, colourIndex));
        loadPicker(pickedColour());

        int top = TOP - 4;
        int listW = 96;
        // Rows go in a second column when one would run into the Done button on a short screen.
        int avail = contentBottom() - top - 24;
        int per = Math.min(entries.size(), Math.max(1, avail / 13));
        int cols = (entries.size() + per - 1) / per;
        per = (entries.size() + cols - 1) / cols;
        int rowH = Math.max(13, Math.min(16, avail / per));
        for (int i = 0; i < entries.size(); i++) {
            int index = i;
            Control row = new ColourRow(entries.get(i), () -> colourIndex == index, () -> {
                colourIndex = index;
                rebuildWidgets();
            });
            row.place(winLeft() + (i / per) * (listW + 4), top + (i % per) * rowH, listW);
            row.h = rowH - 1;
            controls.add(row);
        }
        Action resetAll = new Action("Reset all", () -> {
            config.resetColors();
            rebuildWidgets();
        });
        resetAll.place(winLeft(), contentBottom() - 20, listW);
        resetAll.tip("Every colour back to the default. The Style tab's presets set the main ones too.");
        controls.add(resetAll);

        int px = winLeft() + cols * (listW + 4) + 8;
        // Square, hue strip, hex row and three rows of swatches all have to fit above Done.
        int size = Math.max(60, Math.min(110, contentBottom() - top - 102));
        Picker picker = new Picker();
        picker.place(px, top, size);
        controls.add(picker);

        int hexY = top + size + 4 + 8 + 6;
        hexBox = new EditBox(this.font, px + 20, hexY, size - 20, 16, Component.empty());
        hexBox.setMaxLength(7);
        hexBox.setValue(Theme.format(pickedColour()));
        Compat.filter(hexBox, s -> s.matches("#?[0-9A-Fa-f]{0,6}"), s -> {
            if (settingHex) {
                return;
            }
            Theme.parse(s).ifPresent(c -> {
                colourEntries().get(colourIndex).set().accept(Theme.format(c));
                loadPicker(c);
                onChange.run();
            });
        });
        hexBox.setTooltip(Tooltip.create(Component.literal("Type a colour as #RRGGBB.")));
        addRenderableWidget(hexBox);

        int sw = Math.max(8, Math.min(14, (size - 4 * 2) / 5));
        int swatchTop = hexY + 20;
        for (int i = 0; i < PALETTE.length; i++) {
            int colour = PALETTE[i];
            Control s = new SwatchButton(colour, () -> (pickedColour() & 0xFFFFFF) == (colour & 0xFFFFFF), () -> {
                setPicked(colour);
                loadPicker(colour);
                onChange.run();
            });
            s.place(px + (i % 5) * (sw + 2), swatchTop + (i / 5) * (sw + 2), sw);
            s.h = sw;
            controls.add(s);
        }
        int resetTop = swatchTop + 3 * (sw + 2) + 2;
        Action reset = new Action("Default", () -> {
            ColourEntry e = colourEntries().get(colourIndex);
            setPicked(e.fallback());
            loadPicker(e.fallback());
        });
        reset.place(px, resetTop, size);
        reset.tip("This colour back to the default.");
        if (resetTop + reset.h <= contentBottom()) {
            controls.add(reset);
        }

        stage(px + size + 12, top, winRight(), contentBottom());
    }

    private void loadPicker(int argb) {
        double[] hsv = Theme.toHsv(argb);
        // A grey has no hue of its own; keep the slider where it was rather than jump to red.
        if (hsv[1] > 0 && hsv[2] > 0) {
            pickHue = hsv[0];
        }
        pickSat = hsv[1];
        pickVal = hsv[2];
    }

    /** Stores the picked colour in the chosen entry and shows it in the hex box. Not saved yet. */
    private void setPicked(int argb) {
        colourEntries().get(colourIndex).set().accept(Theme.format(argb));
        if (hexBox != null) {
            settingHex = true;
            try {
                hexBox.setValue(Theme.format(argb));
            } finally {
                settingHex = false;
            }
        }
    }

    // ---------------------------------------------------------------- panels

    private record PanelEntry(String name, ModConfig.Look look, double defaultScale,
                              Function<Previews, List<HudModel.Line>> lines) {}

    private List<PanelEntry> panelEntries() {
        return List.of(
                new PanelEntry("Mine", config.mineLook, 1.0, Previews::mine),
                new PanelEntry("Bosses", config.bossLook, 1.0, Previews::bosses),
                new PanelEntry("Progress", config.progressLook, 1.0, Previews::progress),
                new PanelEntry("Reminder", config.alertLook, 2.0, Previews::alert),
                new PanelEntry("Mining", config.miningLook, 1.0, Previews::mining),
                new PanelEntry("Stats", config.statsLook, 1.0, Previews::stats),
                new PanelEntry("Rare drops", config.dropsLook, 1.0, Previews::drops),
                new PanelEntry("Beacon Mine", config.beaconLook, 1.0, Previews::beacon),
                new PanelEntry("Outposts", config.outpostLook, 1.0, Previews::outposts),
                new PanelEntry("Turret levels", config.turretLevelsLook, 1.0, p -> TurretLevelsClient.sample()),
                new PanelEntry("Christmas", config.christmasLook, 1.0, p -> ChristmasClient.sample()));
    }

    /** Each panel's own background and size, with that panel drawn as it will look. */
    private void panels() {
        List<PanelEntry> entries = panelEntries();
        panelIndex = Math.max(0, Math.min(entries.size() - 1, panelIndex));
        PanelEntry entry = entries.get(panelIndex);

        int top = TOP - 4;
        int listW = 80;
        int avail = contentBottom() - top - 24;
        int per = Math.min(entries.size(), Math.max(1, avail / 13));
        int cols = (entries.size() + per - 1) / per;
        per = (entries.size() + cols - 1) / cols;
        int rowH = Math.max(13, Math.min(16, avail / per));
        for (int i = 0; i < entries.size(); i++) {
            int index = i;
            Control row = new TextRow(entries.get(i).name(), () -> panelIndex == index, () -> {
                panelIndex = index;
                rebuildWidgets();
            });
            row.place(winLeft() + (i / per) * (listW + 4), top + (i % per) * rowH, listW);
            row.h = rowH - 1;
            controls.add(row);
        }
        addRenderableWidget(Button.builder(Component.literal("Move..."), b -> {
                    onChange.run();
                    openPositions.run();
                })
                .bounds(winLeft(), contentBottom() - 20, listW, 20).build());

        int cx = winLeft() + cols * (listW + 4) + 8;
        int cw = Math.max(130, Math.min(200, (winRight() - cx) * 45 / 100));
        int[] y = { top };
        ModConfig.Look look = entry.look();

        HudStyle.Background[] backgrounds = HudStyle.Background.values();
        place(y, new Segments(entry.name() + " background", names(backgrounds, b -> b.label),
                () -> look.backgroundStyle().ordinal(), i -> setBackground(List.of(look), backgrounds[i]),
                i -> true, i -> backgroundTip(backgrounds[i]), () -> ""), cx, cw);
        place(y, new Slider("Opacity", 0, 100, 5, () -> look.opacity, v -> look.opacity = (int) Math.round(v),
                v -> Math.round(v) + "%", () -> look.backgroundStyle() != HudStyle.Background.NONE), cx, cw);
        place(y, new Slider("Size", HudLayout.MIN_SCALE, HudLayout.MAX_SCALE, HudLayout.SCALE_STEP,
                () -> look.scale, v -> look.scale = v, v -> String.format(Locale.ROOT, "%.2fx", v), () -> true)
                .tip("This panel's own size. The Style tab's HUD size multiplies it."), cx, cw);
        place(y, new Action("Copy to all panels", () -> {
            for (ModConfig.Look other : config.allLooks()) {
                other.setBackground(look.backgroundStyle());
                other.opacity = look.opacity;
            }
        }).tip("Copies this panel's background and opacity to all the others. Sizes stay as they are."), cx, cw);
        place(y, new Action("Default size", () -> look.scale = entry.defaultScale()), cx, cw);

        stage(cx + cw + 12, top, winRight(), contentBottom());
    }

    private void place(int[] y, Control c, int x, int width) {
        c.place(x, y[0], width);
        controls.add(c);
        y[0] += c.h + 7;
    }

    // --------------------------------------------------------------- widgets

    private static Component onOff(String label, boolean on) {
        return Component.literal(label + ": " + (on ? "ON" : "OFF"));
    }

    private void toggle(int column, int row, String label, BooleanSupplier get, Consumer<Boolean> set) {
        toggleAt(x(column), y(row), label, get, set);
    }

    private Button toggleAt(int x, int y, String label, BooleanSupplier get, Consumer<Boolean> set) {
        return toggleAt(x, y, COLUMN_WIDTH, label, get, set);
    }

    private Button toggleAt(int x, int y, int width, String label, BooleanSupplier get, Consumer<Boolean> set) {
        return addRenderableWidget(Button.builder(onOff(label, get.getAsBoolean()), b -> {
                    set.accept(!get.getAsBoolean());
                    b.setMessage(onOff(label, get.getAsBoolean()));
                    onChange.run();
                })
                .bounds(x, y, width, 20).build());
    }

    private Button cycle(int column, int row, String label, IntSupplier get, IntConsumer set,
                       int[] values, IntFunction<String> show) {
        return addRenderableWidget(Button.builder(Component.literal(label + ": " + show.apply(get.getAsInt())), b -> {
                    set.accept(next(values, get.getAsInt()));
                    b.setMessage(Component.literal(label + ": " + show.apply(get.getAsInt())));
                    onChange.run();
                })
                .bounds(x(column), y(row), COLUMN_WIDTH, 20).build());
    }

    /** The next value up, wrapping round. A hand-edited value between steps lands on the next step. */
    static int next(int[] values, int current) {
        for (int v : values) {
            if (v > current) {
                return v;
            }
        }
        return values[0];
    }

    private EditBox field(int x, int y, int width, String text, int maxLength,
                                  Predicate<String> allowed, Consumer<String> changed) {
        EditBox f = new EditBox(this.font, x, y, width, 20, Component.empty());
        f.setMaxLength(maxLength);
        f.setValue(text);
        Compat.filter(f, allowed, changed);
        return f;
    }

    private Component goalLabel() {
        return Component.literal("Track: " + (config.progressToMax ? "to max" : "next tier"));
    }

    private static boolean bossesSell(ProgressSlot slot) {
        return !slot.isTotal() && slot != ProgressSlot.AXE && slot != ProgressSlot.SHOVEL;
    }

    private static String niceSlot(String slot) {
        return ProgressSlot.parse(slot).map(ProgressSlot::label).orElse(slot);
    }

    // ------------------------------------------------------- custom controls

    /** One of the look tabs' controls. Positions are screen pixels, before the list scrolls. */
    private abstract class Control {
        int x;
        int y;
        int w;
        int h;
        /** In the Style tab's scrolling list. */
        boolean scrolls;
        /** Whether a change is saved; false for the preview picker, which is no setting. */
        boolean saves = true;
        String tooltip = "";

        void place(int x, int y, int w) {
            this.x = x;
            this.y = y;
            this.w = w;
            layout();
        }

        /** Works out the height for this width. */
        void layout() {
        }

        Control tip(String text) {
            tooltip = text;
            return this;
        }

        int top() {
            return scrolls ? y - scroll : y;
        }

        boolean visible() {
            return !scrolls || (top() + h > listTop && top() < listBottom);
        }

        boolean contains(double mx, double my) {
            if (scrolls && (my < listTop || my >= listBottom)) {
                return false;
            }
            return mx >= x && mx < x + w && my >= top() && my < top() + h;
        }

        abstract void draw(GuiGraphicsExtractor context, int mx, int my);

        /** @return true when the click was used */
        boolean click(double mx, double my) {
            return false;
        }

        void drag(double mx, double my) {
        }

        /** The tooltip for the point under the mouse, or empty. */
        String tipAt(double mx, double my) {
            return tooltip;
        }

        void changed() {
            if (saves) {
                onChange.run();
            }
        }
    }

    /** A title, then a row of buttons of which one is picked, wrapping onto more rows if needed. */
    private final class Segments extends Control {
        final String title;
        final String[] options;
        final IntSupplier current;
        final IntConsumer set;
        final IntPredicate enabled;
        final IntFunction<String> tips;
        final Supplier<String> note;
        /** x, y (from the control's corner) and width of each button. */
        int[][] boxes;

        Segments(String title, String[] options, IntSupplier current, IntConsumer set, IntPredicate enabled,
                 IntFunction<String> tips, Supplier<String> note) {
            this.title = title;
            this.options = options;
            this.current = current;
            this.set = set;
            this.enabled = enabled;
            this.tips = tips;
            this.note = note;
        }

        private int head() {
            return title.isEmpty() ? 0 : 11;
        }

        @Override
        void layout() {
            boxes = new int[options.length][];
            List<List<Integer>> rows = new ArrayList<>();
            List<Integer> row = new ArrayList<>();
            int used = 0;
            for (int i = 0; i < options.length; i++) {
                int need = font.width(options[i]) + 8;
                if (!row.isEmpty() && used + 2 + need > w) {
                    rows.add(row);
                    row = new ArrayList<>();
                    used = 0;
                }
                used += (row.isEmpty() ? 0 : 2) + need;
                row.add(i);
            }
            rows.add(row);
            int ry = head();
            for (List<Integer> r : rows) {
                int natural = -2;
                for (int i : r) {
                    natural += font.width(options[i]) + 8 + 2;
                }
                int extra = Math.max(0, w - natural);
                int bx = 0;
                for (int k = 0; k < r.size(); k++) {
                    int i = r.get(k);
                    // Spread the spare room evenly so each row fills the width exactly.
                    int share = extra / r.size() + (k < extra % r.size() ? 1 : 0);
                    int bw = font.width(options[i]) + 8 + share;
                    boxes[i] = new int[] { bx, ry, bw };
                    bx += bw + 2;
                }
                ry += 14 + 2;
            }
            h = ry - 2;
        }

        @Override
        void draw(GuiGraphicsExtractor context, int mx, int my) {
            int ty = top();
            if (!title.isEmpty()) {
                String n = note.get();
                int noteW = n.isEmpty() ? 0 : font.width(n) + 4;
                context.text(font, trim(title, w - noteW), x, ty + 1, UI_MUTED, false);
                if (!n.isEmpty()) {
                    context.text(font, n, x + w - font.width(n), ty + 1, accent(), false);
                }
            }
            int picked = current.getAsInt();
            int hovered = contains(mx, my) ? at(mx, my) : -1;
            for (int i = 0; i < options.length; i++) {
                int[] b = boxes[i];
                int bx = x + b[0];
                int by = ty + b[1];
                boolean on = i == picked;
                boolean usable = enabled.test(i);
                int edge = on ? accent() : usable && i == hovered ? UI_MUTED : uiLine();
                box(context, bx, by, b[2], 14, on ? accent() : uiRaised(), edge);
                int ink = on ? ink() : usable ? UI_FG : UI_OFF;
                context.text(font, options[i], bx + (b[2] - font.width(options[i])) / 2, by + 3, ink, false);
            }
        }

        private int at(double mx, double my) {
            for (int i = 0; i < options.length; i++) {
                int[] b = boxes[i];
                if (mx >= x + b[0] && mx < x + b[0] + b[2] && my >= top() + b[1] && my < top() + b[1] + 14) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        boolean click(double mx, double my) {
            int i = at(mx, my);
            if (i < 0 || !enabled.test(i)) {
                return i >= 0;
            }
            set.accept(i);
            changed();
            return true;
        }

        @Override
        String tipAt(double mx, double my) {
            int i = at(mx, my);
            return i >= 0 ? tips.apply(i) : "";
        }
    }

    /** A labelled slider that snaps to its step. Saved when let go, not on every pixel. */
    private final class Slider extends Control {
        final String title;
        final double min;
        final double max;
        final double step;
        final DoubleSupplier get;
        final DoubleConsumer set;
        final DoubleFunction<String> show;
        final BooleanSupplier active;

        Slider(String title, double min, double max, double step, DoubleSupplier get, DoubleConsumer set,
               DoubleFunction<String> show, BooleanSupplier active) {
            this.title = title;
            this.min = min;
            this.max = max;
            this.step = step;
            this.get = get;
            this.set = set;
            this.show = show;
            this.active = active;
        }

        @Override
        void layout() {
            h = 11 + 10;
        }

        @Override
        void draw(GuiGraphicsExtractor context, int mx, int my) {
            int ty = top();
            boolean on = active.getAsBoolean();
            String value = on ? show.apply(get.getAsDouble()) : "off";
            context.text(font, trim(title, w - font.width(value) - 4), x, ty + 1, UI_MUTED, false);
            context.text(font, value, x + w - font.width(value), ty + 1, on ? UI_FG : UI_OFF, false);
            int trackY = ty + 11 + 3;
            double f = (Math.max(min, Math.min(max, get.getAsDouble())) - min) / (max - min);
            int knob = x + 3 + (int) Math.round(f * (w - 6));
            Smooth.rect(context, x, trackY, w, 4, 2f, uiLine());
            if (on) {
                Smooth.rect(context, x, trackY, Math.max(4, knob - x), 4, 2f, accent());
            }
            boolean hover = on && (dragging == this || contains(mx, my));
            box(context, knob - 3, ty + 11, 6, 10, on ? (hover ? UI_FG : 0xFFCCD6D2) : UI_OFF, uiLine());
        }

        @Override
        boolean click(double mx, double my) {
            if (!active.getAsBoolean()) {
                return true;
            }
            dragging = this;
            drag(mx, my);
            return true;
        }

        @Override
        void drag(double mx, double my) {
            double f = Math.max(0, Math.min(1, (mx - x - 3) / Math.max(1, w - 6)));
            // Rounded again after snapping, so the config holds 1.05 rather than 1.0500000000000003.
            double v = Math.round(Math.round((min + f * (max - min)) / step) * step * 1000) / 1000.0;
            set.accept(Math.max(min, Math.min(max, v)));
        }
    }

    /** A tick box and its label. */
    private final class Check extends Control {
        final String title;
        final BooleanSupplier get;
        final Consumer<Boolean> set;

        Check(String title, BooleanSupplier get, Consumer<Boolean> set) {
            this.title = title;
            this.get = get;
            this.set = set;
        }

        @Override
        void layout() {
            h = 11;
        }

        @Override
        void draw(GuiGraphicsExtractor context, int mx, int my) {
            int ty = top();
            boolean on = get.getAsBoolean();
            box(context, x, ty + 1, 9, 9, on ? accent() : uiRaised(), contains(mx, my) ? UI_MUTED : on ? accent() : uiLine());
            if (on) {
                // A small tick, in pixels.
                context.fill(x + 2, ty + 5, x + 3, ty + 7, ink());
                context.fill(x + 3, ty + 6, x + 4, ty + 8, ink());
                context.fill(x + 4, ty + 5, x + 5, ty + 7, ink());
                context.fill(x + 5, ty + 4, x + 6, ty + 6, ink());
                context.fill(x + 6, ty + 3, x + 7, ty + 5, ink());
            }
            context.text(font, trim(title, w - 14), x + 14, ty + 2, UI_FG, false);
        }

        @Override
        boolean click(double mx, double my) {
            set.accept(!get.getAsBoolean());
            changed();
            return true;
        }
    }

    /** A small heading inside the list. */
    private final class Heading extends Control {
        final String title;

        Heading(String title) {
            this.title = title;
        }

        @Override
        void layout() {
            h = 9;
        }

        @Override
        void draw(GuiGraphicsExtractor context, int mx, int my) {
            context.text(font, title, x, top() + 1, UI_MUTED, false);
        }
    }

    /** A plain button drawn like the rest of the look tabs. */
    private final class Action extends Control {
        final String title;
        final Runnable run;

        Action(String title, Runnable run) {
            this.title = title;
            this.run = run;
        }

        /** For one that only opens something, so it saves nothing. */
        Action quiet() {
            saves = false;
            return this;
        }

        @Override
        void layout() {
            h = 14;
        }

        @Override
        void draw(GuiGraphicsExtractor context, int mx, int my) {
            int ty = top();
            box(context, x, ty, w, h, uiRaised(), contains(mx, my) ? UI_MUTED : uiLine());
            String t = trim(title, w - 8);
            context.text(font, t, x + (w - font.width(t)) / 2, ty + 3, UI_FG, false);
        }

        @Override
        boolean click(double mx, double my) {
            run.run();
            changed();
            return true;
        }
    }

    /** A title and a few colours to pick from, plus a button that opens the full picker. */
    private final class SwatchRow extends Control {
        final String title;
        final int[] colours;
        final IntSupplier get;
        final IntConsumer set;
        /** Which colour the Colours tab opens on. */
        final int entry;

        SwatchRow(String title, int[] colours, IntSupplier get, IntConsumer set, int entry) {
            this.title = title;
            this.colours = colours;
            this.get = get;
            this.set = set;
            this.entry = entry;
        }

        @Override
        void layout() {
            h = 11 + size();
        }

        private int size() {
            return Math.min(14, (w - 2 * (colours.length + 1)) / (colours.length + 2));
        }

        /** Whether the current colour is one of the quick picks. */
        private boolean known() {
            int current = get.getAsInt() & 0xFFFFFF;
            for (int c : colours) {
                if ((c & 0xFFFFFF) == current) {
                    return true;
                }
            }
            return false;
        }

        /** Which square is at this x: a quick pick, then the custom colour if any, then "+". */
        private int index(double mx) {
            return (int) Math.floor((mx - x) / (size() + 2));
        }

        @Override
        void draw(GuiGraphicsExtractor context, int mx, int my) {
            int ty = top();
            context.text(font, trim(title, w), x, ty + 1, UI_MUTED, false);
            int s = size();
            int current = get.getAsInt();
            boolean inside = contains(mx, my) && my >= ty + 11;
            int hover = inside ? index(mx) : -1;
            int at = x;
            int i = 0;
            for (int c : colours) {
                swatch(context, at, ty + 11, s, c, (c & 0xFFFFFF) == (current & 0xFFFFFF), hover == i);
                at += s + 2;
                i++;
            }
            if (!known()) {
                swatch(context, at, ty + 11, s, current, true, false);
                at += s + 2;
                i++;
            }
            box(context, at, ty + 11, s, s, uiRaised(), hover == i ? UI_MUTED : uiLine());
            context.text(font, "+", at + (s - font.width("+")) / 2 + 1, ty + 11 + (s - 7) / 2, UI_FG, false);
        }

        @Override
        boolean click(double mx, double my) {
            int index = index(mx);
            if (my < top() + 11 || index < 0) {
                return false;
            }
            if (index < colours.length) {
                set.accept(colours[index]);
                changed();
                return true;
            }
            int plus = colours.length + (known() ? 0 : 1);
            if (index == plus) {
                colourIndex = entry;
                openTab(Tab.COLOURS);
            }
            return true;
        }

        @Override
        String tipAt(double mx, double my) {
            if (my < top() + 11) {
                return "";
            }
            int index = index(mx);
            if (index >= 0 && index < colours.length) {
                return Theme.format(colours[index]);
            }
            int plus = colours.length + (known() ? 0 : 1);
            return index == plus ? "Any colour: open the colour picker." : index >= 0 ? "Your own colour." : "";
        }
    }

    /** One colour in the Colours tab's list. */
    private final class ColourRow extends Control {
        final ColourEntry entry;
        final BooleanSupplier picked;
        final Runnable pick;

        ColourRow(ColourEntry entry, BooleanSupplier picked, Runnable pick) {
            this.entry = entry;
            this.picked = picked;
            this.pick = pick;
            this.tooltip = entry.help();
            this.saves = false;
        }

        @Override
        void draw(GuiGraphicsExtractor context, int mx, int my) {
            boolean on = picked.getAsBoolean();
            if (on || contains(mx, my)) {
                box(context, x, y, w, h, on ? uiRaised() : uiHover(0x601B2726), on ? accent() : uiLine());
            }
            int s = h - 4;
            Smooth.rect(context, x + 2, y + 2, s, s, 3f, 0x66000000);
            Smooth.rect(context, x + 3, y + 3, s - 2, s - 2, 2f, entryColour(entry));
            context.text(font, trim(entry.name(), w - s - 10), x + s + 6, y + (h - 8) / 2 + 1, on ? UI_FG : UI_MUTED, false);
        }

        @Override
        boolean click(double mx, double my) {
            pick.run();
            return true;
        }
    }

    /** One name in the Panels tab's list. */
    private final class TextRow extends Control {
        final String name;
        final BooleanSupplier picked;
        final Runnable pick;

        TextRow(String name, BooleanSupplier picked, Runnable pick) {
            this.name = name;
            this.picked = picked;
            this.pick = pick;
            this.saves = false;
        }

        @Override
        void draw(GuiGraphicsExtractor context, int mx, int my) {
            boolean on = picked.getAsBoolean();
            if (on || contains(mx, my)) {
                box(context, x, y, w, h, on ? uiRaised() : uiHover(0x601B2726), on ? accent() : uiLine());
            }
            context.text(font, trim(name, w - 8), x + 5, y + (h - 8) / 2 + 1, on ? UI_FG : UI_MUTED, false);
        }

        @Override
        boolean click(double mx, double my) {
            pick.run();
            return true;
        }
    }

    /** A colour square to click. */
    private final class SwatchButton extends Control {
        final int colour;
        final BooleanSupplier picked;
        final Runnable pick;

        SwatchButton(int colour, BooleanSupplier picked, Runnable pick) {
            this.colour = colour;
            this.picked = picked;
            this.pick = pick;
            this.tooltip = Theme.format(colour);
            this.saves = false;
        }

        @Override
        void draw(GuiGraphicsExtractor context, int mx, int my) {
            swatch(context, x, y, w, colour, picked.getAsBoolean(), contains(mx, my));
        }

        @Override
        boolean click(double mx, double my) {
            pick.run();
            return true;
        }
    }

    /**
     * The colour picker: strength left to right and brightness top to bottom in the square, hue in
     * the strip under it. The square is thin columns each fading to black, which is exactly what
     * an HSV square is.
     */
    private final class Picker extends Control {
        /** 1 while dragging in the square, 2 in the hue strip. */
        int part;

        @Override
        void layout() {
            h = w + 4 + 8;
        }

        private int hueY() {
            return y + w + 4;
        }

        @Override
        void draw(GuiGraphicsExtractor context, int mx, int my) {
            int s = w;
            context.fill(x - 1, y - 1, x + s + 1, y + s + 1, uiLine());
            for (int i = 0; i < s; i += 2) {
                int top = Theme.hsv(pickHue, (i + 1) / (double) s, 1.0);
                context.fillGradient(x + i, y, Math.min(x + s, x + i + 2), y + s, top, 0xFF000000);
            }
            int kx = x + (int) Math.round(pickSat * (s - 1));
            int ky = y + (int) Math.round((1 - pickVal) * (s - 1));
            Smooth.circle(context, kx + 0.5f, ky + 0.5f, 6.5f, 0x55000000);
            Smooth.circle(context, kx + 0.5f, ky + 0.5f, 5.5f, 0xFFFFFFFF);
            Smooth.circle(context, kx + 0.5f, ky + 0.5f, 3.8f, Theme.hsv(pickHue, pickSat, pickVal));

            int hy = hueY();
            context.fill(x - 1, hy - 1, x + s + 1, hy + 9, uiLine());
            for (int i = 0; i < s; i++) {
                context.fill(x + i, hy, x + i + 1, hy + 8, Theme.hsv(i * 360.0 / s, 1, 1));
            }
            int hx = x + (int) Math.round(pickHue / 360.0 * (s - 1));
            Smooth.rect(context, hx - 3, hy - 2, 7, 12, 3f, 0x55000000);
            Smooth.rect(context, hx - 2, hy - 1, 5, 10, 2.5f, 0xFFFFFFFF);

            // The colour as it is now, beside the hex box.
            int py = hy + 8 + 6;
            Smooth.rect(context, x - 1, py - 1, 18, 18, 4f, uiLine());
            Smooth.rect(context, x, py, 16, 16, 3f, pickedColour());
        }

        @Override
        boolean contains(double mx, double my) {
            return mx >= x - 2 && mx < x + w + 2 && my >= y - 2 && my < hueY() + 10;
        }

        @Override
        boolean click(double mx, double my) {
            part = my < hueY() - 1 ? 1 : 2;
            dragging = this;
            drag(mx, my);
            return true;
        }

        @Override
        void drag(double mx, double my) {
            double fx = Math.max(0, Math.min(1, (mx - x) / Math.max(1, w - 1)));
            if (part == 1) {
                pickSat = fx;
                pickVal = 1 - Math.max(0, Math.min(1, (my - y) / Math.max(1, w - 1)));
            } else {
                pickHue = Math.min(359.9, fx * 360.0);
            }
            setPicked(Theme.hsv(pickHue, pickSat, pickVal));
        }

        @Override
        String tipAt(double mx, double my) {
            return my < hueY() - 1 ? "Drag: left and right for how strong the colour is, up and down for how bright."
                    : "Drag to change the colour.";
        }
    }

    // --------------------------------------------------------------- drawing

    private static void box(GuiGraphicsExtractor context, int x, int y, int w, int h, int fill, int edge) {
        Smooth.rect(context, x, y, w, h, 3f, edge);
        Smooth.rect(context, x + 1, y + 1, w - 2, h - 2, 2f, fill);
    }

    private static void swatch(GuiGraphicsExtractor context, int x, int y, int s, int colour, boolean picked, boolean hover) {
        Smooth.rect(context, x, y, s, s, 3f, picked ? 0xFFFFFFFF : hover ? UI_MUTED : 0x66000000);
        Smooth.rect(context, x + 1, y + 1, s - 2, s - 2, 2f, picked ? 0xFF000000 : colour);
        if (picked) {
            Smooth.rect(context, x + 2, y + 2, s - 4, s - 4, 1.5f, colour);
        }
    }

    private String trim(String text, int width) {
        if (font.width(text) <= width) {
            return text;
        }
        String t = text;
        while (!t.isEmpty() && font.width(t + "...") > width) {
            t = t.substring(0, t.length() - 1);
        }
        return t + "...";
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // Background is drawn by renderWithTooltip; see HudPositionScreen for why not here.
        boolean look = lookTab();
        frame(context);
        if (look) {
            // A darker inset under the controls, so they read over a busy world.
            if (tab == Tab.STYLE) {
                Smooth.rect(context, listX, listTop, listWidth, listBottom - listTop, 8, 0x40000000);
            } else {
                Smooth.rect(context, winLeft() - 4, TOP - 8, stageX - 10 - (winLeft() - 4), contentBottom() + 10 - (TOP - 8), 8, 0x40000000);
            }
        }
        for (var child : this.children()) {
            if (child instanceof Button b) {
                skin(context, b, mouseX, mouseY);
            }
        }

        super.extractRenderState(context, mouseX, mouseY, delta);

        for (Label l : labels) {
            context.text(this.font, l.text(), l.x(), l.y(), UI_FG, false);
        }
        if (!look) {
            return;
        }

        if (stageW > 0 && stageH > 0) {
            drawPreview(context);
        }

        if (tab == Tab.STYLE) {
            context.enableScissor(listX, listTop, listX + listWidth, listBottom);
            try {
                for (Control c : controls) {
                    if (c.scrolls && c.visible()) {
                        c.draw(context, mouseX, mouseY);
                    }
                }
            } finally {
                context.disableScissor();
            }
        }
        for (Control c : controls) {
            if (!c.scrolls) {
                c.draw(context, mouseX, mouseY);
            }
        }
        if (listScrolls()) {
            int[] bar = scrollbar();
            Smooth.rect(context, listX + listWidth - 6, listTop + 2, 3, listBottom - listTop - 4, 1.5f, uiLine());
            Smooth.rect(context, listX + listWidth - 6, bar[0], 3, bar[1] - bar[0], 1.5f, UI_MUTED);
        }

        if (dragging == null && !draggingScrollbar) {
            for (Control c : controls) {
                if (c.visible() && c.contains(mouseX, mouseY)) {
                    String tip = c.tipAt(mouseX, mouseY);
                    if (!tip.isEmpty()) {
                        tooltip(context, tip, mouseX, mouseY);
                    }
                    break;
                }
            }
        }
    }

    /** The card behind everything: the window, in the middle of the screen. */
    private int[] cardBounds() {
        return new int[] { winX(), 6, winX() + winW(), this.height - 6 };
    }

    /** The rounded card, its header with the title and the strip the tabs sit in. */
    private void frame(GuiGraphicsExtractor context) {
        int[] c = cardBounds();
        int w = c[2] - c[0];
        int h = c[3] - c[1];
        Smooth.shadow(context, c[0], c[1], w, h, 10, 3, 0x60000000);
        int base = minerefinehud.tung.TungMode.menuBackground(Theme.parseOr(config.menuBackground, DEFAULT_MENU_BACKGROUND));
        Smooth.rect(context, c[0], c[1], w, h, 10, Smooth.alpha(base, 0.95f),
                Smooth.alpha(Smooth.mix(base, 0xFF000000, 0.45f), 0.95f));
        Smooth.rectTop(context, c[0], c[1], w, 46, 10, Smooth.alpha(accent(), 0.14f), Smooth.alpha(accent(), 0f));
        Smooth.ring(context, c[0], c[1], w, h, 10, 1f, uiLine());

        Smooth.diamond(context, c[0] + 19, c[1] + 12, 4.4f, accent());
        context.text(this.font, minerefinehud.tung.TungMode.title(this.title.getString()), c[0] + 29, c[1] + 8, UI_FG, true);
        if (minerefinehud.tung.TungMode.on()) {
            // In the header's free right corner, above the tabs.
            TungClient.draw(context, winRight() - minerefinehud.tung.TungMode.widthFor(20), c[1] + 2, 20);
        }
        Smooth.rect(context, c[0] + 14, 51, w - 28, 1, 0, 0x14FFFFFF);
        Smooth.rect(context, c[0] + 14, c[3] - 26, w - 28, 1, 0, 0x14FFFFFF);
    }

    /** Draws a button the way the rest of the screen looks; the real one is see-through. */
    private void skin(GuiGraphicsExtractor context, Button b, int mx, int my) {
        int x = b.getX();
        int y = b.getY();
        int w = b.getWidth();
        int h = b.getHeight();
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + h;
        String message = b.getMessage().getString();

        Tab own = tabButtons.get(b);
        if (own != null) {
            boolean picked = own == tab;
            if (picked) {
                Smooth.rect(context, x, y, w, h, 10, Smooth.alpha(accent(), 0.2f));
                Smooth.ring(context, x, y, w, h, 10, 1f, Smooth.alpha(accent(), 0.55f));
            } else if (hover) {
                Smooth.rect(context, x, y, w, h, 10, 0x14FFFFFF);
            }
            context.text(this.font, message, x + (w - this.font.width(message)) / 2, y + (h - 8) / 2,
                    picked ? 0xFFFFFFFF : hover ? UI_FG : UI_MUTED, false);
            return;
        }

        if (b == doneButton) {
            Smooth.rect(context, x, y, w, h, 6, Smooth.mix(accent(), 0xFFFFFFFF, hover ? 0.3f : 0.12f), accent());
            context.text(this.font, message, x + (w - this.font.width(message)) / 2, y + (h - 8) / 2,
                    ink(), false);
            return;
        }

        boolean isOn = message.endsWith(": ON");
        if (isOn || message.endsWith(": OFF")) {
            String label = message.substring(0, message.lastIndexOf(": "));
            float t = slide.getOrDefault(b, isOn ? 1f : 0f);
            t += ((isOn ? 1f : 0f) - t) * 0.3f;
            slide.put(b, t);
            Smooth.rect(context, x, y, w, h, 6, hover ? uiHover(0xFF223231) : uiRaised());
            if (w < 100) {
                // Too narrow for the switch and a label: a dot says on or off.
                context.text(this.font, trim(label, w - 22), x + 6, y + (h - 8) / 2, isOn ? UI_FG : UI_MUTED, false);
                Smooth.circle(context, x + w - 9, y + h / 2f, 3.5f, Smooth.mix(UI_OFF, accent(), t));
                return;
            }
            context.text(this.font, trim(label, w - 46), x + 10, y + (h - 8) / 2, isOn ? UI_FG : UI_MUTED, false);
            int sx = x + w - 10 - 26;
            int sy = y + (h - 14) / 2;
            Smooth.rect(context, sx, sy, 26, 14, 7, Smooth.mix(UI_OFF, accent(), t));
            Smooth.circle(context, sx + 7 + 12 * t, sy + 7, 5f, 0xFFFFFFFF);
            return;
        }

        Smooth.rect(context, x, y, w, h, 6, !b.active ? 0x80141C1B : hover ? uiHover(0xFF2A3A38) : uiRaised());
        if (hover) {
            Smooth.ring(context, x, y, w, h, 6, 1f, Smooth.alpha(accent(), 0.5f));
        }
        String shown = trim(message, w - 10);
        context.text(this.font, shown, x + (w - this.font.width(shown)) / 2, y + (h - 8) / 2,
                b.active ? UI_FG : UI_OFF, false);
    }

    /** Top and bottom of the scrollbar's thumb. */
    private int[] scrollbar() {
        int view = listBottom - listTop;
        int track = view - 4;
        int thumb = Math.max(16, track * view / Math.max(1, listHeight));
        int max = Math.max(1, listHeight - view);
        int start = listTop + 2 + (track - thumb) * scroll / max;
        return new int[] { start, start + thumb };
    }

    /** Wrapped text in a dark box by the mouse, kept on screen, over everything else. */
    private void tooltip(GuiGraphicsExtractor context, String text, int mx, int my) {
        int max = Math.max(60, Math.min(200, this.width - 24));
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : text.split(" ")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (font.width(longer) > max && !line.isEmpty()) {
                lines.add(line);
                line = word;
            } else {
                line = longer;
            }
        }
        lines.add(line);
        int w = 0;
        for (String l : lines) {
            w = Math.max(w, font.width(l));
        }
        int h = lines.size() * 10;
        int tx = Math.max(6, Math.min(mx + 10, this.width - w - 6));
        int ty = my + 12 + h + 6 > this.height ? Math.max(6, my - h - 8) : my + 12;
        // Its own layer, or text drawn earlier in the frame could show through the box.
        context.nextStratum();
        Smooth.rect(context, tx - 5, ty - 5, w + 10, h + 9, 6, 0xF8121A19);
        Smooth.ring(context, tx - 5, ty - 5, w + 10, h + 9, 6, 1f, Smooth.alpha(accent(), 0.5f));
        for (int i = 0; i < lines.size(); i++) {
            context.text(font, lines.get(i), tx, ty + i * 10, UI_FG, false);
        }
    }

    // ---------------------------------------------------------------- preview

    private record Shown(PanelPainter.Painted painted, int dx, int dy) {}

    /**
     * The panels as they will look, over a stand-in for a block wall, so colours and backgrounds
     * are judged against something like the game rather than a black screen. At their real size
     * when that fits, smaller when not, and the caption says which.
     */
    private void drawPreview(GuiGraphicsExtractor context) {
        int x = stageX;
        int y = stageY;
        int w = stageW;
        int h = stageH;
        context.enableScissor(x, y, x + w, y + h);
        try {
            wall(context, x, y, w, h);
            Previews p = previews.get();
            List<Shown> shown = new ArrayList<>();
            double scale;
            if (tab == Tab.PANELS || (tab == Tab.STYLE && previewChoice > 0)) {
                ModConfig.Look look;
                List<HudModel.Line> lines;
                if (tab == Tab.PANELS) {
                    PanelEntry entry = panelEntries().get(panelIndex);
                    look = entry.look();
                    lines = entry.lines().apply(p);
                } else {
                    look = previewChoice == 1 ? config.mineLook : previewChoice == 2 ? config.bossLook : config.progressLook;
                    lines = previewChoice == 1 ? p.mine() : previewChoice == 2 ? p.bosses() : p.progress();
                }
                shown.add(new Shown(paint(lines, look), 0, 0));
                scale = config.effectiveScale(look);
            } else {
                // Mine on the left, bosses over bars on the right.
                PanelPainter.Painted mine = paint(p.mine(), config.mineLook);
                PanelPainter.Painted boss = paint(p.bosses(), config.bossLook);
                PanelPainter.Painted bars = paint(p.progress(), config.progressLook);
                int gap = 6;
                shown.add(new Shown(mine, 0, 0));
                shown.add(new Shown(boss, mine.width() + gap, 0));
                shown.add(new Shown(bars, mine.width() + gap, boss.height() + gap));
                scale = config.hudScale;
            }
            int totalW = 1;
            int totalH = 1;
            for (Shown s : shown) {
                totalW = Math.max(totalW, s.dx() + s.painted().width());
                totalH = Math.max(totalH, s.dy() + s.painted().height());
            }
            double fit = Math.min((w - 12) / (double) totalW, (h - 20) / (double) totalH);
            double used = Math.max(0.1, Math.min(scale, fit));
            for (Shown s : shown) {
                HudRenderer.render(context, s.painted(), (float) (x + 6 + s.dx() * used), (float) (y + 6 + s.dy() * used), used);
            }
            String caption = used >= scale - 1e-6 ? "Example data, real size"
                    : "Example data, " + Math.round(used / scale * 100) + "% size to fit";
            context.fill(x, y + h - 12, x + w, y + h, 0xA0000000);
            context.text(font, trim(caption, w - 6), x + 3, y + h - 10, UI_MUTED, false);
        } finally {
            context.disableScissor();
        }
    }

    private PanelPainter.Painted paint(List<HudModel.Line> lines, ModConfig.Look look) {
        return HudRenderer.paint(this.font, lines, HudRenderer.Look.of(config, look));
    }

    /** Blocks in a few greens, a fixed pattern so it does not flicker. */
    private static void wall(GuiGraphicsExtractor context, int x, int y, int w, int h) {
        int tile = 16;
        int[] shades = { 0xFF2F625C, 0xFF336A63, 0xFF2B5A54, 0xFF376E66, 0xFF2D5F59 };
        for (int ty = 0; ty < h; ty += tile) {
            for (int tx = 0; tx < w; tx += tile) {
                int hash = (tx / tile * 73856093) ^ (ty / tile * 19349663);
                int x1 = x + tx;
                int y1 = y + ty;
                int x2 = Math.min(x + w, x1 + tile);
                int y2 = Math.min(y + h, y1 + tile);
                context.fill(x1, y1, x2, y2, shades[Math.floorMod(hash, shades.length)]);
                context.fill(x1, y1, x2, y1 + 1, 0x30000000);
                context.fill(x1, y1 + 1, x1 + 1, y2, 0x30000000);
            }
        }
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (super.mouseClicked(click, doubled)) {
            return true;
        }
        if (click.button() != 0 || !lookTab()) {
            return false;
        }
        double mx = click.x();
        double my = click.y();
        if (listScrolls() && mx >= listX + listWidth - 8 && mx < listX + listWidth && my >= listTop && my < listBottom) {
            draggingScrollbar = true;
            scrollTo(my);
            return true;
        }
        // A copy: a click can rebuild the controls (picking a tab, a colour, a panel).
        for (Control c : List.copyOf(controls)) {
            if (c.visible() && c.contains(mx, my)) {
                return c.click(mx, my);
            }
        }
        return false;
    }

    private void scrollTo(double my) {
        int[] bar = scrollbar();
        int thumb = bar[1] - bar[0];
        int track = listBottom - listTop - 4 - thumb;
        double f = (my - listTop - 2 - thumb / 2.0) / Math.max(1, track);
        scroll = (int) Math.round(Math.max(0, Math.min(1, f)) * (listHeight - (listBottom - listTop)));
        clampScroll();
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        if (draggingScrollbar) {
            scrollTo(click.y());
            return true;
        }
        if (dragging != null) {
            dragging.drag(click.x(), click.y());
            return true;
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }
        if (dragging != null) {
            Control done = dragging;
            dragging = null;
            // Saved once on letting go rather than on every pixel of the drag.
            done.changed();
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (listScrolls() && mouseX >= listX && mouseX < listX + listWidth && mouseY >= listTop
                && mouseY < listBottom && verticalAmount != 0.0) {
            scroll -= (int) Math.round(verticalAmount * 24);
            clampScroll();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    /**
     * Clicks one option of a look-tab control, found by its title, through the same mouse handling
     * a player's click takes, scrolling the list to it first. For the in-game test.
     */
    /** The Panels tab's panel by name, as clicking it in the list does. For the game test. */
    public boolean selectPanel(String name) {
        List<PanelEntry> entries = panelEntries();
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).name().equals(name)) {
                panelIndex = i;
                rebuildWidgets();
                return true;
            }
        }
        return false;
    }

    public boolean clickOption(String title, String option) {
        for (Control c : List.copyOf(controls)) {
            if (!(c instanceof Segments s) || !s.title.equals(title)) {
                continue;
            }
            for (int i = 0; i < s.options.length; i++) {
                if (!s.options[i].equals(option)) {
                    continue;
                }
                if (s.scrolls) {
                    scroll = s.y - listTop - 4;
                    clampScroll();
                }
                int[] b = s.boxes[i];
                MouseButtonEvent click = new MouseButtonEvent(s.x + b[0] + b[2] / 2.0, s.top() + b[1] + 7,
                        new MouseButtonInfo(0, 0));
                boolean used = mouseClicked(click, false);
                mouseReleased(click);
                return used;
            }
        }
        return false;
    }

    @Override
    public void onClose() {
        onChange.run();
        if (this.minecraft != null) {
            Compat.setScreen(this.minecraft, parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
