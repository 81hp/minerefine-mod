package minerefinehud.client;

import minerefinehud.server.ServerText;
import minerefinehud.shop.ShopItemParser;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/**
 * Runs a menu command now and then (/bossindex, /stats) and reads the menu without the player
 * ever seeing it.
 *
 * The command makes the server send a menu. The mixin on the packet listener hands that menu here
 * instead of opening it: nothing is drawn, the player keeps moving and mining, and the menu's
 * items are read as they arrive. A moment after the last of them it is closed, as if the player
 * had pressed Escape. The server has it open for a fraction of a second.
 *
 * A menu split over pages (the boss index) has its page arrows clicked, still unseen, until every
 * page has been read: the server opens it on the page last looked at, so reading only the page it
 * opens on would leave the other pages' timers to go stale.
 *
 * Only a menu that comes back within a few seconds of the command, with the expected title, is
 * taken, so a shop the player opens is never swallowed. Nothing is sent off MineRefine, nor
 * whenever {@link AutoCommands} holds it (a screen open, another command just sent, an
 * Expedition), nor while another poller waits for its own menu, so two hidden menus never cross.
 */
public abstract class MenuPoller {

    private static final long REPLY_WITHIN_MS = 2_500L;
    /** A reply later than that is still hidden when it comes, up to this, so lag never shows it. */
    private static final long LATE_REPLY_MS = 10_000L;
    /** Items stop coming this long after the last one: read and close. */
    private static final long SETTLE_MS = 150L;
    /** However the items come, the menu (or the page clicked to) is given up on after this. */
    private static final long GIVE_UP_MS = 2_000L;
    /**
     * Page arrows clicked in one check at most, so a menu that pages wrongly is never clicked for
     * ever. Enough to walk every page and back from any start with several pages.
     */
    private static final int MAX_PAGE_CLICKS = 12;
    /** Checks in a row that read nothing before the automatic check turns itself off. */
    private static final int MAX_MISSES = 3;
    /** On MineRefine this long before the first check, so the sidebar and world have settled. */
    private static final long SETTLE_AFTER_JOIN_MS = 10_000L;

    private static final List<MenuPoller> INSTANCES = new CopyOnWriteArrayList<>();

    private final BooleanSupplier onMineRefine;

    private long sentAt;
    /** Until when a menu with the expected title is taken as the reply. */
    private long acceptUntil;
    private long lastPollAt;
    private long mineRefineSince;
    private int hiddenId = -1;
    private long lastItemAt;
    private boolean gotItems;
    private final List<ItemStack> items = new ArrayList<>();
    /** The menu's state id from its last contents, which a click has to send back. */
    private int stateId;
    /** Items came since the last reading. */
    private boolean unread;
    /** Pages read in this check, for a menu split over pages (the boss index). */
    private final java.util.Set<Integer> pagesRead = new java.util.HashSet<>();
    private int pageClicks;
    /** The page an arrow was clicked on, until another page has come; 0 when none was clicked. */
    private int pageBefore;
    private long pageSince;
    /** The page the check started on, walked back to at the end; 0 until the first page is read. */
    private int homePage;
    /**
     * A page click was given up on, but its page may still come under lag: until then a menu with
     * this title is taken (and closed, never shown or clicked), and the old menu's close from the
     * server is kept from closing the player's own screen.
     */
    private long latePageUntil;
    private int lateCloseId = -1;
    /**
     * The player typed the command while a hidden check held the menu: the next menu is theirs,
     * shown, and the hidden check lets go.
     */
    private boolean handBack;
    /**
     * A hidden menu left open on the server because the player had typed the command (closing it
     * then would close theirs). Closed after all if their command opens no menu by then.
     */
    private int pendingCloseId = -1;
    private long pendingCloseBy;
    /** This menu is a late page of a check already counted: it adds no miss. */
    private boolean lateCheck;
    /** Some page of this check held what was asked for. */
    private boolean anyThisCheck;
    private int misses;
    private boolean sendingOurs;
    /** One check asked for by the player ({@link #requestNow}), sent even with the automatic check off. */
    private boolean wanted;
    /** Hidden menus read, so the client game test can prove the mixin is applied. */
    private volatile int menusRead;

    MenuPoller(BooleanSupplier onMineRefine) {
        this.onMineRefine = onMineRefine;
        INSTANCES.add(this);
    }

    // ------------------------------------------------------- what differs

    /** The command, without the slash: "bossindex". */
    abstract String command();

    /** Whether the automatic check is on. */
    abstract boolean auto();

    abstract long intervalMs();

    /** Whether a menu with this title is the one asked for. */
    abstract boolean isMenuTitle(String title);

    /** Reads the menu's items, at the time given; true if there was anything in it. */
    abstract boolean read(List<ShopItemParser.ItemView> items, long now);

    /** Called after {@link #MAX_MISSES} checks in a row read nothing: turn the check off and say so. */
    abstract void giveUp(Minecraft client, int misses);

    /**
     * For a menu split over pages: the page these items are on. A null title is an empty slot.
     * 0 for a menu without pages.
     */
    int page(List<String> titles, List<List<String>> lores) {
        return 0;
    }

    /**
     * For a menu split over pages: the slot to click toward a page not read yet, then back toward
     * {@code home}, the page the check started on; -1 when done.
     */
    int pageSlot(List<String> titles, List<List<String>> lores, java.util.Set<Integer> read, int home) {
        return -1;
    }

    // ----------------------------------------------------------- common

    int menusRead() {
        return menusRead;
    }

    /**
     * Sends the command once as soon as it may, automatic check on or off: right away on
     * MineRefine, else once the player is back on it.
     */
    void requestNow() {
        wanted = true;
    }

    /** For the client game test: take the next menu as this one's, as if the command had gone. */
    void expectNow() {
        sentAt = System.currentTimeMillis();
        acceptUntil = sentAt + LATE_REPLY_MS;
    }

    void register() {
        // Typed by the player: they want to see it, so it is never hidden.
        ClientSendMessageEvents.COMMAND.register(command -> {
            if (!sendingOurs && command != null && typed(command)) {
                sentAt = 0L;
                acceptUntil = 0L;
                latePageUntil = 0L;
                if (hiddenId >= 0 || pageBefore > 0) {
                    // Its menu would come while the hidden one is being paged, and be taken for it.
                    handBack = true;
                }
            }
        });
    }

    /** "/stats" or "/stats 81hp_" typed, but not "/statsreset". */
    private boolean typed(String command) {
        String c = command.trim().toLowerCase(Locale.ROOT);
        return c.equals(command()) || c.startsWith(command() + " ");
    }

    void onJoin() {
        sentAt = 0L;
        acceptUntil = 0L;
        misses = 0;
        hiddenId = -1;
        items.clear();
        unread = false;
        pagesRead.clear();
        pageBefore = 0;
        homePage = 0;
        latePageUntil = 0L;
        lateCloseId = -1;
        handBack = false;
        lateCheck = false;
        pendingCloseId = -1;
        anyThisCheck = false;
        mineRefineSince = 0L;
        // A first check soon after joining, not a whole interval in.
        lastPollAt = 0L;
    }

    /** Waiting for its menu or holding one: no other poller may send meanwhile. */
    private boolean busy(long now) {
        return hiddenId >= 0 || sentAt > 0L || now <= acceptUntil || pageBefore > 0 || now <= latePageUntil
                || pendingCloseId >= 0;
    }

    private static boolean anotherBusy(MenuPoller self, long now) {
        for (MenuPoller p : INSTANCES) {
            if (p != self && p.busy(now)) {
                return true;
            }
        }
        return false;
    }

    void tick(Minecraft client, long now) {
        if (pendingCloseId >= 0 && now > pendingCloseBy) {
            // The player's command brought no menu (a typo, an error in chat). If this side still
            // has no menu of the server's open, the hidden one is still open there: close it, or
            // the player's inventory clicks would go nowhere.
            int id = pendingCloseId;
            pendingCloseId = -1;
            handBack = false;
            try {
                if (client.player != null && client.player.containerMenu.containerId == 0
                        && client.getConnection() != null) {
                    client.getConnection().send(new ServerboundContainerClosePacket(id));
                }
            } catch (Exception | NoSuchMethodError | NoClassDefFoundError ignored) {
                // The server closes it the next time anything else opens.
            }
        }
        if (hiddenId >= 0) {
            if (gotItems && now - lastItemAt >= SETTLE_MS) {
                pageSettled(client, now);
            } else if (now - pageSince >= GIVE_UP_MS) {
                finish(client, now);
            }
            return;
        }
        if (pageBefore > 0 && now > acceptUntil) {
            // The server closed the menu on a page click and no next page came yet.
            pageBefore = 0;
            // The player's own menu is coming instead when they typed the command meanwhile.
            latePageUntil = handBack ? 0L : now + LATE_REPLY_MS;
            conclude(client, now);
        }
        if (sentAt > 0L && now - sentAt > REPLY_WITHIN_MS) {
            sentAt = 0L;   // no menu came; try again next interval
            missed(client);
        }
        if (!onMineRefine.getAsBoolean()) {
            mineRefineSince = 0L;
            return;
        }
        if (mineRefineSince == 0L) {
            mineRefineSince = now;
        }
        if (!auto() && !wanted || busy(now) || now - mineRefineSince < SETTLE_AFTER_JOIN_MS
                || !wanted && now - lastPollAt < intervalMs() || anotherBusy(this, now)) {
            return;
        }
        sendingOurs = true;
        try {
            // Held (a screen open, a command just sent, an Expedition): tried again next tick.
            if (AutoCommands.send(client, command(), now)) {
                wanted = false;
                handBack = false;
                lastPollAt = now;
                sentAt = now;
                acceptUntil = now + LATE_REPLY_MS;
            }
        } finally {
            sendingOurs = false;
        }
    }

    // ------------------------------------------------------- from the mixin

    /** A menu is opening. True to keep it from the screen: it is a menu one of the pollers asked for. */
    public static boolean onOpenScreen(int containerId, Component title) {
        String text = title == null ? "" : title.getString();
        for (MenuPoller p : INSTANCES) {
            // Any menu opening has replaced, on the server, a hidden one left open there.
            p.pendingCloseId = -1;
        }
        boolean taken = false;
        for (MenuPoller p : INSTANCES) {
            if (!taken) {
                taken = p.open(containerId, text);
            } else {
                // Taken by another poller: one holding an older menu lets go of it, since the
                // server has closed it to open this one.
                p.release(containerId);
            }
        }
        return taken;
    }

    /** A menu's whole contents. True if it is a hidden one, taken here. */
    public static boolean onContent(int containerId, int stateId, List<ItemStack> stacks) {
        for (MenuPoller p : INSTANCES) {
            if (p.hiddenId >= 0 && containerId == p.hiddenId) {
                p.stateId = stateId;
                p.unread = true;
                p.items.clear();
                for (ItemStack s : stacks) {
                    p.items.add(s == null ? ItemStack.EMPTY : s.copy());
                }
                p.gotItems = true;
                p.lastItemAt = System.currentTimeMillis();
                return true;
            }
        }
        return false;
    }

    /** One slot of a menu. True if it is a hidden one, taken here. */
    public static boolean onSlot(int containerId, int stateId, int slot, ItemStack stack) {
        for (MenuPoller p : INSTANCES) {
            if (p.hiddenId >= 0 && containerId == p.hiddenId) {
                p.stateId = stateId;
                if (slot >= 0 && slot < 1_000) {
                    p.unread = true;
                    while (p.items.size() <= slot) {
                        p.items.add(ItemStack.EMPTY);
                    }
                    p.items.set(slot, stack == null ? ItemStack.EMPTY : stack.copy());
                    p.gotItems = true;
                }
                p.lastItemAt = System.currentTimeMillis();
                return true;
            }
        }
        return false;
    }

    /**
     * A page arrow was clicked in a hidden menu and its page has not been read yet. The cursor
     * item the server sends meanwhile belongs to that menu, not to the player's inventory.
     */
    public static boolean pagingHidden() {
        for (MenuPoller p : INSTANCES) {
            if (p.pageBefore > 0) {
                return true;
            }
        }
        return false;
    }

    /** The server closing a menu. True if it is a hidden one: the player's own screen stays. */
    public static boolean onClose(int containerId) {
        for (MenuPoller p : INSTANCES) {
            if (p.hiddenId < 0 && p.pendingCloseId >= 0 && containerId == p.pendingCloseId) {
                // The server closed the hidden menu itself, for the player's command: nothing left
                // to close, and the player's own screen stays.
                p.pendingCloseId = -1;
                return true;
            }
            if (p.hiddenId < 0 && containerId == p.lateCloseId && System.currentTimeMillis() <= p.latePageUntil) {
                // The server, lagging, closing the menu a given-up page click was made in: the
                // player's own screen stays.
                p.lateCloseId = -1;
                return true;
            }
            if (p.hiddenId >= 0 && containerId == p.hiddenId) {
                long now = System.currentTimeMillis();
                p.hiddenId = -1;
                if (p.pageBefore > 0 && !p.handBack) {
                    // Closed to open the page clicked to: that menu is still this check's.
                    p.acceptUntil = now + REPLY_WITHIN_MS;
                    return true;
                }
                if (p.handBack) {
                    // Closed for the menu the player typed: nothing more of the check is waited for.
                    p.pageBefore = 0;
                    p.endCheck(Minecraft.getInstance(), now);
                    return true;
                }
                // Read what came; it is already closed on the server's side.
                p.conclude(Minecraft.getInstance(), now);
                return true;
            }
        }
        return false;
    }

    /** Another poller took a new menu: one this poller was holding is gone on the server. */
    private void release(int containerId) {
        if (hiddenId >= 0 && hiddenId != containerId || hiddenId < 0 && pageBefore > 0) {
            hiddenId = -1;
            pageBefore = 0;
            endCheck(Minecraft.getInstance(), System.currentTimeMillis());
        }
    }

    /**
     * The check is over because the server put another menu in its place: nothing more of it is
     * waited for, so the next menu with the title (the player's own) is never taken for it.
     */
    private void endCheck(Minecraft client, long now) {
        sentAt = 0L;
        acceptUntil = 0L;
        latePageUntil = 0L;
        lateCloseId = -1;
        conclude(client, now);
    }

    private boolean open(int containerId, String title) {
        long now = System.currentTimeMillis();
        boolean ours = isMenuTitle(title);
        if (handBack && ours) {
            // The player's own, typed while a hidden check held the menu: shown, and the server
            // has already put it in place of the hidden one.
            handBack = false;
            pendingCloseId = -1;   // theirs replaced the hidden one on the server
            if (hiddenId >= 0 || pageBefore > 0) {
                hiddenId = -1;
                pageBefore = 0;
                endCheck(Minecraft.getInstance(), now);
            }
            return false;
        }
        // A page clicked to, come after it was given up on (lag): taken so it is never shown,
        // read, and closed without another click.
        boolean late = hiddenId < 0 && pageBefore == 0 && now <= latePageUntil;
        boolean asked = now <= acceptUntil || late;
        // The menu can open itself again to refresh while it is being read, or to show the page
        // an arrow was clicked to (whether the server closed the old one first or not).
        boolean reopened = hiddenId >= 0 || pageBefore > 0 && asked;
        if (reopened && !ours) {
            // Another menu took its place on the server (the player opened a shop): it is closed
            // there already, and closing it from here would close the shop instead.
            hiddenId = -1;
            pageBefore = 0;
            endCheck(Minecraft.getInstance(), now);
            return false;
        }
        if (!asked && !reopened || !ours) {
            return false;
        }
        sentAt = 0L;
        acceptUntil = 0L;
        latePageUntil = 0L;
        lateCloseId = -1;
        if (!reopened) {
            pageSince = now;
            items.clear();
            unread = false;
            gotItems = false;
            pagesRead.clear();
            pageClicks = late ? MAX_PAGE_CLICKS : 0;
            lateCheck = late;
            pageBefore = 0;
            homePage = 0;
            anyThisCheck = false;
        }
        hiddenId = containerId;
        lastItemAt = now;
        return true;
    }

    static String plain(String title) {
        return ServerText.plainLetters(ServerText.strip(title == null ? "" : title))
                .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "");
    }

    private void finish(Minecraft client, long now) {
        int id = hiddenId;
        hiddenId = -1;
        if (pageBefore > 0 && !handBack) {
            // A page click given up on: under lag its page may still come, after this close.
            latePageUntil = now + LATE_REPLY_MS;
            lateCloseId = id;
        }
        pageBefore = 0;
        try {
            // Not when the player typed the command meanwhile: the server replaces this menu with
            // theirs, and a close sent now would close theirs (the server does not check the id).
            if (handBack) {
                pendingCloseId = id;
                pendingCloseBy = now + LATE_REPLY_MS;
            } else if (client.getConnection() != null) {
                client.getConnection().send(new ServerboundContainerClosePacket(id));
            }
        } catch (Exception | NoSuchMethodError | NoClassDefFoundError ignored) {
            // The server closes it the next time anything else opens.
        }
        conclude(client, now);
    }

    /**
     * A page's items have stopped coming: read them, then click on toward a page not read yet,
     * or close the menu once every page is read.
     */
    private void pageSettled(Minecraft client, long now) {
        List<String> titles = new ArrayList<>(items.size());
        List<List<String>> lores = new ArrayList<>(items.size());
        slotTexts(titles, lores);
        int page;
        try {
            page = page(titles, lores);
        } catch (Exception e) {
            page = 0;
        }
        if (pageBefore > 0 && page == pageBefore) {
            // The old page again: the server putting back the arrow the click picked up. The page
            // clicked to is still coming, and is waited for until the page gives up. Already read.
            gotItems = false;
            unread = false;
            return;
        }
        pageBefore = 0;
        readItems(titles, lores, now);
        pagesRead.add(page);
        if (homePage == 0) {
            homePage = page;
        }
        int slot = -1;
        if (page > 0 && pageClicks < MAX_PAGE_CLICKS && !handBack) {
            try {
                slot = pageSlot(titles, lores, pagesRead, homePage);
            } catch (Exception e) {
                slot = -1;
            }
        }
        if (slot >= 0 && Compat.clickSlot(client, hiddenId, stateId, slot)) {
            pageClicks++;
            pageBefore = page;
            gotItems = false;
            pageSince = now;
            lastItemAt = now;
            return;
        }
        finish(client, now);
    }

    /** The items' titles and lore by slot; an empty slot, or one that cannot be read, has a null title. */
    private void slotTexts(List<String> titles, List<List<String>> lores) {
        for (ItemStack stack : items) {
            String title = null;
            List<String> lore = List.of();
            try {
                if (stack != null && !stack.isEmpty()) {
                    title = stack.getHoverName().getString();
                    lore = ShopScanner.lore(stack);
                }
            } catch (Exception e) {
                title = null;   // a bad item costs its slot, never the game
                lore = List.of();
            }
            titles.add(title);
            lores.add(lore);
        }
    }

    private void readItems(List<String> titles, List<List<String>> lores, long now) {
        List<ShopItemParser.ItemView> views = new ArrayList<>();
        for (int i = 0; i < titles.size(); i++) {
            if (titles.get(i) != null) {
                views.add(new ShopItemParser.ItemView(titles.get(i), lores.get(i)));
            }
        }
        unread = false;
        menusRead++;
        // As of when the items came, not when they settled: a kill or spawn heard in chat in
        // between is newer than this reading, and the tracker keeps it.
        long at = lastItemAt > 0L && lastItemAt <= now ? lastItemAt : now;
        try {
            anyThisCheck |= read(views, at);
        } catch (Exception ignored) {
            // a bad item costs this reading, never the game
        }
    }

    /** The check is over: read whatever came unread, and count it as a hit or a miss. */
    private void conclude(Minecraft client, long now) {
        if (unread) {
            List<String> titles = new ArrayList<>(items.size());
            List<List<String>> lores = new ArrayList<>(items.size());
            slotTexts(titles, lores);
            readItems(titles, lores, now);
        }
        items.clear();
        unread = false;
        pagesRead.clear();
        boolean any = anyThisCheck;
        anyThisCheck = false;
        boolean wasLate = lateCheck;
        lateCheck = false;
        if (any) {
            misses = 0;
        } else if (!wasLate) {
            // A late page belongs to a check already counted.
            missed(client);
        }
    }

    /**
     * Nothing came back. A few times in a row means the command does not work as expected (a
     * changed command or menu): the check stops, rather than sending it for nothing for ever.
     */
    private void missed(Minecraft client) {
        // Only the automatic check's misses count: a one-off check asked for with it off must not
        // leave misses behind that turn it off as soon as the player turns it on.
        if (!auto() || ++misses < MAX_MISSES) {
            return;
        }
        misses = 0;
        try {
            giveUp(client, MAX_MISSES);
        } catch (Exception ignored) {
            // Telling the player is a courtesy; failing to must not cost the tick.
        }
    }

    /** For /mrhud debug. */
    String describe() {
        return auto() ? "every " + minerefinehud.boss.Interval.format(intervalMs()) : "off";
    }
}
