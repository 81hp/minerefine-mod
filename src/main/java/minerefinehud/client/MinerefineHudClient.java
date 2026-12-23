package minerefinehud.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import minerefinehud.boss.BossAlerts;
import minerefinehud.boss.BossMessageParser;
import minerefinehud.boss.BossStore;
import minerefinehud.boss.BossTracker;
import minerefinehud.boss.BossWorlds;
import minerefinehud.data.ProgressionData;
import minerefinehud.hud.HudLayout;
import minerefinehud.hud.HudModel;
import minerefinehud.hud.HudStyle;
import minerefinehud.hud.Theme;
import minerefinehud.mine.Mine;
import minerefinehud.mine.MineDetector;
import minerefinehud.mine.MineSpots;
import minerefinehud.mine.MiningBlocks;
import minerefinehud.mine.ResourcePickups;
import minerefinehud.progress.ActionBarReader;
import minerefinehud.progress.FragmentCounts;
import minerefinehud.progress.InventoryResources;
import minerefinehud.progress.MineCosts;
import minerefinehud.progress.ProgressPlanner;
import minerefinehud.progress.ProgressSlot;
import minerefinehud.progress.ProgressionLinks;
import minerefinehud.progress.ResourceBalances;
import minerefinehud.shop.PriceLedger;
import minerefinehud.shop.PriceStore;
import minerefinehud.shop.ShopItemParser;
import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Entry point. Wires the tested core up to the game and does as little thinking as possible.
 */
public final class MinerefineHudClient implements ClientModInitializer {

    public static final String MOD_ID = "minerefine-hud";

    private static final Identifier HUD_LAYER = Identifier.fromNamespaceAndPath(MOD_ID, "overlay");

    private final BossTracker bossTracker = new BossTracker();
    private final PriceLedger prices = new PriceLedger();

    /** Mine order read from shop prerequisites, for dimensions newer than the bundled data. */
    private final ProgressionLinks links = new ProgressionLinks();

    private ModConfig config;
    private ProgressionData catalogSource;
    private BossStore bossStore;
    private PriceStore priceStore;
    private Path configFile;

    /** Shop items with a cost the parser could not read, written here for a parser fix. */
    private Path unrecognisedFile;
    private final java.util.Set<String> unrecognisedSeen = new java.util.HashSet<>();
    private boolean toldAboutUnrecognised;

    private KeyMapping keyPosition;
    private KeyMapping keyToggle;
    private KeyMapping keySettings;
    private KeyMapping keyTurret;

    /** Set by /mrhud turret, opened next tick for the same reason as the settings. */
    private boolean openTurretNextTick;

    /** Set by /mrhud config. Opened next tick, after the chat screen the command came from closes. */
    private boolean openSettingsNextTick;

    /** Which world each boss belongs to, for showing only this dimension's timers. */
    private final BossWorlds bossWorlds = new BossWorlds();
    private final BossAlerts bossAlerts = new BossAlerts();

    /** The dimension the player is in, from what they are mining. Empty until something is mined. */
    private Optional<String> currentWorld = Optional.empty();

    /** The gear slot the player is currently holding, if it is a MineRefine item. */
    private Optional<ShopItemParser.GearRef> heldGear = Optional.empty();
    private long lastShopScan;

    /** The last few distinct action bar lines, for /mrhud debug. */
    private final java.util.Deque<String> recentActionBars = new java.util.ArrayDeque<>();
    private Optional<ActionBarReader.Reading> lastActionBarReading = Optional.empty();
    private Optional<String> lastActionBarCurrency = Optional.empty();

    /** Which block belongs to which mine. Learned mappings are saved in config.json. */
    private final MiningBlocks miningBlocks = new MiningBlocks();

    /** Resource items gained, which name the mine being mined outright. */
    private final ResourcePickups resourcePickups = new ResourcePickups();
    private final FragmentCounts fragmentCounts = new FragmentCounts();
    /** The resources carried, counted from the stacks: the balance every bar shows. */
    private final InventoryResources carriedResources = new InventoryResources();
    private long lastCarriedScan;
    private final minerefinehud.mine.MobDrops mobDrops = new minerefinehud.mine.MobDrops();
    private Optional<String> lastPickup = Optional.empty();
    private long lastPickupAt;
    /** The block icon on screen when the last resource was picked up. */
    private Optional<String> lastPickupSprite = Optional.empty();
    /** Where the player stood for the last pickup. */
    private Optional<MineSpots.Spot> lastPickupSpot = Optional.empty();
    private long lastActionBarAt;

    /**
     * The mine the player was last seen mining, from a resource pickup or a known block, whichever
     * happened most recently. The main detection source: this server's sidebar never names it.
     */
    private Optional<String> lastMinedMine = Optional.empty();

    /** When a block nobody has placed was last mined, or 0 while mining known blocks. */
    private long lastUnknownBlockAt;

    /** A pickup and an action bar line this close together came from the same block. */
    private static final long SAME_BLOCK_MS = 3_000L;
    /** When a vault, chest or the inventory was last open: what came in then was not mined. */
    private long lastContainerAt;
    /** The same for a server menu only, a shop or a vault, not the player's own inventory. */
    private long lastShopMenuAt;

    private final ResourceBalances balances = new ResourceBalances();

    /** Where each mine is, for telling apart mines that show the same block. Saved in config.json. */
    private final MineSpots mineSpots = new MineSpots();

    /** Recomputed twice a second from the inventory, so they follow purchases by themselves. */
    private List<ProgressPlanner.ProgressView> progressViews = List.of();
    private long lastProgressCheck;

    /** The Reforger, and whether the sidebar is MineRefine's. */
    private ReforgerClient reforger;
    private BossIndexPoller bossIndex;
    private ExtrasClient extras;
    private TurretLevelsClient turretLevels;
    private ChristmasClient christmas;
    private SalvageGuardClient salvageGuard;

    /** Mine named by the shop most recently opened. A fallback when nothing else names one. */
    private Optional<String> lastShopMine = Optional.empty();
    private long lastShopAt;

    /** Recomputed on a timer rather than every frame: the sidebar barely changes. */
    private Optional<Mine> currentMine = Optional.empty();
    private MineDetector.Source currentMineSource = MineDetector.Source.NONE;
    private long lastMineCheck;

    /** The mine panel's figures, recomputed with the mine rather than every frame. */
    private Optional<MineCosts.View> mineCosts = Optional.empty();

    @Override
    public void onInitializeClient() {
        Path dir = FabricLoader.getInstance().getConfigDir().resolve(MOD_ID);
        configFile = dir.resolve("config.json");
        unrecognisedFile = dir.resolve("unrecognised-shop-items.txt");

        testInstance = this;
        ConfigReset.applyAtLaunch(dir);
        config = ModConfig.load(configFile);
        config.save(configFile);
        miningBlocks.importShared(MiningBlocks.KNOWN_SHARED);
        java.util.Set<String> wrongGuesses = miningBlocks.importShared(config.sharedIcons);
        miningBlocks.importLearned(config.minedBlocks);
        mineSpots.importAll(config.mineSpots);
        if (!wrongGuesses.isEmpty()) {
            // Where a wrong guess was "mined" is where the other mine is: keep that, and it keeps
            // winning there.
            wrongGuesses.forEach(mineSpots::forget);
            config.mineSpots = new java.util.LinkedHashMap<>(mineSpots.export());
            saveLearnedBlocks();
        }
        // After the wrong guesses are forgotten, so a forgotten new-area mine gets its real spot.
        mineSpots.importMissing(minerefinehud.data.BundledSpots.load());
        // Read time 0: older than anything seen this session, so any real reading replaces it.
        config.savedBalances.forEach((currency, amount) -> {
            if (amount != null) {
                balances.update(currency, amount, 0L);
            }
        });

        links.importAll(config.learnedProgression);
        bossWorlds.importAll(config.bossWorlds);

        catalogSource = new ProgressionData(dir.resolve("progression.json"));
        catalogSource.load();
        miningBlocks.nameMinesFrom(catalogSource::catalog);
        // Spots recorded before 1.5.5 while another area's block was taken for a mine: Crystalite
        // was placed in the Sift and won its blocks from then on.
        if (!mineSpots.dropStrays(catalogSource.catalog()).isEmpty()) {
            config.mineSpots = new java.util.LinkedHashMap<>(mineSpots.export());
            config.save(configFile);
        }

        bossStore = new BossStore(dir.resolve("bosses.json"));
        bossStore.load(bossTracker);

        PriceStore.loadTierCounts(prices);
        priceStore = new PriceStore(dir.resolve("prices.json"));
        priceStore.load(prices);
        prices.importLearnedTiers(config.learnedTierCounts);
        PriceStore.loadVerifiedPrices(prices);
        JobSource.set(catalogSource::catalog, prices, () -> config.mineWorlds);

        // First of the tick handlers, so the others see this tick's answer.
        ClientTickEvents.END_CLIENT_TICK.register(client -> ServerCheck.tick(client, System.currentTimeMillis()));

        reforger = new ReforgerClient(config, () -> config.save(configFile), () -> {
            if (config.bossReminderVolume > 0) {
                playReminderSound(Minecraft.getInstance());
            }
        });
        reforger.register();
        bossIndex = new BossIndexPoller(config, () -> config.save(configFile), reforger::onMineRefine,
                this::readBossIndex);
        bossIndex.register();
        extras = new ExtrasClient(config, () -> config.save(configFile), reforger::onMineRefine,
                reforger::seenMineRefine, () -> {
                    if (config.bossReminderVolume > 0) {
                        playReminderSound(Minecraft.getInstance());
                    }
                });
        extras.register();
        new ChangelogClient(dir, () -> minerefinehud.tung.TungMode.menuAccent(
                minerefinehud.hud.Theme.parseOr(config.menuAccent, 0xFFFFD24A))).register();
        TungClient.register();
        turretLevels = new TurretLevelsClient(config, () -> config.save(configFile), reforger::seenMineRefine);
        turretLevels.register();
        christmas = new ChristmasClient(config);
        christmas.register();
        salvageGuard = new SalvageGuardClient(config);
        salvageGuard.register();

        registerKeyBindings();
        ActionBarHook.listen(this::onActionBar);
        registerChatHooks();
        registerConnectionHooks();
        registerShopLearning();
        registerProgressTracking();
        registerBossReminder();
        registerDebugCommand();
        registerHud();
    }

    // --------------------------------------------------------------- keybinds

    /**
     * F6 for the move screen; the toggle and settings keys ship unbound.
     *
     * F6 is free in vanilla and is a reasonable default for the screen people will actually want
     * to find, and it links to the settings. The others ship unbound on purpose: a mod that
     * silently claims more keys is the kind of thing that breaks someone's muscle memory without
     * explaining itself. All are rebindable in Options, Controls under "MineRefine HUD".
     */
    private void registerKeyBindings() {
        // VERSION SENSITIVE. Since 1.21.9 a category is an Identifier-backed object rather than a
        // translation key string. Its label is looked up as key.category.<namespace>.<path>,
        // which is why en_us.json uses key.category.minerefine-hud.main.
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

        keyPosition = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.minerefine-hud.position",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_F6,
                category));

        keyToggle = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.minerefine-hud.toggle",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                category));

        keySettings = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.minerefine-hud.settings",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                category));

        keyTurret = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.minerefine-hud.turret",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                category));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (keyTurret.consumeClick()) {
                Compat.setScreen(client, new TurretScreen(null));
            }
            if (openTurretNextTick && Compat.screen(client) == null) {
                openTurretNextTick = false;
                Compat.setScreen(client, new TurretScreen(null));
            }
            while (keyPosition.consumeClick()) {
                openPositionScreen(client);
            }
            while (keyToggle.consumeClick()) {
                config.enabled = !config.enabled;
                config.save(configFile);
            }
            while (keySettings.consumeClick()) {
                openSettings(client);
            }
            if (openSettingsNextTick && Compat.screen(client) == null) {
                openSettingsNextTick = false;
                openSettings(client);
            }
        });
    }

    private void openSettings(Minecraft client) {
        if (client == null) {
            return;
        }
        Compat.setScreen(client, new SettingsScreen(null, config, this::settingsChanged,
                () -> openPositionScreen(client), this::previews, this::bossNames, extras,
                this::resetBosses, this::resetSphinxMines, christmas::resetRates));
    }

    /**
     * Forgets every boss timer and every boss's learned world, then reads /bossindex once to
     * learn them again: for bosses picked up somewhere they do not belong, such as another server.
     */
    private void resetBosses() {
        bossTracker.clear();
        bossStore.save(bossTracker);
        bossWorlds.clear();
        config.bossWorlds = new java.util.LinkedHashMap<>(bossWorlds.export());
        config.save(configFile);
        bossIndex.requestNow();
    }

    /**
     * The Mine tab's reset: forgets what was learned for one Sphinx Valley mine, or all of them,
     * in the running game as well as in config.json, so the next shop opened and block mined
     * learn it again. See {@link ModConfig#forgetSphinxMines}.
     *
     * @param mine the mine, or empty for every Sphinx Valley mine
     */
    private void resetSphinxMines(Optional<String> mine) {
        java.util.Map<String, String> learnedBefore = miningBlocks.learned();
        java.util.Map<String, List<String>> sharedBefore = miningBlocks.shared();
        config.minedBlocks = new java.util.LinkedHashMap<>(learnedBefore);
        config.sharedIcons = new java.util.LinkedHashMap<>(sharedBefore);
        config.mineSpots = new java.util.LinkedHashMap<>(mineSpots.export());
        java.util.Map<String, Long> balancesBefore = new java.util.LinkedHashMap<>();
        balances.all().forEach((currency, reading) -> balancesBefore.put(currency, reading.amount()));
        config.savedBalances = new java.util.LinkedHashMap<>(balancesBefore);
        java.util.Set<String> spotsBefore = new java.util.HashSet<>(config.mineSpots.keySet());

        config.forgetSphinxMines(mine.map(List::of).orElse(List.of()));

        java.util.Set<String> sprites = new java.util.LinkedHashSet<>(learnedBefore.keySet());
        sprites.addAll(sharedBefore.keySet());
        for (String sprite : sprites) {
            String learnedNow = config.minedBlocks.get(sprite);
            List<String> sharedNow = config.sharedIcons.get(sprite);
            if (java.util.Objects.equals(learnedNow, learnedBefore.get(sprite))
                    && java.util.Objects.equals(sharedNow, sharedBefore.get(sprite))) {
                continue;
            }
            miningBlocks.forget(sprite);
            if (sharedNow != null) {
                miningBlocks.markShared(sprite, sharedNow);
            }
            if (learnedNow != null) {
                miningBlocks.importLearned(java.util.Map.of(sprite, learnedNow));
            }
        }
        java.util.Set<String> forgottenSpots = new java.util.HashSet<>();
        spotsBefore.stream().filter(m -> !config.mineSpots.containsKey(m)).forEach(m -> {
            mineSpots.forget(m);
            forgottenSpots.add(m);
        });
        // As after a relog: a forgotten mine is placed where the mod ships it, and only that one.
        java.util.Map<String, MineSpots.Spot> bundled = new java.util.LinkedHashMap<>();
        minerefinehud.data.BundledSpots.load().forEach((m, spot) -> {
            if (m != null && forgottenSpots.contains(m.trim().toLowerCase(java.util.Locale.ROOT))) {
                bundled.put(m, spot);
            }
        });
        mineSpots.importMissing(bundled);
        balancesBefore.keySet().stream().filter(c -> !config.savedBalances.containsKey(c))
                .forEach(c -> balances.restore(c, Optional.empty()));

        // What was being mined or shopped a moment ago may be a forgotten mine's: it is learned again.
        lastMinedMine = Optional.empty();
        lastActionBarCurrency = Optional.empty();
        if (lastShopMine.filter(m -> mine.isEmpty() ? MineDetector.inSphinxValley(m)
                : m.equalsIgnoreCase(mine.get())).isPresent()) {
            lastShopMine = Optional.empty();
            lastShopAt = 0L;
        }
        lastPickup = Optional.empty();
        lastPickupSprite = Optional.empty();
        lastPickupSpot = Optional.empty();
        config.minedBlocks = new java.util.LinkedHashMap<>(miningBlocks.learned());
        config.sharedIcons = new java.util.LinkedHashMap<>(miningBlocks.shared());
        config.mineSpots = new java.util.LinkedHashMap<>(mineSpots.export());
        config.save(configFile);
        lastMineCheck = 0L;
    }

    /** Settings apply live: the HUD reads the config every frame. This saves and re-plans now. */
    private void settingsChanged() {
        config.save(configFile);
        lastProgressCheck = 0L;
        lastMineCheck = 0L;
    }

    /** One panel in the move screen, and where its new position and size go. */
    private record Movable(HudPositionScreen.Panel panel,
                           java.util.function.Consumer<HudLayout.Placement> place,
                           ModConfig.Look look) {}

    /** Example panels for the settings screen's previews, drawn with the player's own settings. */
    private SettingsScreen.Previews previews() {
        HudModel.Options options = config.toOptions();
        return new SettingsScreen.Previews(
                minerefinehud.hud.SamplePanels.mine(options),
                minerefinehud.hud.SamplePanels.bosses(options),
                minerefinehud.hud.SamplePanels.progress(options.progressLines()),
                minerefinehud.hud.SamplePanels.alert(),
                minerefinehud.hud.SamplePanels.mining(),
                minerefinehud.hud.SamplePanels.stats(),
                minerefinehud.hud.SamplePanels.drops(),
                minerefinehud.hud.SamplePanels.beacon(),
                minerefinehud.hud.SamplePanels.outposts());
    }

    /**
     * Opens the drag screen with the live panel contents as the previews, so what gets
     * positioned is the real panel at its real size. An empty panel gets a stand-in, otherwise
     * the boss panel could not be placed until a boss had been seen.
     */
    private void openPositionScreen(Minecraft client) {
        if (client == null) {
            return;
        }
        long now = System.currentTimeMillis();
        HudModel.Options options = config.toOptions();
        List<Movable> movables = new java.util.ArrayList<>();

        List<HudModel.Line> minePreview = HudModel.costPanel(mineCosts, upgradeView(), options);
        if (minePreview.isEmpty()) {
            minePreview = List.of(HudModel.Line.of("Mine costs", HudModel.Style.HEADER),
                    HudModel.Line.of("nothing to show yet", HudModel.Style.DIM));
        }

        List<HudModel.Line> bossPreview = HudModel.bossPanel(visibleBosses(now), options, reforger.reforgerRows(now));
        if (bossPreview.isEmpty()) {
            bossPreview = List.of(HudModel.Line.of("Bosses", HudModel.Style.HEADER),
                    HudModel.Line.of("no timers yet", HudModel.Style.DIM));
        }

        List<HudModel.Line> progressPreview = HudModel.progressPanel(planAllProgress(), options.progressLines());
        if (progressPreview.isEmpty()) {
            progressPreview = List.of(HudModel.Line.of("Progress bars", HudModel.Style.HEADER),
                    HudModel.Line.of("add one in Settings", HudModel.Style.DIM));
        }

        List<HudModel.Line> alertPreview = HudModel.alertPanel(List.of("Angry Archaeologist"));

        movables.add(new Movable(new HudPositionScreen.Panel("Mine", minePreview,
                config.minePlacement(), ModConfig.DEFAULT_MINE_PLACEMENT, config.mineLook.scale, 1.0, HudRenderer.Look.of(config, config.mineLook)),
                config::setMinePlacement, config.mineLook));
        movables.add(new Movable(new HudPositionScreen.Panel("Progress", progressPreview,
                config.progressPlacement(), ModConfig.DEFAULT_PROGRESS_PLACEMENT, config.progressLook.scale, 1.0, HudRenderer.Look.of(config, config.progressLook)),
                config::setProgressPlacement, config.progressLook));
        if (config.showMiningRate) {
            movables.add(new Movable(new HudPositionScreen.Panel("Mining", extras.miningPanel(progressViews, miningBalance()),
                    config.miningPlacement(), ModConfig.DEFAULT_MINING_PLACEMENT, config.miningLook.scale, 1.0, HudRenderer.Look.of(config, config.miningLook)),
                    config::setMiningPlacement, config.miningLook));
        }
        if (config.showStats) {
            movables.add(new Movable(new HudPositionScreen.Panel("Stats", extras.statsPanel(),
                    config.statsPlacement(), ModConfig.DEFAULT_STATS_PLACEMENT, config.statsLook.scale, 1.0, HudRenderer.Look.of(config, config.statsLook)),
                    config::setStatsPlacement, config.statsLook));
        }
        if (config.showDrops) {
            movables.add(new Movable(new HudPositionScreen.Panel("Rare drops", extras.dropsPanel(now),
                    config.dropsPlacement(), ModConfig.DEFAULT_DROPS_PLACEMENT, config.dropsLook.scale, 1.0, HudRenderer.Look.of(config, config.dropsLook)),
                    config::setDropsPlacement, config.dropsLook));
        }
        if (config.showBeacon) {
            List<HudModel.Line> beaconPreview = extras.beaconPanel(now);
            movables.add(new Movable(new HudPositionScreen.Panel("Beacon Mine", beaconPreview,
                    config.beaconPlacement(), ModConfig.DEFAULT_BEACON_PLACEMENT, config.beaconLook.scale, 1.0, HudRenderer.Look.of(config, config.beaconLook)),
                    config::setBeaconPlacement, config.beaconLook));
        }
        if (config.showOutposts) {
            movables.add(new Movable(new HudPositionScreen.Panel("Outposts", extras.outpostPanel(now),
                    config.outpostPlacement(), ModConfig.DEFAULT_OUTPOST_PLACEMENT, config.outpostLook.scale, 1.0, HudRenderer.Look.of(config, config.outpostLook)),
                    config::setOutpostPlacement, config.outpostLook));
        }
        if (config.showTurretLevels) {
            movables.add(new Movable(new HudPositionScreen.Panel("Turret levels", turretLevels.preview(),
                    config.turretLevelsPlacement(), ModConfig.DEFAULT_TURRET_LEVELS_PLACEMENT,
                    config.turretLevelsLook.scale, 1.0, HudRenderer.Look.of(config, config.turretLevelsLook)),
                    config::setTurretLevelsPlacement, config.turretLevelsLook));
        }
        if (config.christmasEnabled) {
            movables.add(new Movable(new HudPositionScreen.Panel("Christmas", christmas.preview(),
                    config.christmasPlacement(), ModConfig.DEFAULT_CHRISTMAS_PLACEMENT,
                    config.christmasLook.scale, 1.0, HudRenderer.Look.of(config, config.christmasLook)),
                    config::setChristmasPlacement, config.christmasLook));
        }
        movables.add(new Movable(new HudPositionScreen.Panel("Bosses", bossPreview,
                config.bossPlacement(), ModConfig.DEFAULT_BOSS_PLACEMENT, config.bossLook.scale, 1.0, HudRenderer.Look.of(config, config.bossLook)),
                config::setBossPlacement, config.bossLook));
        movables.add(new Movable(new HudPositionScreen.Panel("Reminder", alertPreview,
                config.alertPlacement(), ModConfig.DEFAULT_ALERT_PLACEMENT, config.alertLook.scale, 2.0, HudRenderer.Look.of(config, config.alertLook)),
                config::setAlertPlacement, config.alertLook));

        Compat.setScreen(client, new HudPositionScreen(null, movables.stream().map(Movable::panel).toList(),
                config.hudScale,
                saved -> {
                    for (int i = 0; i < movables.size(); i++) {
                        movables.get(i).place().accept(saved.placements().get(i));
                        movables.get(i).look().scale = saved.scales().get(i);
                    }
                    config.save(configFile);
                },
                () -> openSettings(client)));
    }

    // ------------------------------------------------------------------ hooks

    private void registerChatHooks() {
        // Boss broadcasts are server system messages, not player chat, so GAME is the right
        // event. Using the chat event instead would miss them entirely and would also let a
        // player spoof a boss timer by typing the message.
        ClientReceiveMessageEvents.GAME.register((Component message, boolean overlay) -> {
            if (!ServerCheck.active(config)) {
                return;
            }
            String text = message.getString();

            if (overlay) {
                // Older servers still send the action bar as a flagged chat message. Most send
                // it as its own packet, which only the InGameHud mixin sees.
                onActionBar(text);
                return;
            }

            // Another server's bosses are not MineRefine's: learned there, they showed up here.
            if (!reforger.seenMineRefine()) {
                return;
            }
            mobDrops.onChat(text, System.currentTimeMillis(), catalogSource.catalog()).ifPresent(this::onMobDrop);
            BossMessageParser.parse(text).ifPresent(event -> {
                long now = System.currentTimeMillis();
                switch (event.kind()) {
                    case SPAWNED -> bossTracker.onSpawned(event.bossName(), now);
                    case SLAIN -> bossTracker.onSlain(event.bossName(), now);
                }
                bossStore.save(bossTracker);

                // Broadcasts only reach players in that area, so this is the boss's world.
                if (bossWorlds.learn(event.bossName(), currentWorld, catalogSource.catalog())) {
                    config.bossWorlds = new java.util.LinkedHashMap<>(bossWorlds.export());
                    config.save(configFile);
                }
            });
        });
    }

    private void registerConnectionHooks() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            // Anything measured across a join is untrustworthy, so stop any pending measurement.
            ServerCheck.onJoin();
            bossTracker.onContinuityBreak();
            currentMine = Optional.empty();
            currentMineSource = MineDetector.Source.NONE;
            lastShopMine = Optional.empty();
            lastShopAt = 0L;
            lastMinedMine = Optional.empty();
            lastPickup = Optional.empty();
            lastPickupSprite = Optional.empty();
            lastPickupSpot = Optional.empty();
            currentWorld = Optional.empty();
            lastUnknownBlockAt = 0L;
            resourcePickups.reset();
            mobDrops.reset();
            fragmentCounts.reset();
            carriedResources.reset();
            lastCarriedScan = 0L;
            // A warp menu on the server before is not a shop on this one.
            lastContainerAt = 0L;
            lastShopMenuAt = 0L;
            AutoCommands.onJoin();
            reforger.onJoin();
            bossIndex.onJoin();
            extras.onJoin();
            christmas.onJoin();
            salvageGuard.onJoin();
            // Cheap, and lets a replaced progression.json in the config folder apply on rejoin.
            catalogSource.load();
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ServerCheck.onDisconnect();
            bossTracker.onContinuityBreak();
            bossStore.save(bossTracker);
            priceStore.save(prices);
            saveBalances();
            // The next server's inventory is not this one's: until it is counted, the bars keep
            // what this one held.
            balances.clearCarried();
            carriedResources.reset();
        });
    }

    /**
     * Learns prices from any shop menu the player opens.
     *
     * Entirely passive. Nothing is opened, clicked or hovered: the client already holds the
     * contents of a screen the player opened, so this only reads what is on their screen anyway.
     * Throttled because a container's contents arrive over a few ticks after it opens, so one
     * scan on open would miss most of it.
     */
    private void registerShopLearning() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client == null || client.player == null || !ServerCheck.active(config)) {
                return;
            }

            long now = System.currentTimeMillis();

            // Read the gear in hand, which gives the level the player already owns.
            try {
                String held = client.player.getMainHandItem().getHoverName().getString();
                Optional<ShopItemParser.GearRef> ref = ShopItemParser.parseTitle(held);
                if (ref.isPresent()) {
                    heldGear = ref;
                }
            } catch (Exception ignored) {
                // Not worth a crash; the HUD simply omits the upgrade line.
            }

            if (Compat.screen(client) == null) {
                return;
            }

            if (now - lastShopScan < 500L) {
                return;
            }
            lastShopScan = now;

            List<ShopItemParser.ItemView> items = ShopScanner.visibleItems(client);
            String title = ShopScanner.screenTitle(client);
            if (readBossIndex(items, now)) {
                // Opened by the player, or shown because its title was not known yet: from now
                // on the automatic check knows this menu by its title.
                bossIndex.learnTitle(title);
            }
            // The player's own /stats: read it, and the hidden check knows its title from then on.
            extras.onVisibleMenu(title, items, now);
            List<ShopItemParser.Entry> entries = ShopItemParser.parseAll(items);
            recordUnrecognised(client, ShopItemParser.unrecognised(items));
            // The mine whose shop this is, from its priced rows. A boss's shop stands in no mine.
            Optional<String> shopMineNow = MineDetector.mostCommon(entries.stream().map(ShopItemParser.Entry::mine).toList())
                    .filter(mine -> !MineDetector.isBossName(catalogSource.catalog(), mine));
            ShopItemParser.balanceReadings(items).forEach((currency, reading) -> {
                // Only the shop's own currency says its mine is new: a fragment shop's 0 does not.
                boolean ownCurrency = shopMineNow.map(m -> catalogSource.catalog().serverName(m)
                        .equalsIgnoreCase(catalogSource.catalog().serverName(currency))).orElse(false);
                miningBlocks.onShopSeen(currency, ownCurrency ? reading.amount() : -1L, now);
                // "(637M)" is rounded: an exact balance it could be rounded from is kept, so the
                // bars do not jump to the rounded figure every time a shop is opened.
                boolean keepExact = reading.precision() > 1L && balances.get(currency)
                        .filter(r -> reading.agreesWith(r.amount())).isPresent();
                if (!keepExact) {
                    balances.update(currency, reading.amount(), now);
                }
                // Matching a mined total to a balance needs it to the percent; "(5B)" is not.
                if ((reading.precision() == 1L || reading.precision() * 100L <= reading.amount())
                        && miningBlocks.onShopBalance(currency, reading.amount(), now)) {
                    saveLearnedBlocks();
                }
            });
            boolean pricesChanged = false;
            for (ShopItemParser.Entry entry : entries) {
                if (prices.record(entry, now) != PriceLedger.Result.UNCHANGED) {
                    pricesChanged = true;
                }
            }
            if (prices.listingsSeen(entries, now)) {
                pricesChanged = true;
                config.learnedTierCounts = new java.util.LinkedHashMap<>(prices.exportLearnedTiers());
                config.save(configFile);
            }
            // Saved the moment something new is read, not on close or disconnect: a crash with
            // the shop still open must not lose what was just learned.
            if (pricesChanged) {
                priceStore.save(prices);
                lastMineCheck = 0L;   // show the new figures in the mine panel straight away
            }

            boolean linksChanged = false;
            for (ShopItemParser.Link link : ShopItemParser.links(items)) {
                linksChanged |= links.learn(link.mine(), link.gear(), link.previousMine());
            }
            if (linksChanged) {
                config.learnedProgression = new java.util.LinkedHashMap<>(links.export());
                config.save(configFile);
            }

            // Only priced rows count: the player's own inventory is part of the same screen.
            shopMineNow.ifPresent(mine -> {
                lastShopMine = Optional.of(mine);
                lastShopAt = now;
                // A Sphinx Valley shop stands at its mine: that is where the mine is, and where the
                // player is at it (see MineDetector.atShop). Kept across a relog, since the player
                // comes back where they left; saved only when it changes.
                Optional<MineSpots.Spot> at = playerSpot();
                if (MineDetector.inSphinxValley(mine) && at.isPresent()) {
                    MineSpots.Spot was = config.sphinxShops.get(mine);
                    boolean moved = was == null || was.distanceTo(at.get()) > 2.0;
                    if (moved) {
                        config.sphinxShops.put(mine, at.get());
                    }
                    if (mineSpots.record(mine, at.get())) {
                        config.mineSpots = new java.util.LinkedHashMap<>(mineSpots.export());
                        moved = true;
                    }
                    if (moved) {
                        config.save(configFile);
                    }
                }
                lastMineCheck = 0L;   // re-detect as soon as the HUD is visible again
            });

            // A price that moved is worth saying out loud: it usually means a balance patch, and
            // silently swapping the number would leave the player trusting a figure they never
            // saw change. Off by default since a balance patch says so twenty lines at a time; the
            // changes are drained either way, so turning it on never floods chat with old ones.
            for (PriceLedger.PriceChange change : prices.drainChanges()) {
                if (!config.priceChangeChat) {
                    continue;
                }
                Compat.chat(client, Component.literal(
                        "[MineRefine] " + change.mine() + " " + change.gear() + " "
                        + minerefinehud.shop.RomanNumerals.toRoman(change.level())
                        + ": " + minerefinehud.shop.Amounts.format(change.from())
                        + " -> " + minerefinehud.shop.Amounts.format(change.to())));
            }
        });
    }

    /**
     * The /bossindex menu names every boss with its state: up, or back in so long. Those are the
     * server's own timers, so they fix a countdown that was guessed or missing. True if the menu
     * held any boss, which is how the index is told from other menus.
     */
    private boolean readBossIndex(List<ShopItemParser.ItemView> items, long now) {
        boolean changed = false;
        boolean any = false;
        for (ShopItemParser.ItemView item : items) {
            var entry = minerefinehud.boss.BossIndex.entry(item.title(), item.lore());
            if (entry.isEmpty()) {
                continue;
            }
            any = true;
            var e = entry.get();
            changed |= e.alive() ? bossTracker.onIndexAlive(e.bossName(), now)
                    : bossTracker.onIndexRespawnIn(e.bossName(), e.respawnMs(), now);
        }
        if (changed) {
            bossStore.save(bossTracker);
        }
        return any;
    }

    /**
     * Appends shop items that carry a cost but could not be read, each once per session, and says
     * so in chat the first time. A shape the parser has never seen, charms for instance, would
     * otherwise be skipped without a trace and its prices never learned.
     */
    private void recordUnrecognised(Minecraft client, List<ShopItemParser.ItemView> unknown) {
        StringBuilder out = new StringBuilder();
        for (ShopItemParser.ItemView item : unknown) {
            if (!unrecognisedSeen.add(item.title())) {
                continue;
            }
            out.append(revealHidden(item.title())).append('\n');
            for (String line : item.lore()) {
                out.append("    | ").append(revealHidden(line == null ? "" : line)).append('\n');
            }
            out.append('\n');
        }
        if (out.isEmpty()) {
            return;
        }
        try {
            java.nio.file.Files.createDirectories(unrecognisedFile.getParent());
            java.nio.file.Files.writeString(unrecognisedFile, out.toString(), java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception ignored) {
            return;
        }
        if (!toldAboutUnrecognised && client.player != null) {
            toldAboutUnrecognised = true;
            Compat.chat(client, Component.literal("[MineRefine] Some shop items could not be read. Saved to "
                    + "config/minerefine-hud/unrecognised-shop-items.txt so the parser can be fixed."));
        }
    }

    /** Builds the upgrade panel from the gear in hand and whatever prices have been learned. */
    private Optional<HudModel.UpgradeView> upgradeView() {
        if (heldGear.isEmpty()) {
            return Optional.empty();
        }
        ShopItemParser.GearRef g = heldGear.get();
        // Tier counts vary by item; the spreadsheet total is how the ledger tells them apart.
        int max = Math.max(g.level(), prices.maxLevel(g.mine(), g.gear(),
                catalogSource.catalog().pieceTotal(g.mine(), g.gear())));

        var next = g.level() >= max ? Optional.<PriceLedger.Price>empty()
                : prices.nextUpgrade(g.mine(), g.gear(), g.level());
        return Optional.of(new HudModel.UpgradeView(
                g.mine(),
                g.gear(),
                g.level(),
                max,
                next.map(p -> java.util.OptionalLong.of(p.amount())).orElse(java.util.OptionalLong.empty()),
                prices.remainingCost(g.mine(), g.gear(), g.level(), max),
                next.map(p -> p.source() == PriceLedger.Source.OBSERVED).orElse(false)));
    }

    /**
     * VERSION SENSITIVE. Fabric API has moved HUD registration twice: HudRenderCallback, then
     * HudLayerRegistrationCallback, and on 1.21.11 a static HudElementRegistry. HudRenderCallback
     * still exists but is deprecated, so this uses the registry, which keeps the overlay anchored
     * to a named vanilla element instead of drawing at an arbitrary point in the frame.
     */
    private void registerHud() {
        HudElementRegistry.attachElementAfter(
                VanillaHudElements.MISC_OVERLAYS,
                HUD_LAYER,
                (context, tickCounter) -> renderHud(context));
    }

    // ----------------------------------------------------------------- render

    private void renderHud(net.minecraft.client.gui.GuiGraphicsExtractor context) {
        if (!config.enabled || !ServerCheck.active(config)) {
            return;
        }

        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null || Compat.hudHidden(client)) {
            return;
        }
        if (Compat.screen(client) != null
                && !(Compat.screen(client) instanceof net.minecraft.client.gui.screens.ChatScreen)) {
            // The position screen draws its own copy of the panel, so suppress this one.
            return;
        }

        long now = System.currentTimeMillis();
        refreshCurrentMine(client, now);

        HudModel.Options options = config.toOptions();
        List<BossTracker.BossView> bosses = visibleBosses(now);
        // Parsed once a frame, not once a panel.
        HudStyle style = config.style();
        Theme theme = config.theme();

        HudLayout.Rect mine = drawPanel(context, client, HudModel.costPanel(mineCosts, upgradeView(), options),
                config.minePlacement(), config.mineLook, style, theme);
        if (mine != null && minerefinehud.tung.TungMode.on()) {
            drawTungBeside(context, mine);
        }
        List<HudModel.Line> progress = HudModel.progressPanel(progressViews, options.progressLines());
        drumWhenFull(progress);
        drawPanel(context, client, progress, config.progressPlacement(), config.progressLook, style, theme);
        drawPanel(context, client, extras.miningPanel(progressViews, miningBalance()),
                config.miningPlacement(), config.miningLook, style, theme);
        drawPanel(context, client, extras.statsPanel(), config.statsPlacement(), config.statsLook, style, theme);
        drawPanel(context, client, extras.dropsPanel(now), config.dropsPlacement(), config.dropsLook, style, theme);
        drawPanel(context, client, extras.beaconPanel(now), config.beaconPlacement(), config.beaconLook, style, theme);
        drawPanel(context, client, extras.outpostPanel(now), config.outpostPlacement(), config.outpostLook, style, theme);
        drawPanel(context, client, turretLevels.panel(),
                config.turretLevelsPlacement(), config.turretLevelsLook, style, theme);
        drawPanel(context, client, christmas.panel(), config.christmasPlacement(), config.christmasLook, style, theme);
        drawPanel(context, client, HudModel.bossPanel(bosses, options, reforger.reforgerRows(now)),
                config.bossPlacement(), config.bossLook, style, theme);

        List<String> due = config.bossReminder
                ? BossAlerts.active(bosses, reminderLeadMs()).stream().map(BossTracker.BossView::displayName).toList()
                : List.of();
        List<String> otherAlerts = new java.util.ArrayList<>(reforger.alerts(now, false));
        otherAlerts.addAll(extras.beaconAlerts(now));
        otherAlerts.addAll(extras.outpostAlerts(now));
        drawAlerts(context, client, HudModel.alertPanel(due, otherAlerts), style, theme);
    }

    /** The balance of the mine the mining panel measures, as the action bar last showed it. */
    private java.util.OptionalLong miningBalance() {
        String mine = extras.miningMine();
        if (mine.isEmpty()) {
            return java.util.OptionalLong.empty();
        }
        return balances.get(mine).map(r -> java.util.OptionalLong.of(r.amount()))
                .orElse(java.util.OptionalLong.empty());
    }

    /** Panel pixels between two reminder bubbles, before scaling. */
    private static final int ALERT_GAP = 3;

    /**
     * The reminders, each in its own bubble, stacked from where the reminder panel is placed: two
     * at once (a boss and the Beacon Mine, say) read as two messages rather than one box.
     */
    private void drawAlerts(net.minecraft.client.gui.GuiGraphicsExtractor context, Minecraft client,
                            List<HudModel.Line> lines, HudStyle style, Theme theme) {
        if (lines.isEmpty()) {
            return;
        }
        HudRenderer.Look look = HudRenderer.Look.of(config, config.alertLook, style, theme);
        double scale = config.effectiveScale(config.alertLook);
        List<minerefinehud.hud.PanelPainter.Painted> bubbles = new java.util.ArrayList<>();
        List<int[]> sizes = new java.util.ArrayList<>();
        for (HudModel.Line line : lines) {
            var painted = HudRenderer.paint(client.font, List.of(line), look);
            if (painted.isEmpty()) {
                continue;
            }
            bubbles.add(painted);
            sizes.add(new int[] { HudLayout.scaled(painted.width(), scale), HudLayout.scaled(painted.height(), scale) });
        }
        List<HudLayout.Rect> rects = HudLayout.stack(config.alertPlacement(), sizes,
                HudLayout.scaled(ALERT_GAP, scale), context.guiWidth(), context.guiHeight());
        for (int i = 0; i < rects.size(); i++) {
            HudRenderer.render(context, bubbles.get(i), rects.get(i), scale);
        }
    }

    /** @return where the panel was drawn, or null when it had nothing to show */
    private HudLayout.Rect drawPanel(net.minecraft.client.gui.GuiGraphicsExtractor context, Minecraft client,
                           List<HudModel.Line> lines, HudLayout.Placement placement, ModConfig.Look look,
                           HudStyle style, Theme theme) {
        if (lines.isEmpty()) {
            return null;
        }
        var painted = HudRenderer.paint(client.font, lines, HudRenderer.Look.of(config, look, style, theme));
        if (painted.isEmpty()) {
            return null;
        }
        double scale = config.effectiveScale(look);
        HudLayout.Rect rect = HudRenderer.rect(painted, placement, scale, context.guiWidth(), context.guiHeight());
        HudRenderer.render(context, painted, rect, scale);
        return rect;
    }

    /**
     * Tung Tung Tung Sahur beside the mine panel, as tall as it: on its left, or on its right
     * when the panel sits against the left edge.
     */
    private void drawTungBeside(net.minecraft.client.gui.GuiGraphicsExtractor context, HudLayout.Rect rect) {
        minerefinehud.tung.TungMode.beside(rect.x(), rect.y(), rect.width(), rect.height(),
                context.guiWidth(), context.guiHeight()).ifPresent(box -> TungClient.draw(context, box));
    }

    /**
     * The drum, when the mode is on and a progress bar shown just filled up. Keyed on the upgrade
     * itself (slot, mine, piece, level, amount) rather than its line, so bars moving around the
     * panel never sound; buying the upgrade moves to the next level, a new bar, so that is quiet
     * too. The planner calls a bar FINISHED the moment it can be afforded: that is the 100% wanted.
     */
    private void drumWhenFull(List<HudModel.Line> shown) {
        if (!minerefinehud.tung.TungMode.on() || shown.isEmpty()) {
            return;
        }
        boolean full = false;
        for (ProgressPlanner.ProgressView v : progressViews) {
            if (v.state() != ProgressPlanner.State.TRACKING && v.state() != ProgressPlanner.State.FINISHED) {
                continue;
            }
            String key = v.slot() + "|" + v.mine() + "|" + v.gear() + "|" + v.targetLevel() + "|" + v.toLevel()
                    + "x" + v.quantity();
            full |= minerefinehud.tung.TungMode.filledUp(key, v.fraction());
        }
        if (full) {
            TungClient.drum();
        }
    }

    /** Timers for the dimension the player is in, or every dimension if they chose that. */
    private List<BossTracker.BossView> visibleBosses(long now) {
        if (!config.watchedBosses.isEmpty()) {
            return BossWorlds.watching(bossTracker.views(now), config.watchedBosses);
        }
        return bossWorlds.filter(bossTracker.views(now), currentWorld, catalogSource.catalog(),
                config.showAllBossWorlds);
    }

    /**
     * Every boss the player could pick to watch: the names the timers use, then the data's bosses
     * not heard of yet.
     */
    private List<String> bossNames() {
        List<String> out = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (BossTracker.BossView v : bossTracker.views(System.currentTimeMillis())) {
            if (seen.add(BossWorlds.key(v.displayName()))) {
                out.add(v.displayName());
            }
        }
        for (Mine boss : catalogSource.catalog().bosses()) {
            if (seen.add(BossWorlds.key(boss.name()))) {
                out.add(boss.name());
            }
        }
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    private long reminderLeadMs() {
        return config.bossReminderSeconds * 1000L;
    }

    /**
     * Plays the reminder sound once per respawn. A tick handler rather than the HUD, so it still
     * sounds with the inventory or a shop open, when the HUD is not drawn.
     */
    private void registerBossReminder() {
        // Before the senders below, so they see this tick's sidebar and world.
        ClientTickEvents.END_CLIENT_TICK.register(client -> AutoCommands.tick(client, System.currentTimeMillis()));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client != null && client.player != null && ServerCheck.active(config)) {
                bossIndex.tick(client, System.currentTimeMillis());
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client == null || client.player == null || !config.bossReminder || !ServerCheck.active(config)) {
                return;
            }
            long now = System.currentTimeMillis();
            List<BossTracker.BossView> rung = bossAlerts.newlyDue(visibleBosses(now), now, reminderLeadMs());
            if (!rung.isEmpty() && config.bossReminderSound && config.bossReminderVolume > 0) {
                playReminderSound(client);
            }
        });
    }

    /**
     * VERSION SENSITIVE. A UI sound through the sound manager, so it plays at full volume wherever
     * the player stands and is not heard by anyone else, unlike a sound played at the player.
     */
    private void playReminderSound(Minecraft client) {
        try {
            net.minecraft.sounds.SoundEvent sound = SoundEvents.NOTE_BLOCK_PLING.value();
            float volume = config.bossReminderVolume / 100f;
            client.getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.0f, volume));
        } catch (Exception | NoSuchMethodError | NoClassDefFoundError ignored) {
            // A missing sound must not cost the title, which is drawn separately.
        }
    }

    /**
     * Works out which mine the player is in. Throttled to twice a second: this is string
     * scanning, not something that belongs in a frame callback. MineDetector decides which
     * source wins; this only gathers them.
     *
     * Runs even before the price data has loaded, because the held item and the shop can still
     * name the mine, and a name with no prices is better than "unknown".
     */
    /** How long after the last unknown block the "not one of the known mines" rule holds. */
    private static final long UNKNOWN_BLOCK_MS = 15_000L;

    /**
     * The mine of the tool in hand right now, if it is a MineRefine pickaxe, axe or shovel. A
     * sword or a chestplate says nothing about where the player is, and the remembered heldGear
     * keeps the last gear ever held, which is no evidence at all. Nor is a maxed tool: it is kept
     * from a mine already finished (an axe for that world's wood), and taken for the mine, every
     * bar went back to it instead of the gear being upgraded.
     */
    private Optional<String> toolInHand(Minecraft client) {
        try {
            if (client == null || client.player == null) {
                return Optional.empty();
            }
            return ShopItemParser.parseTitle(client.player.getMainHandItem().getHoverName().getString())
                    .filter(g -> switch (g.gear()) {
                        case "pickaxe", "axe", "shovel" -> true;
                        default -> false;
                    })
                    .filter(g -> !ProgressPlanner.maxed(g, catalogSource.catalog(), prices))
                    .map(ShopItemParser.GearRef::mine);
        } catch (Exception | NoSuchMethodError | NoClassDefFoundError ignored) {
            return Optional.empty();
        }
    }

    private void refreshCurrentMine(Minecraft client, long now) {
        if (now - lastMineCheck < 500L) {
            return;
        }
        lastMineCheck = now;

        // Mining a block nobody has placed rules out every mine whose block is known.
        boolean miningUnknown = lastUnknownBlockAt > 0L && now - lastUnknownBlockAt <= UNKNOWN_BLOCK_MS;
        java.util.Set<String> ruledOut = miningUnknown
                ? new java.util.HashSet<>(miningBlocks.learned().values()) : new java.util.HashSet<>();
        // A tool or a shop from another world says nothing about this one: an old pickaxe in hand
        // in the Sift showed its mine, from a world the player had left.
        var areaCatalog = catalogSource.catalog();
        Optional<MineSpots.Spot> here = playerSpot();
        java.util.function.Predicate<String> notHere =
                m -> here.map(h -> mineSpots.outOfArea(m, h, areaCatalog)).orElse(false);
        // Nor, while an unknown block is mined, a mine whose balance is already above the total
        // on screen: that total is the mined mine's balance. Starting a new mine, the last shop
        // read was Siftite's with billions, and the panel said Siftite.
        long total = lastActionBarReading.map(ActionBarReader.Reading::amount).orElse(-1L);
        java.util.function.Predicate<String> richer = m -> miningUnknown && total >= 0L
                && balances.get(areaCatalog.serverName(m))
                        .map(b -> b.amount() - b.amount() / 100L > total).orElse(false);
        // Nor a tool or shop of a mine known to be elsewhere in this area: in the Sift the best
        // pickaxe is the last mine's, and mining Jade with a Blub one showed Blub, Ichor with a
        // Jade one Jade. A shop is the fresher answer when it was opened after mining, so only
        // while an unknown block is mined.
        java.util.function.Predicate<String> farAway = m -> here.map(h -> mineSpots.awayFrom(m, h, areaCatalog)).orElse(false);
        Optional<String> tool = toolInHand(client);
        tool.filter(notHere.or(richer).or(farAway)).ifPresent(ruledOut::add);
        lastShopMine.filter(notHere.or(richer).or(m -> miningUnknown && farAway.test(m))).ifPresent(ruledOut::add);

        MineDetector.Detection found = MineDetector.detect(
                areaCatalog,
                MineDetector.stillMining(lastMinedMine, lastActionBarAt, lastShopAt),
                tool,
                lastShopMine,
                ruledOut);
        if (found.found()) {
            currentMine = found.mine();
            currentMineSource = found.source();
        } else if (miningUnknown || currentMine.map(m -> notHere.test(m.name())).orElse(false)
                || (now - lastActionBarAt <= SAME_BLOCK_MS && currentMine.map(m -> farAway.test(m.name())).orElse(false))) {
            // Better to say "unknown" than to keep showing a mine the player has provably left.
            currentMine = Optional.empty();
            currentMineSource = MineDetector.Source.NONE;
        }
        // Otherwise no match keeps the previous mine rather than flickering on one bad frame.

        var catalog = catalogSource.catalog();
        mineCosts = currentMine.map(m -> MineCosts.of(catalog.serverName(m.name()), Optional.of(m),
                prices, config.showArmorPieces));
        currentWorld = BossWorlds.currentWorld(currentMine, currentMineTag());
        learnMineWorld();
    }

    /**
     * A mine the data does not list gets its dimension from the world tag on what it drops, so the
     * job calculator can group it ("SIFTBOUND" is the Sift). Saved only when it changes.
     */
    private void learnMineWorld() {
        // A mine of a known area keeps it (JobWorlds.of), so nothing is learned for it.
        currentMine.filter(m -> m.world().isBlank() && !m.name().isBlank()
                && !minerefinehud.job.JobWorlds.known(catalogSource.catalog().serverName(m.name()), null)).ifPresent(m -> {
            currentMineTag().flatMap(minerefinehud.job.JobWorlds::fromTag).ifPresent(world -> {
                String key = catalogSource.catalog().serverName(m.name()).trim().toLowerCase(java.util.Locale.ROOT);
                if (!world.equals(config.mineWorlds.get(key))) {
                    config.mineWorlds.put(key, world);
                    config.save(configFile);
                }
            });
        });
    }

    /**
     * The world tag of the current mine's own resource, by its name or the server's spelling of
     * it. A tag from another mine's resource may be from the last area: it would teach a Sphinx
     * Valley mine, or a boss heard there, the Sift. Nor is it used far from where that mine
     * is: warped away before mining anything, the player is not there any more.
     */
    private Optional<String> currentMineTag() {
        return currentMine.filter(m -> !playerSpot().map(h -> mineSpots.elsewhere(m.name(), h)
                        || mineSpots.elsewhere(catalogSource.catalog().serverName(m.name()), h)).orElse(false))
                .flatMap(m -> resourcePickups.lastWorldTagOf(m.name())
                        .or(() -> resourcePickups.lastWorldTagOf(catalogSource.catalog().serverName(m.name()))));
    }

    // ------------------------------------------------------------- action bar

    /**
     * Every action bar line, from the mixin. Reads the resource total out of the mining line so
     * the progress bar moves while mining instead of only when a shop is opened, and re-plans
     * straight away rather than waiting for the next half-second check, because this is the
     * moment the number actually changed. The line is also kept as mine-detection text, in case
     * the server ever names the mine there.
     */
    private void onActionBar(String text) {
        if (text == null || text.isBlank()) {
            return;
        }

        if (!text.equals(recentActionBars.peekLast())) {
            recentActionBars.addLast(text);
            while (recentActionBars.size() > 5) {
                recentActionBars.removeFirst();
            }
        }
        // Chopping logs in the Christmas area is not mining a mine: its log icons were filed under
        // whatever item came in at the time ("harmonizer gem-ulet") and showed on the Mining panel.
        if (!ServerCheck.active(config)) {
            return;
        }
        if (christmas != null && christmas.inArea()) {
            // And the mine last mined is not where the player is now, so it is not kept on the panel.
            lastMinedMine = Optional.empty();
            lastPickup = Optional.empty();
            lastActionBarReading = Optional.empty();
            lastActionBarCurrency = Optional.empty();
            lastMineCheck = 0L;
            return;
        }

        extras.onTokens(text, System.currentTimeMillis());

        Optional<ActionBarReader.Reading> reading = ActionBarReader.read(text);
        if (reading.isEmpty()) {
            return;
        }

        var catalog = catalogSource.catalog();
        long now = System.currentTimeMillis();
        ActionBarReader.Reading r = reading.get();

        if (miningBlocks.onMining(r.sprite(), r.amount(), now)) {
            saveLearnedBlocks();
        }
        lastActionBarAt = now;
        // Only an icon nothing names yet; one named by its block (diorite) is the pickup
        // check's to share, or Diorite's own blocks would be filed under this resource.
        // Beside a Sphinx shop only a pickup of that mine's resource: one from the mine before says
        // nothing about this block.
        Optional<String> shopHere = MineDetector.atShop(config.sphinxShops, mineSpots.export(), playerSpot());
        if (lastPickup.isPresent() && now - lastPickupAt <= SAME_BLOCK_MS
                && shopHere.map(m -> catalog.serverName(m).equalsIgnoreCase(catalog.serverName(lastPickup.get()))).orElse(true)
                && miningBlocks.lookup(r.sprite(), catalog).isEmpty()
                && miningBlocks.teach(r.sprite(), lastPickup.get())) {
            saveLearnedBlocks();
        }

        Optional<MineSpots.Spot> here = playerSpot();
        // A mine the price data puts in another world is not the one being mined, whatever the
        // icon says. New areas reuse the icons of older mines' blocks: every block in the Sift
        // but Shale's was read as a mine from some other world.
        java.util.function.Predicate<String> notHere =
                m -> here.map(h -> mineSpots.outOfArea(m, h, catalog)).orElse(false);
        // A block no mine here has, mined just after reading the shop of a mine not started yet,
        // is that mine's: its balance of 0 matches no total, so nothing else could tell.
        // Beside a Sphinx Valley shop just opened, the player is at that mine; see fileAtShop.
        Optional<String> atShop = MineDetector.atShop(config.sphinxShops, mineSpots.export(), here);
        // Nor, beside a Sphinx shop, another new mine's: the block is the shop's mine's.
        Optional<String> startedNow = miningBlocks.inferFromNewShop(r.sprite(), now, catalog,
                notHere.or(m -> atShop.isPresent() && !catalog.serverName(m).equalsIgnoreCase(catalog.serverName(atShop.get()))));
        if (startedNow.isPresent()) {
            saveLearnedBlocks();
        }
        // A guess from a close balance, for a mine known to be elsewhere in this area, is wrong:
        // a user mining Rosewood saw "sulfur", a guess left on one of Rosewood's blocks.
        Optional<MiningBlocks.Match> blockMine = miningBlocks.lookup(r.sprite(), catalog)
                .filter(m -> !notHere.test(m.mine()))
                .filter(m -> !(MiningBlocks.isGuess(m.mine()) && here.map(h -> mineSpots.awayFrom(m.mine(), h, catalog)).orElse(false)));
        // A block filed as a neighbour's, or nothing yet, is this mine's too, from now on and after
        // a relog: in Tomb, Hieroglyph's block showed Hieroglyph and Tomb's totals were written
        // over Hieroglyph's balance.
        if (atShop.isPresent() && miningBlocks.fileAtShop(r.sprite(), atShop.get(), catalog)) {
            saveLearnedBlocks();
            blockMine = miningBlocks.lookup(r.sprite(), catalog).filter(m -> !notHere.test(m.mine()));
        }
        List<String> sharedHere = miningBlocks.shared().getOrDefault(r.sprite(), List.of()).stream()
                .filter(m -> !notHere.test(m))
                .toList();
        // An icon whose every mine is in another world is, here, a block nobody has placed yet:
        // the panel falls back to the tool in hand, and a pickup teaches the mine.
        boolean shared = !sharedHere.isEmpty();
        // For a shared icon: decided by a balance or by where the player is, so safe to file under.
        Optional<String> sharedDecided = Optional.empty();
        if (shared) {
            // Two mines show this icon. First where the player stands, then whose balance this
            // total continues. Neither needs a shop: spots come from mining, balances from mining
            // and are kept across logins.
            sharedDecided = atShop.filter(m -> sharedHere.stream().anyMatch(o -> o.equalsIgnoreCase(m)))
                    .or(() -> startedNow)
                    .or(() -> here.flatMap(h -> mineSpots.nearest(sharedHere, h, catalog)));
            if (sharedDecided.isEmpty()) {
                Map<String, Long> known = new java.util.HashMap<>();
                balances.all().forEach((c, seen) -> known.put(c, seen.amount()));
                sharedDecided = miningBlocks.sharedByBalance(r.sprite(), r.amount(), known, catalog, notHere);
            }
            // Then the mine of the block before, if the player is still where that mine is: the
            // Sift's Rosewood and Ichor both have cherry logs, and with the tool asked first the
            // panel went Rosewood, Ichor, Rosewood every other block. After a warp the block
            // before is another area's, and the tool in hand hints, unless its mine is elsewhere.
            Optional<String> previousHere = lastMinedMine.filter(m -> here.map(h -> mineSpots.near(m, h, catalog)).orElse(false));
            Optional<String> toolHere = toolInHand(Minecraft.getInstance())
                    .filter(m -> here.map(h -> !mineSpots.awayFrom(m, h, catalog)).orElse(true));
            blockMine = sharedDecided
                    .or(() -> miningBlocks.sharedByHint(r.sprite(), previousHere, toolHere, catalog, notHere))
                    .or(() -> miningBlocks.sharedByHint(r.sprite(), Optional.empty(), lastMinedMine, catalog,
                            notHere.or(m -> here.map(h -> mineSpots.awayFrom(m, h, catalog)).orElse(false))))
                    .map(m -> new MiningBlocks.Match(m, MiningBlocks.How.SHARED));
        } else if (blockMine.isEmpty()) {
            // Mined resources are a balance here, not items, so pickups rarely teach a block.
            // A balance already known, from mining or saved from the last session, usually can.
            Map<String, Long> known = new java.util.HashMap<>();
            balances.all().forEach((c, seen) -> known.put(c, seen.amount()));
            if (miningBlocks.inferFromBalances(r.sprite(), r.amount(), known,
                    m -> notHere.test(m) || here.map(h -> mineSpots.awayFrom(m, h, catalog)).orElse(false))) {
                saveLearnedBlocks();
                blockMine = miningBlocks.lookup(r.sprite(), catalog).filter(m -> !notHere.test(m.mine()));
            }
        }
        boolean pickupNow = lastPickup.isPresent() && now - lastPickupAt <= SAME_BLOCK_MS;
        // The resource last picked up names the mine, over anything the icon says, for as long as
        // the same block is being mined in the same place. "Very Compressed Rust" is Rust.
        Optional<String> pickupHere = pickupStillApplies(r.sprite(), now, catalog, notHere) ? lastPickup : Optional.empty();
        // Beside a Sphinx shop, a resource picked up at the mine before says nothing about this one.
        if (atShop.isPresent() && pickupHere.isPresent()
                && !catalog.serverName(pickupHere.get()).equalsIgnoreCase(catalog.serverName(atShop.get()))) {
            pickupHere = Optional.empty();
        }
        Optional<String> mined = MineDetector.minedMine(blockMine.map(MiningBlocks.Match::mine), pickupHere);
        // A shared icon is not unknown: it just cannot say which of its mines this is, so the
        // mine last named by a pickup stays rather than being dropped for the tool in hand.
        lastUnknownBlockAt = mined.isEmpty() && !shared ? now : 0L;
        // Kept over a shared block only while the player is still there: walked from Jade to
        // Ichor, every block both share kept Jade.
        Optional<String> stillThere = lastMinedMine.filter(m -> !here.map(h -> mineSpots.awayFrom(m, h, catalog)).orElse(false));
        lastMinedMine = MineDetector.afterMining(stillThere, mined, pickupNow || shared);
        lastMineCheck = 0L;   // re-detect now: what is being mined just changed or was confirmed

        // A shared icon decided only by a hint shows a mine but files nothing: guessed wrong, the
        // other mine's balance would take this total and the balance check would follow it.
        Optional<String> currency = pickupHere.isPresent() ? pickupHere
                : shared ? sharedDecided
                : ActionBarReader.currencyFor(mined, pickupNow && (atShop.isEmpty() || pickupHere.isPresent())
                        ? lastPickup : Optional.empty());

        // Every block a mine is recognised by for certain says where that mine is. A guess from a
        // close balance is not certain: placed here, it would beat the real mine here from then on.
        Optional<String> certain = (shared ? currency : mined).filter(m -> !MiningBlocks.isGuess(m));
        // Never recorded out of its area, or a mistaken spot would put a mine where it is not,
        // except a pickup of a mine the price data has no world for: the resource names the mine,
        // and its own spot is all there is to place it by.
        boolean pickupPlaces = pickupHere.isPresent() && certain.equals(pickupHere)
                && catalog.exactly(certain.get()).isEmpty();
        if (certain.isPresent() && here.map(h -> pickupPlaces ? mineSpots.record(certain.get(), h)
                : mineSpots.record(certain.get(), h, catalog)).orElse(false)) {
            config.mineSpots = new java.util.LinkedHashMap<>(mineSpots.export());
            config.save(configFile);
        }

        extras.onXp(text, r.amount(), now);
        lastActionBarReading = reading;
        lastActionBarCurrency = currency;
        // The total is only used for mining per hour. Balances are counted from the inventory,
        // exactly and for every resource at once; filed from here, a total taken for the wrong
        // mine's showed on that mine's bar.
        currency.ifPresent(c -> extras.onBalance(c, r.amount(), now));
    }

    /** Further than this from where the last resource was picked up, and it may be another mine. */
    private static final double PICKUP_RANGE = 48.0;
    /**
     * The same, for another block than the one the pickup came with: mines sit a few dozen blocks
     * apart, so a new block a little way off may be the next mine's.
     */
    private static final double PICKUP_RANGE_OTHER_BLOCK = 24.0;

    /**
     * Whether the last resource picked up still names the mine for this block: the player still
     * near where that was, mining the same block icon or another one that is not certainly some
     * other mine's. Mining hands out a compressed resource only every so many blocks, so the name
     * has to carry over the blocks in between.
     *
     * Any block, not only the pickup's: the Sift's mines have several blocks each and share some
     * (Rosewood and Ichor both have cherry logs), so with only the pickup's own block carried,
     * every other block went back to its icon and the panel jumped between mines. A block known
     * for certain as only another mine's ends it, as does walking off, so a warp from Rust to
     * Woodland Copper (the same icon) does not carry Rust over. Without a known position, only the
     * pickup's own block for the few seconds around it.
     */
    private boolean pickupStillApplies(String sprite, long now, minerefinehud.mine.MineCatalog catalog,
                                       java.util.function.Predicate<String> notHere) {
        if (lastPickup.isEmpty()) {
            return false;
        }
        boolean sameBlock = lastPickupSprite.equals(Optional.of(sprite));
        Optional<MineSpots.Spot> here = playerSpot();
        if (here.isEmpty() || lastPickupSpot.isEmpty()) {
            return sameBlock && now - lastPickupAt <= SAME_BLOCK_MS;
        }
        double moved = lastPickupSpot.get().distanceTo(here.get());
        if (sameBlock) {
            return moved <= PICKUP_RANGE;
        }
        return moved <= PICKUP_RANGE_OTHER_BLOCK
                && !MineDetector.anotherMinesBlock(miningBlocks.lookup(sprite, catalog), lastPickup.get(), catalog, notHere);
    }

    /** The player's dimension and position, or empty when not in a world. */
    private static Optional<MineSpots.Spot> playerSpot() {
        try {
            Minecraft client = Minecraft.getInstance();
            if (client == null || client.player == null || client.level == null) {
                return Optional.empty();
            }
            return Optional.of(new MineSpots.Spot(client.level.dimension().identifier().toString(),
                    client.player.getX(), client.player.getZ()));
        } catch (Exception | NoSuchMethodError | NoClassDefFoundError e) {
            return Optional.empty();
        }
    }

    private void saveBalances() {
        java.util.Map<String, Long> out = new java.util.LinkedHashMap<>();
        balances.all().forEach((currency, reading) -> out.put(currency, reading.amount()));
        config.savedBalances = out;
        config.save(configFile);
    }

    private void saveLearnedBlocks() {
        config.minedBlocks = new java.util.LinkedHashMap<>(miningBlocks.learned());
        config.sharedIcons = new java.util.LinkedHashMap<>(miningBlocks.shared());
        config.save(configFile);
    }

    // --------------------------------------------------------------- progress

    /**
     * Re-plans the progress bar twice a second from the inventory. Nothing is remembered between
     * runs, which is what makes buying a tier, maxing a piece and moving mine all just work.
     */
    private void registerProgressTracking() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client == null || client.player == null || !ServerCheck.active(config)) {
                return;
            }
            long now = System.currentTimeMillis();
            var screenNow = Compat.screen(client);
            if (screenNow instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) {
                lastContainerAt = now;
                // The player's own inventory is no shop: pressing E in a hub is not a purchase.
                if (!(screenNow instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)
                        && !(screenNow instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen)) {
                    lastShopMenuAt = now;
                }
            }
            // Twice as often as the plan: a drop is only taken once a second scan shows it too
            // (see InventoryResources.observe), so a purchase shows within half a second.
            List<ResourcePickups.Item> items = null;
            if (now - lastCarriedScan >= 250L) {
                lastCarriedScan = now;
                var catalog = catalogSource.catalog();
                items = inventoryItems(client);
                List<List<String>> resources = resourceCurrencies(catalog);
                // No resource at all is only believed just after a menu on this server, a shop
                // where the last of it was spent; see InventoryResources.observe.
                boolean shopJustOpen = lastShopMenuAt > 0L && now - lastShopMenuAt <= 5_000L;
                Optional<java.util.Map<String, Long>> settledNow = carriedResources.observe(
                        withOffhandAndCursor(client, items), catalog, resourceNames(catalog), shopJustOpen);
                if (settledNow.isPresent()
                        // Also when only the catalog changed: a mine added to it reads 0 from then on.
                        || (resources != resourceCurrenciesApplied && carriedResources.hasSettled()
                                && !carriedResources.settled().isEmpty())) {
                    balances.setCarried(settledNow.orElse(carriedResources.settled()), resources, now);
                    resourceCurrenciesApplied = resources;
                    lastProgressCheck = 0L;
                }
            }
            if (now - lastProgressCheck < 500L) {
                return;
            }
            lastProgressCheck = now;
            if (items == null) {
                items = inventoryItems(client);
            }
            fragmentCounts.observe(items).forEach((currency, count) -> balances.update(currency, count, now));
            scanPickups(items, now);
            progressViews = planAllProgress();
        });
    }

    /**
     * Checks which resource item just went up in the inventory. That names the mine being mined
     * directly, and if the action bar showed a block at the same moment, that block is taught to
     * MiningBlocks so the mine is known from the block alone next time, even with a full inventory.
     */
    private void scanPickups(List<ResourcePickups.Item> items, long now) {
        var catalog = catalogSource.catalog();
        Optional<String> gained = resourcePickups.observe(items, catalog);
        // Still observed above, so the inventory baseline stays current, but a gain while not
        // mining (compressing, a backpack, a sale) says nothing about where the player is.
        if (gained.isEmpty() || !ResourcePickups.namesTheMine(now, lastActionBarAt, SAME_BLOCK_MS)
                || ResourcePickups.fromMenu(now, lastContainerAt)
                || (christmas != null && christmas.inArea())) {
            return;
        }
        String resource = gained.get();
        lastPickup = gained;
        lastPickupAt = now;
        lastPickupSprite = lastActionBarReading.map(ActionBarReader.Reading::sprite);
        lastPickupSpot = playerSpot();
        lastMinedMine = gained;
        lastMineCheck = 0L;

        if (lastActionBarReading.isEmpty()) {
            return;
        }
        ActionBarReader.Reading r = lastActionBarReading.get();
        Optional<MineSpots.Spot> here = playerSpot();
        if (miningBlocks.onPickup(r.sprite(), resource, catalog, now,
                m -> here.map(h -> mineSpots.outOfArea(m, h, catalog)).orElse(false))) {
            saveLearnedBlocks();
        }
        // The total on screen is this resource's, whatever the icon said.
        lastActionBarCurrency = gained;
    }


    /**
     * A mining mob dropped this mine's resource, so the player is at that mine: the same as a
     * pickup, without a block icon (the mob was not a block) and without touching a balance (the
     * total on screen may be from before the fight). In the Sift, where Ichor's blocks are all
     * Jade's or Rosewood's too, it is what names the mine.
     */
    private void onMobDrop(String resource) {
        long now = System.currentTimeMillis();
        Optional<MineSpots.Spot> here = playerSpot();
        var catalog = catalogSource.catalog();
        if (here.map(h -> mineSpots.outOfArea(resource, h, catalog)).orElse(false)) {
            return;
        }
        lastPickup = Optional.of(resource);
        lastPickupAt = now;
        lastPickupSprite = Optional.empty();
        lastPickupSpot = here;
        lastMinedMine = lastPickup;
        lastMineCheck = 0L;
        if (here.map(h -> mineSpots.record(resource, h, catalog)).orElse(false)) {
            config.mineSpots = new java.util.LinkedHashMap<>(mineSpots.export());
            config.save(configFile);
        }
    }

    /**
     * Every mine's resource by the names a balance may be asked for: the catalog's and the
     * server's spelling, and the Sift's and Sphinx Valley's, which the catalog does not list.
     * Each has 0 when none is carried. Kept until the catalog changes.
     */
    private List<List<String>> resourceCurrencies(minerefinehud.mine.MineCatalog catalog) {
        if (catalog != resourceCurrenciesFor) {
            List<List<String>> groups = new java.util.ArrayList<>();
            java.util.Set<String> names = new java.util.HashSet<>();
            for (Mine m : catalog.mines()) {
                groups.add(List.of(m.name(), catalog.serverName(m.name())));
            }
            minerefinehud.job.JobWorlds.AREAS.values().forEach(groups::addAll);
            groups.forEach(g -> g.forEach(n -> names.add(n.toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", " ").trim())));
            resourceCurrenciesFor = catalog;
            resourceCurrenciesCache = List.copyOf(groups);
            resourceNamesCache = java.util.Set.copyOf(names);
        }
        return resourceCurrenciesCache;
    }

    /** The same names in one set, lower case, for telling a plain resource item from anything else. */
    private java.util.Set<String> resourceNames(minerefinehud.mine.MineCatalog catalog) {
        resourceCurrencies(catalog);
        return resourceNamesCache;
    }

    /** For the game test, on the client thread: the balance a bar paid in this currency shows. */
    public static java.util.OptionalLong balanceForTest(String currency) {
        MinerefineHudClient mod = testInstance;
        if (mod == null) {
            return java.util.OptionalLong.empty();
        }
        return mod.balances.get(currency).map(r -> java.util.OptionalLong.of(r.amount()))
                .orElse(java.util.OptionalLong.empty());
    }

    private static volatile MinerefineHudClient testInstance;

    private minerefinehud.mine.MineCatalog resourceCurrenciesFor;
    private List<List<String>> resourceCurrenciesCache = List.of();
    private java.util.Set<String> resourceNamesCache = java.util.Set.of();
    /** The resource names the balances were last told about, to tell them again when they change. */
    private List<List<String>> resourceCurrenciesApplied;

    /**
     * What the resource count covers: the inventory and hotbar, the off hand, and a stack held on
     * the cursor while a menu is open, so moving a stack does not empty a bar for a moment.
     */
    private static List<ResourcePickups.Item> withOffhandAndCursor(Minecraft client, List<ResourcePickups.Item> inventory) {
        List<ResourcePickups.Item> out = new java.util.ArrayList<>(inventory);
        try {
            if (client != null && client.player != null) {
                addItem(out, client.player.getOffhandItem());
                if (client.player.containerMenu != null) {
                    addItem(out, client.player.containerMenu.getCarried());
                }
            }
        } catch (Exception | NoSuchMethodError | NoClassDefFoundError ignored) {
            // A mapping mismatch should cost the off hand, not the client.
        }
        return out;
    }

    private static void addItem(List<ResourcePickups.Item> out, ItemStack stack) {
        if (stack != null && !stack.isEmpty()) {
            out.add(new ResourcePickups.Item(stack.getHoverName().getString(), ShopScanner.lore(stack), stack.getCount()));
        }
    }

    private static List<ResourcePickups.Item> inventoryItems(Minecraft client) {
        List<ResourcePickups.Item> out = new java.util.ArrayList<>();
        try {
            if (client == null || client.player == null) {
                return out;
            }
            for (ItemStack stack : client.player.getInventory().getNonEquipmentItems()) {
                if (stack != null && !stack.isEmpty()) {
                    out.add(new ResourcePickups.Item(stack.getHoverName().getString(),
                            ShopScanner.lore(stack), stack.getCount()));
                }
            }
        } catch (Exception | NoSuchMethodError | NoClassDefFoundError ignored) {
            // A mapping mismatch should cost pickup detection, not the client.
        }
        return out;
    }

    /** One view per configured bar, each already multiplied by its quantity. */
    private List<ProgressPlanner.ProgressView> planAllProgress() {
        List<ProgressPlanner.ProgressView> out = new java.util.ArrayList<>();
        for (ModConfig.Bar bar : config.progressBars) {
            // A Total bar ignores any amount left over from when it tracked a single piece.
            bar.choice().ifPresent(slot -> out.add(planProgress(slot, bar.boss, bar.minusOwned)
                    .withQuantity(slot.isTotal() ? 1 : bar.quantity)));
        }
        return out;
    }

    private ProgressPlanner.ProgressView planProgress(ProgressSlot slot, boolean boss, boolean totalMinusOwned) {
        ProgressPlanner.Goal goal = config.progressToMax ? ProgressPlanner.Goal.TO_MAX : ProgressPlanner.Goal.NEXT_TIER;
        List<ShopItemParser.GearRef> owned = ownedGear(Minecraft.getInstance());
        if (boss && !slot.isTotal()) {
            return ProgressPlanner.planBoss(slot, owned, catalogSource.catalog(), links, currentMine, prices,
                    balances, goal);
        }
        return ProgressPlanner.plan(slot, owned, catalogSource.catalog(), links, currentMine, prices, balances,
                goal, totalMinusOwned, config.pickaxeSwapsAtToolMines);
    }

    /**
     * Every MineRefine item the player has on them: main inventory and hotbar, the four armour
     * slots and the off hand. Armour is read from the equipment slots because since 1.21.5 it is
     * no longer part of the inventory's main list.
     */
    private static List<ShopItemParser.GearRef> ownedGear(Minecraft client) {
        List<ShopItemParser.GearRef> out = new java.util.ArrayList<>();
        try {
            if (client == null || client.player == null) {
                return out;
            }
            var inventory = client.player.getInventory();
            List<ItemStack> stacks = new java.util.ArrayList<>(inventory.getNonEquipmentItems());
            for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                    EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND)) {
                stacks.add(client.player.getItemBySlot(slot));
            }
            for (ItemStack stack : stacks) {
                if (stack != null && !stack.isEmpty()) {
                    ShopItemParser.parseTitle(stack.getHoverName().getString()).ifPresent(out::add);
                }
            }
        } catch (Exception | NoSuchMethodError | NoClassDefFoundError ignored) {
            // A mapping mismatch should cost the progress bar, not the client.
        }
        return out;
    }

    // ------------------------------------------------------------------ debug

    /**
     * /mrhud debug prints everything mine detection can see.
     *
     * Detection depends on what this particular server puts in its sidebar, which cannot be
     * known from here. When it says "unknown", this output is what is needed to fix it. Named
     * mrhud rather than minerefine because a client command shadows a server command of the
     * same name.
     */
    private void registerDebugCommand() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("mrhud")
                        .then(ClientCommands.literal("debug").executes(ctx -> {
                            for (String line : debugReport(Minecraft.getInstance())) {
                                ctx.getSource().sendFeedback(Component.literal(line));
                            }
                            return 1;
                        }))
                        .then(ClientCommands.literal("config").executes(ctx -> {
                            openSettingsNextTick = true;
                            return 1;
                        }))
                        .then(ClientCommands.literal("turret").executes(ctx -> {
                            openTurretNextTick = true;
                            return 1;
                        }))
                        .then(ClientCommands.literal("forget").executes(ctx -> {
                            ctx.getSource().sendFeedback(Component.literal(forgetCurrentBlock()));
                            return 1;
                        }))));
    }

    /**
     * /mrhud forget: drops what the icon being mined right now was learned as, so a wrong
     * mapping can be cleared on the spot. It is relearned from the next shop visit or from a
     * balance already known, usually within a block or two.
     */
    private String forgetCurrentBlock() {
        if (lastActionBarReading.isEmpty()) {
            return "[MineRefine] Mine a block first, then run this again.";
        }
        String sprite = lastActionBarReading.get().sprite();
        String was = miningBlocks.isShared(sprite) ? "shared by several mines" : miningBlocks.learned().get(sprite);
        if (!miningBlocks.forget(sprite)) {
            return "[MineRefine] " + sprite + " was not learned yet, nothing to forget.";
        }
        saveLearnedBlocks();
        lastMinedMine = Optional.empty();
        lastMineCheck = 0L;
        return "[MineRefine] Forgot " + sprite + " (was " + was + "). Keep mining; it is relearned "
                + "from this mine's balance, or open its shop once.";
    }

    /**
     * Shows characters chat would draw as nothing, as <U+XXXX>. The server spaces its action bar
     * with such characters, and an invisible one between a number and its sprite is exactly the
     * kind of thing that breaks parsing while the screenshot looks perfect.
     */
    private static String revealHidden(String s) {
        StringBuilder out = new StringBuilder();
        s.codePoints().forEach(cp -> {
            int type = Character.getType(cp);
            boolean hidden = type == Character.FORMAT || type == Character.PRIVATE_USE
                    || type == Character.CONTROL || type == Character.UNASSIGNED
                    || (type == Character.SPACE_SEPARATOR && cp != ' ');
            if (hidden) {
                out.append(String.format("<U+%04X>", cp));
            } else {
                out.appendCodePoint(cp);
            }
        });
        return out.toString();
    }

    private List<String> debugReport(Minecraft client) {
        List<String> out = new java.util.ArrayList<>();
        out.add("[MineRefine] debug");

        int known = catalogSource.catalog().mines().size();
        out.add(" price data: " + (known > 0 ? known + " mines, " + catalogSource.source()
                : "not loaded") + catalogSource.lastError().map(e -> " (" + e + ")").orElse(""));
        out.add(" shop prices: " + prices.observedCount() + " tiers seen, "
                + links.size() + " mine links learned");

        out.add(" detected: " + currentMine.map(m -> m.name() + " via " + currentMineSource)
                .orElse("nothing yet"));

        out.add(" server: " + (ServerCheck.onMineRefine() ? "MineRefine, named since joining"
                : "not named MineRefine since joining")
                + (config.onlyOnMineRefine ? (ServerCheck.onMineRefine() ? "" : ", so the mod is off")
                : " (set to work on every server)"));

        List<String> sidebar = SidebarReader.sidebarLines(client);
        out.addAll(christmas.debugLines());
        out.add(" sidebar: " + (sidebar.isEmpty() ? "empty or unreadable" : sidebar.size() + " lines"));
        for (String line : sidebar) {
            out.add("   | " + line);
        }

        out.add(" action bar, last " + recentActionBars.size() + ":");
        if (recentActionBars.isEmpty()) {
            out.add("   | nothing seen yet");
        }
        for (String line : recentActionBars) {
            out.add("   | " + revealHidden(line));
        }
        out.add(" action bar total: " + lastActionBarReading
                .map(r -> minerefinehud.hud.Formatting.blocks(r.amount())
                        + " of " + lastActionBarCurrency.orElse("unknown resource"))
                .orElse("none read yet, mine a few blocks"));
        java.util.Map<String, Long> carriedNow = carriedResources.settled();
        out.add(" carried, the bars' balances: " + (carriedNow.isEmpty() ? "none counted yet"
                : carriedNow.entrySet().stream()
                        .map(e -> e.getKey() + " " + String.format(java.util.Locale.ROOT, "%,d", e.getValue()))
                        .collect(java.util.stream.Collectors.joining(", "))));
        out.add(" mining: " + lastActionBarReading.map(r -> r.sprite() + " -> "
                + miningBlocks.lookup(r.sprite(), catalogSource.catalog())
                        .map(m -> m.mine() + (m.how() != MiningBlocks.How.LEARNED ? " (by name)"
                                : MiningBlocks.isGuess(m.mine()) ? " (guessed from a balance)" : " (learned)")
                                + (playerSpot().map(h -> mineSpots.outOfArea(m.mine(), h, catalogSource.catalog()))
                                        .orElse(false) ? ", but that mine is in another world: not this one" : ""))
                        .orElse(miningBlocks.isShared(r.sprite())
                                ? "shared by " + miningBlocks.shared().get(r.sprite()) + ", now "
                                        + lastActionBarCurrency.orElse("undecided, mine another block here first")
                                : "not known yet: open this mine's shop once while here"))
                .orElse("nothing mined yet"));
        out.add(" last pickup: " + lastPickup.map(p -> p + " ("
                + (System.currentTimeMillis() - lastPickupAt) / 1000L + "s ago, under "
                + lastPickupSprite.orElse("no icon") + ")").orElse("none yet"));
        out.add(" learned blocks: " + (miningBlocks.learned().isEmpty() ? "none"
                : miningBlocks.learned().toString()));
        out.add(" shared icons, decided by balance or where you are: " + (miningBlocks.shared().isEmpty()
                ? "none" : miningBlocks.shared().toString()));
        out.add(" mine spots known: " + mineSpots.size() + ", here: " + playerSpot()
                .map(s -> s.dimension() + " " + Math.round(s.x()) + " " + Math.round(s.z())).orElse("unknown"));

        String held = "";
        List<String> heldLore = List.of();
        if (client != null && client.player != null) {
            var stack = client.player.getMainHandItem();
            held = stack.getHoverName().getString();
            heldLore = ShopScanner.lore(stack);
        }
        out.add(" in hand: " + held + "  ->  " + ShopItemParser.parseTitle(held)
                .map(g -> g.mine() + " " + g.gear() + " tier " + g.level())
                .orElse("not recognised as MineRefine gear"));
        // The first lore lines show where the tier lives if the name does not carry it.
        for (int i = 0; i < Math.min(4, heldLore.size()); i++) {
            out.add("   lore | " + heldLore.get(i));
        }
        if (held.toLowerCase(java.util.Locale.ROOT).contains("turret")) {
            out.add(" turret in hand: " + minerefinehud.turret.TurretItem.parse(held, heldLore)
                    .map(t -> t.label() + ", " + t.merges() + " merges")
                    .orElse("not read; its lore:"));
            if (minerefinehud.turret.TurretItem.parse(held, heldLore).isEmpty()) {
                for (String line : heldLore) {
                    out.add("   lore | " + revealHidden(line));
                }
            }
        }

        out.add(" last shop: " + lastShopMine.orElse("none opened yet"));

        out.add(" balances: " + (balances.all().isEmpty() ? "none seen yet"
                : String.join(", ", balances.all().entrySet().stream()
                        .map(e -> e.getKey() + " " + minerefinehud.hud.Formatting
                                .blocks(e.getValue().amount()))
                        .toList())));
        out.add(" world: " + currentWorld.orElse("not known yet, mine a block")
                + (config.showAllBossWorlds ? " (showing every world's bosses)" : ""));
        out.add(" boss worlds learned: " + (bossWorlds.learnedCount() == 0 ? "none"
                : bossWorlds.export().toString()));
        out.addAll(reforger.debug(System.currentTimeMillis()));
        out.add(" boss index check: " + (config.bossIndexAuto ? "every " + minerefinehud.boss.Interval.format(
                bossIndex.intervalMs()) : "off") + ", index readings " + BossIndexPoller.readCount()
                + ", title " + (config.bossIndexTitle.isBlank() ? "not learned yet" : "'" + config.bossIndexTitle + "'")
                + ", watching " + (config.watchedBosses.isEmpty() ? "this dimension" : config.watchedBosses));
        out.add(" own commands: " + AutoCommands.describe(System.currentTimeMillis()));
        for (String line : extras.debugLines(System.currentTimeMillis())) {
            out.add(" " + line);
        }
        out.add(" " + salvageGuard.debugLine());
        out.add(" progress: " + (progressViews.isEmpty() ? "no bars"
                : String.join(", ", progressViews.stream().map(v -> (v.quantity() > 1 ? v.quantity() + "x " : "")
                        + v.slot().label() + " -> " + v.mine() + " " + v.gear() + " " + v.targetLevel()
                        + " " + v.state()).toList())));
        return out;
    }
}
