package minerefinehud.client;

import minerefinehud.boss.RecurringEvent;
import minerefinehud.hud.HudModel;
import minerefinehud.server.ServerName;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The Reforger's timer, wired to the game, and whether the sidebar is MineRefine's, which the
 * other features ask before sending a command. The timing is in {@link RecurringEvent}.
 */
final class ReforgerClient {

    private final ModConfig config;
    private final Runnable save;
    /** Plays the reminder sound, at the boss reminder's volume. */
    private final Runnable sound;

    private final RecurringEvent reforger = RecurringEvent.reforger();

    private long lastSidebarCheck;
    private boolean onMineRefine;
    /** MineRefine's sidebar was seen since joining, so this is that server and not another. */
    private boolean seenMineRefine;

    // Reforger query: /nextreforger, sent quietly, its answer hidden.
    private boolean wantQuery;
    private long queryNotBefore;
    private long mineRefineSince;
    private long lastQueryAt;
    private int hideReplies;
    private long hideUntil;
    private boolean sendingOurs;

    /** Alerts already rung, so each sounds once. */
    private final Set<String> rung = new HashSet<>();

    private static final long ALERT_SHOW_MS = 10_000L;

    ReforgerClient(ModConfig config, Runnable save, Runnable sound) {
        this.config = config;
        this.save = save;
        this.sound = sound;
        reforger.importFrom(config.reforgerState);
    }

    void register() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);

        // Before the message reaches chat, so the answer to the quiet /nextreforger can be hidden.
        ClientReceiveMessageEvents.ALLOW_GAME.register((Component message, boolean overlay) -> {
            if (overlay || !ServerCheck.active(config)) {
                return true;
            }
            long countdown = RecurringEvent.reforgerCountdown(message.getString());
            if (countdown < 0L) {
                return true;
            }
            long now = System.currentTimeMillis();
            reforger.startsIn(countdown, now);
            saveTimer();
            if (hideReplies > 0 && now <= hideUntil) {
                hideReplies--;
                return false;
            }
            return true;
        });

        ClientReceiveMessageEvents.GAME.register((Component message, boolean overlay) -> {
            if (!overlay && ServerCheck.active(config)) {
                onChat(message.getString());
            }
        });

        // Typed by the player: they want to see the answer, so nothing is hidden.
        ClientSendMessageEvents.COMMAND.register(command -> {
            if (!sendingOurs && command != null
                    && command.trim().toLowerCase(Locale.ROOT).startsWith("next")) {
                hideReplies = 0;
            }
        });
    }

    void onJoin() {
        onMineRefine = false;
        seenMineRefine = false;
        mineRefineSince = 0L;
        wantQuery = true;
        queryNotBefore = 0L;
        hideReplies = 0;
    }

    /** The sidebar is MineRefine's, so commands go to that server and not another. */
    boolean onMineRefine() {
        return onMineRefine;
    }

    /** MineRefine's sidebar was seen since joining: this is that server, whatever the sidebar shows now. */
    boolean seenMineRefine() {
        return seenMineRefine;
    }

    // ------------------------------------------------------------------ tick

    private void tick(Minecraft client) {
        if (client == null || client.player == null || !ServerCheck.active(config)) {
            return;
        }
        long now = System.currentTimeMillis();

        if (now - lastSidebarCheck >= 500L) {
            lastSidebarCheck = now;
            onMineRefine = ServerName.anyMineRefine(SidebarReader.sidebarLines(client));
            seenMineRefine |= onMineRefine;
            maybeQueryReforger(client, now);
        }

        // Marked rung even with the sound off, so switching it on later does not ring old alerts.
        if (!alerts(now, true).isEmpty() && config.bossReminderSound) {
            sound.run();
        }
    }

    private void onChat(String text) {
        long now = System.currentTimeMillis();
        if (RecurringEvent.reforgerArrived(text)) {
            reforger.started(now);
            saveTimer();
        } else if (RecurringEvent.reforgerDeparted(text)) {
            reforger.ended(now);
            saveTimer();
            // Ask for the next one once it has gone, so the countdown is exact again.
            wantQuery = true;
            queryNotBefore = now + 30_000L;
        }
    }

    /**
     * Sends /nextreforger once after joining MineRefine, after the Reforger leaves, and when the
     * countdown is only an estimate, at most every half hour. Only on MineRefine itself (its name
     * is the sidebar title), so the hub never sees the command.
     */
    private void maybeQueryReforger(Minecraft client, long now) {
        if (!config.reforgerTimer || !config.reforgerAutoCheck) {
            return;
        }
        if (!onMineRefine) {
            mineRefineSince = 0L;
            return;
        }
        if (mineRefineSince == 0L) {
            mineRefineSince = now;
        }
        RecurringEvent.View v = reforger.view(now);
        boolean guessing = v.state() == RecurringEvent.State.UNKNOWN
                || (v.state() == RecurringEvent.State.WAITING && !v.exact());
        if (!wantQuery && guessing && now - lastQueryAt >= 30L * 60_000L) {
            wantQuery = true;
        }
        if (!wantQuery || now < queryNotBefore || now - mineRefineSince < 5_000L
                || now - lastQueryAt < 60_000L) {
            return;
        }
        sendingOurs = true;
        try {
            // Held (a screen open, a command just sent, an Expedition): tried again shortly.
            if (AutoCommands.send(client, "nextreforger", now)) {
                wantQuery = false;
                lastQueryAt = now;
                hideReplies = 1;
                hideUntil = now + 10_000L;
            }
        } finally {
            sendingOurs = false;
        }
    }

    // ---------------------------------------------------------------- alerts

    /**
     * The alert lines to draw now. With {@code ring}, only those not rung yet, marking them rung,
     * for the sound; without, everything due, for the panel.
     */
    List<String> alerts(long now, boolean ring) {
        List<String> out = new ArrayList<>();
        if (config.reforgerTimer && config.reforgerAlert && seenMineRefine) {
            RecurringEvent.View v = reforger.view(now);
            long lead = config.bossReminderSeconds * 1000L;
            if (v.state() == RecurringEvent.State.WAITING && v.exact() && v.ms() > 0L && v.ms() <= lead) {
                add(out, ring, "reforger-soon:" + (now + v.ms()) / 10_000L, "The Reforger is about to arrive!");
            }
            long arrived = config.reforgerState.lastStart;
            if (v.state() == RecurringEvent.State.ACTIVE && arrived > 0L && now - arrived <= ALERT_SHOW_MS) {
                add(out, ring, "reforger-here:" + arrived, "The Reforger has arrived!");
            }
        }
        return out;
    }

    private void add(List<String> out, boolean ring, String key, String text) {
        if (!ring) {
            out.add(text);
        } else if (rung.add(key)) {
            out.add(text);
            if (rung.size() > 200) {
                rung.clear();
                rung.add(key);
            }
        }
    }

    /**
     * The Reforger row for the boss panel: only on MineRefine, and only once its time is known, so
     * other servers and singleplayer never show a stray "unknown".
     */
    List<HudModel.Line> reforgerRows(long now) {
        RecurringEvent.View v = reforger.view(now);
        if (!config.reforgerTimer || !seenMineRefine || v.state() == RecurringEvent.State.UNKNOWN) {
            return List.of();
        }
        return List.of(HudModel.reforgerLine(v));
    }

    List<String> debug(long now) {
        return List.of(" reforger: " + reforger.view(now));
    }

    private void saveTimer() {
        config.reforgerState = reforger.export();
        save.run();
    }
}
