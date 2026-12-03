package minerefinehud;

import minerefinehud.boss.BossMessageParser;
import minerefinehud.boss.BossAlerts;
import minerefinehud.boss.BossWorlds;
import minerefinehud.boss.BossTracker;
import minerefinehud.hud.Formatting;
import minerefinehud.hud.HudModel;
import minerefinehud.mine.ArmorSplit;
import minerefinehud.mine.Mine;
import minerefinehud.mine.MineCatalog;
import minerefinehud.mine.MineDetector;
import minerefinehud.mine.MiningBlocks;
import minerefinehud.mine.MineSpots;
import minerefinehud.shop.Amounts;
import minerefinehud.mine.ResourcePickups;
import minerefinehud.turret.SalvageGuard;
import minerefinehud.turret.TurretCalculator;
import minerefinehud.turret.TurretItem;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Dependency-free test runner for the version-independent core. */
public final class CoreTests {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) throws Exception {
        parserRecognisesRealMessages();
        parserIgnoresNoise();
        trackerLearnsInterval();
        trackerDiscardsIntervalAcrossBreak();
        trackerUsesMedian();
        trackerReportsOverdue();
        trackerPersistenceRoundTrip();
        armorSplitMatchesPublishedData();
        toolKeyVaries();
        catalogPrefersLongestName();
        formattingMatchesSiteStyle();
        hudModelRenders();
        catalogUnderstandsServerSpelling();
        detectorFallsBackToItems();
        hudSplitsIntoPanels();
        resourcePickupsNameTheMine();
        turretMergesMatchTheOriginal();
        salvageGuardNeedsASecondClick();
        bossWorldsFromSheetAndBroadcasts();
        bossPanelShowsOnlyThisWorld();
        chatSpellingsFindTheSheetsBoss();
        reminderNeedsATrustedTimer();
        reminderRingsOncePerRespawn();
        bossRowsCanBeHidden();
        resourcesNameTheirWorld();
        sharedIconDecidedByWhereYouStand();
        shaleIsNotWood();
        siftMinesAreNotOtherWorlds();
        newMineFromItsShop();
        siftiteWasBlackstone();
        siftMinesHoldTogether();
        ichorIsNotJade();
        siftBlocksAreVerified();
        trillions();
        serverNameInEveryStyle();
        serverGateStaysOnUntilTheNextJoin();
        expeditionSidebarIsRecognised();
        ownCommandsKeepClear();

        System.out.println();
        System.out.println("passed: " + passed + "   failed: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    // ------------------------------------------------------------- server

    private static void serverNameInEveryStyle() {
        String[] mineRefine = {
                "MineRefine", "MINEREFINE", "minerefine",
                "ᴍɪɴᴇʀᴇғɪɴᴇ",                     // the sidebar title, Cyrillic "ғ"
                "ᴍɪɴᴇʀᴇꜰɪɴᴇ.ᴍɪɴᴇʜᴜᴛ.ɢɢ§0",          // the address line, Latin "ꜰ"
                "§6§lMINE§e§lREFINE",                // colour codes between halves
                "&6Mine&eRefine",
                "M I N E R E F I N E", "Mine Refine", "mine-refine", "⛏ MineRefine ⛏",
                "ＭＩＮＥＲＥＦＩＮＥ",                 // full width
                "𝐌𝐢𝐧𝐞𝐑𝐞𝐟𝐢𝐧𝐞",                       // mathematical bold
                "𝓜𝓲𝓷𝓮𝓡𝓮𝓯𝓲𝓷𝓮",                       // mathematical script
                "ⓜⓘⓝⓔⓡⓔⓕⓘⓝⓔ",                       // circled
                "ᴹᴵᴺᴱᴿᴱᶠᴵᴺᴱ",                       // superscript
                "MÍNÉRÉFÍNÉ",                        // accents
                "МІΝЕRЕFІΝЕ",                        // Cyrillic and Greek capitals
                "ᴍɪɴᴇʀᴇꜰıɴᴇ",                        // dotless i
                "Play at minerefine.minehut.gg!",
        };
        for (String s : mineRefine) {
            assertTrue("names MineRefine: " + s, minerefinehud.server.ServerName.isMineRefine(s));
        }
        String[] other = {"", null, "ʜʏᴘɪxᴇʟ", "Coins: 5", "Mine", "Refine", "Minehut", "MINEHUT.GG",
                "Mine Refne", "Lifesteal SMP"};
        for (String s : other) {
            assertTrue("not MineRefine: " + s, !minerefinehud.server.ServerName.isMineRefine(s));
        }
        assertEquals("address letters", "minerefineminehutgg",
                minerefinehud.server.ServerName.letters("ᴍɪɴᴇʀᴇꜰɪɴᴇ.ᴍɪɴᴇʜᴜᴛ.ɢɢ"));
        // Stacked accent marks: thousands of them take Java's normaliser seconds, and a server
        // decides what a sidebar line holds.
        String marks = "\u0301\u0323";
        assertTrue("marks between the letters are dropped", minerefinehud.server.ServerName.isMineRefine(
                "M" + marks.repeat(40) + "ine" + marks.repeat(40) + "Refine"));
        long began = System.nanoTime();
        assertTrue("a flood of marks is not MineRefine",
                !minerefinehud.server.ServerName.isMineRefine("a" + marks.repeat(200_000)));
        assertTrue("and is answered at once", System.nanoTime() - began < 1_000_000_000L);
        assertTrue("the name at the start of a long line is found",
                minerefinehud.server.ServerName.isMineRefine("MineRefine" + " ".repeat(5_000)));
        assertTrue("only the first 512 characters of a line are read",
                !minerefinehud.server.ServerName.isMineRefine(" ".repeat(600) + "MineRefine"));
        assertTrue("any line will do", minerefinehud.server.ServerName.anyMineRefine(
                List.of("Coins: 5", "ᴍɪɴᴇʀᴇғɪɴᴇ")));
        assertTrue("no line, no MineRefine", !minerefinehud.server.ServerName.anyMineRefine(List.of()));
        assertTrue("null list", !minerefinehud.server.ServerName.anyMineRefine(null));
    }

    private static void serverGateStaysOnUntilTheNextJoin() {
        minerefinehud.server.ServerGate gate = new minerefinehud.server.ServerGate();
        assertTrue("off before anything is seen", !gate.onMineRefine());
        gate.observe(false);
        assertTrue("still off without the name", !gate.onMineRefine());
        gate.observe(true);
        assertTrue("on once the name shows", gate.onMineRefine());
        for (int i = 0; i < 1_000; i++) {
            gate.observe(false);
        }
        assertTrue("a sidebar swapped out, however long, keeps it on", gate.onMineRefine());
        gate.reset();
        assertTrue("a new connection starts off", !gate.onMineRefine());
        gate.observe(false);
        assertTrue("and stays off on a server that never names MineRefine", !gate.onMineRefine());
    }

    private static void expeditionSidebarIsRecognised() {
        List<String> expedition = List.of("ᴍɪɴᴇʀᴇꜰɪɴᴇ", "§c▪ Expedition Level §f141", "§c▪ Time Elapsed: §f0s",
                "┌ STATISTICS", "| LEVEL [XVI ★508]", "| BLOCKS MINED", "minerefine.minehut.gg");
        assertTrue("the expedition sidebar is an expedition", minerefinehud.server.Expedition.named(expedition));
        assertTrue("its level row alone", minerefinehud.server.Expedition.isExpeditionRow("▪ Expedition Level 141"));
        assertTrue("its timer row alone, in small capitals",
                minerefinehud.server.Expedition.isExpeditionRow("▪ ᴛɪᴍᴇ ᴇʟᴀᴘꜱᴇᴅ: 1ᴍ 5ꜱ"));
        List<String> normal = List.of("ᴍɪɴᴇʀᴇꜰɪɴᴇ", "┌ STATISTICS", "| LEVEL [XVI ★508]", "| BLOCKS MINED",
                "| 24,210,000 (Rank #29)", "| COINS: 162.5B", "minerefine.minehut.gg");
        assertTrue("the usual sidebar is no expedition", !minerefinehud.server.Expedition.named(normal));
        assertTrue("no sidebar is no expedition", !minerefinehud.server.Expedition.named(null));
    }

    private static void ownCommandsKeepClear() {
        minerefinehud.server.CommandSpacing spacing = new minerefinehud.server.CommandSpacing();
        long quiet = minerefinehud.server.CommandSpacing.QUIET_MS;
        assertTrue("free before anything was sent", spacing.quiet(1_000L));
        spacing.sent(10_000L);
        assertTrue("held in the same tick", !spacing.quiet(10_000L));
        assertTrue("held just before the gap ends", !spacing.quiet(10_000L + quiet - 1L));
        assertTrue("free once the gap is over", spacing.quiet(10_000L + quiet));
        assertTrue("a clock set far back does not hold for ever", spacing.quiet(10_000L - quiet));
        spacing.reset();
        assertTrue("a new connection starts free", spacing.quiet(10_001L));
    }

    // ------------------------------------------------------------- parser

    private static void parserRecognisesRealMessages() {
        // Exactly as seen in game, decorative glyphs and all.
        check("slain message",
                BossMessageParser.parse("☠ Angry Archaeologist has been slain! ☠"),
                BossMessageParser.Kind.SLAIN, "Angry Archaeologist");

        check("spawn message",
                BossMessageParser.parse("Angry Archaeologist has spawned!"),
                BossMessageParser.Kind.SPAWNED, "Angry Archaeologist");

        check("spawn with banner on same line",
                BossMessageParser.parse("BOSS ALERT Angry Archaeologist has spawned!"),
                BossMessageParser.Kind.SPAWNED, "Angry Archaeologist");

        check("colour codes stripped",
                BossMessageParser.parse("§c§lBrass Colossus §rhas been slain!"),
                BossMessageParser.Kind.SLAIN, "Brass Colossus");

        check("apostrophe survives",
                BossMessageParser.parse("Guardian 'o Toole has spawned!"),
                BossMessageParser.Kind.SPAWNED, "Guardian 'o Toole");

        check("accented letters survive",
                BossMessageParser.parse("⚔ Björn Gear has been slain! ⚔"),
                BossMessageParser.Kind.SLAIN, "Björn Gear");

        check("hyphen survives",
                BossMessageParser.parse("T-Gardener has spawned!"),
                BossMessageParser.Kind.SPAWNED, "T-Gardener");

        // A pair takes "have", and the ampersand is part of the name.
        check("pair spawn",
                BossMessageParser.parse("BOSS ALERT The King & Queen have spawned!"),
                BossMessageParser.Kind.SPAWNED, "The King & Queen");

        check("pair slain",
                BossMessageParser.parse("⚔ The King & Queen have been slain! ⚔"),
                BossMessageParser.Kind.SLAIN, "The King & Queen");
    }

    private static void parserIgnoresNoise() {
        assertTrue("damage leaderboard ignored",
                BossMessageParser.parse("#1 81hp_ - 3.25B Damage").isEmpty());
        assertTrue("border line ignored",
                BossMessageParser.parse("------------------------").isEmpty());
        assertTrue("unrelated line ignored",
                BossMessageParser.parse("EXP SHOVEL >> 1.04M EXP (65.05%)").isEmpty());
        assertTrue("empty ignored", BossMessageParser.parse("").isEmpty());
        assertTrue("null ignored", BossMessageParser.parse(null).isEmpty());
        assertTrue("banner alone ignored", BossMessageParser.parse("BOSS ALERT").isEmpty());
    }

    // ------------------------------------------------------------ tracker

    private static void trackerLearnsInterval() {
        BossTracker tracker = new BossTracker();
        long t = 1_000_000L;

        tracker.onSlain("Angry Archaeologist", t);
        tracker.onSpawned("Angry Archaeologist", t + 180_000L);

        BossTracker.BossView view = tracker.view("Angry Archaeologist", t + 180_000L).orElseThrow();
        assertEquals("interval learned from one cycle", 180_000L, view.intervalMs().orElse(-1L));
        assertEquals("status alive after spawn", BossTracker.Status.ALIVE, view.status());

        // Second kill: countdown should now be predicted without any configuration.
        long killedAgain = t + 300_000L;
        tracker.onSlain("Angry Archaeologist", killedAgain);
        BossTracker.BossView after = tracker.view("Angry Archaeologist", killedAgain + 30_000L)
                .orElseThrow();
        assertEquals("eta predicted", 150_000L, after.etaMs().orElse(-1L));
    }

    private static void trackerDiscardsIntervalAcrossBreak() {
        BossTracker tracker = new BossTracker();
        long t = 1_000_000L;

        tracker.onSlain("Warden", t);
        tracker.onContinuityBreak();              // relog or world change
        tracker.onSpawned("Warden", t + 900_000L); // gap spans an absence, so is not trustworthy

        BossTracker.BossView view = tracker.view("Warden", t + 900_000L).orElseThrow();
        assertTrue("no interval learned across a break", view.intervalMs().isEmpty());
    }

    private static void trackerUsesMedian() {
        BossTracker tracker = new BossTracker();
        long t = 0L;

        // Two clean 180s cycles and one badly delayed observation.
        for (long gap : new long[] { 180_000L, 180_000L, 900_000L }) {
            tracker.onSlain("Ravager", t);
            t += gap;
            tracker.onSpawned("Ravager", t);
            t += 10_000L;
        }

        BossTracker.BossView view = tracker.view("Ravager", t).orElseThrow();
        assertEquals("median resists the outlier", 180_000L, view.intervalMs().orElse(-1L));
        assertEquals("three samples recorded", 3, view.sampleCount());
    }

    private static void trackerReportsOverdue() {
        BossTracker tracker = new BossTracker();
        long t = 1_000_000L;

        tracker.onSlain("Watcher", t);
        tracker.onSpawned("Watcher", t + 180_000L);
        tracker.onSlain("Watcher", t + 200_000L);

        BossTracker.BossView view = tracker.view("Watcher", t + 500_000L).orElseThrow();
        assertTrue("overdue once the countdown passes", view.overdue());
    }

    private static void trackerPersistenceRoundTrip() {
        BossTracker original = new BossTracker();
        original.onSlain("Endor", 1_000L);
        original.onSpawned("Endor", 181_000L);

        BossTracker restored = new BossTracker();
        restored.importAll(original.export());

        BossTracker.BossView view = restored.view("Endor", 181_000L).orElseThrow();
        assertEquals("interval survives a restart", 180_000L, view.intervalMs().orElse(-1L));
        assertEquals("one boss restored", 1, restored.size());
    }

    // -------------------------------------------------------------- mines

    private static void armorSplitMatchesPublishedData() {
        // Real published figures for the Debris mine in Ruins.
        long armor = 100_820_000_000L;
        assertEquals("helmet", 20_160_000_000L, round(ArmorSplit.helmet(armor)));
        assertEquals("chestplate", 31_370_000_000L, round(ArmorSplit.chestplate(armor)));
        assertEquals("leggings", 26_890_000_000L, round(ArmorSplit.leggings(armor)));
        assertEquals("boots", 22_400_000_000L, round(ArmorSplit.boots(armor)));

        long sum = ArmorSplit.helmet(armor) + ArmorSplit.chestplate(armor)
                + ArmorSplit.leggings(armor) + ArmorSplit.boots(armor);
        assertEquals("pieces sum to the bundle", armor, sum);
    }

    /** The published figures are given to the nearest ten million. */
    private static long round(long value) {
        return Math.round(value / 10_000_000.0) * 10_000_000L;
    }

    private static void toolKeyVaries() {
        assertEquals("pickaxe mine", Optional.of("pickaxe"), mine("Voidstone", "End", "pickaxe").toolKey());
        assertEquals("shovel mine", Optional.of("shovel"), mine("Debris", "Ruins", "shovel").toolKey());
        assertEquals("axe mine", Optional.of("axe"), mine("Rafter", "Ruins", "axe").toolKey());
    }

    private static void catalogPrefersLongestName() {
        MineCatalog catalog = new MineCatalog(List.of(
                mine("Prismarine", "Ocean", "pickaxe"),
                mine("Dark Prismarine", "Ocean", "pickaxe"),
                mine("Pale Tree", "Arctic", "axe"),
                mine("Snow", "Arctic", "shovel"),
                mine("Voidstone", "End", "pickaxe")));

        assertEquals("longest match wins", "Dark Prismarine",
                catalog.detectFrom("Mine: Dark Prismarine  |  x1.5").orElseThrow().name());

        assertEquals("found inside a sidebar", "Voidstone",
                catalog.detectFrom(List.of("MINEREFINE", "World: End", "Mine: Voidstone", "Bal: 4.2b"))
                        .orElseThrow().name());

        assertTrue("no false positive on a longer word",
                catalog.detectFrom("Snowy Tundra biome").isEmpty());

        assertTrue("nothing found in unrelated text",
                catalog.detectFrom("Welcome back to the server!").isEmpty());
    }

    private static void formattingMatchesSiteStyle() {
        assertEquals("billions", "3.25b", Formatting.blocks(3_250_000_000L));
        assertEquals("millions", "1.04m", Formatting.blocks(1_040_000L));
        assertEquals("trailing zeroes trimmed", "100.82b", Formatting.blocks(100_820_000_000L));
        assertEquals("small numbers", "12,345", Formatting.blocks(12_345L));
        assertEquals("mm:ss", "2:47", Formatting.duration(167_000L));
        assertEquals("hours", "1:03:20", Formatting.duration(3_800_000L));
        assertEquals("negative clamped", "0:00", Formatting.duration(-5_000L));
        // 200m blocks per credit is the site default.
        assertEquals("credits", "1c", Formatting.credits(200_000_000L, 200.0));
    }

    private static void hudModelRenders() {
        BossTracker tracker = new BossTracker();
        tracker.onSlain("Angry Archaeologist", 0L);
        tracker.onSpawned("Angry Archaeologist", 180_000L);
        tracker.onSlain("Angry Archaeologist", 200_000L);

        List<HudModel.Line> lines = HudModel.build(
                Optional.of(mine("Debris", "Ruins", "shovel")),
                tracker.views(260_000L),
                HudModel.Options.defaults(),
                260_000L);

        String rendered = String.join("\n", lines.stream().map(HudModel.Line::text).toList());
        assertTrue("mine name shown", rendered.contains("Debris"));
        assertTrue("shovel not pickaxe", rendered.contains("Shovel:"));
        assertTrue("no pickaxe label", !rendered.contains("Pickaxe:"));
        assertTrue("boss countdown shown", rendered.contains("Angry Archaeologist: 2:00"));
    }

    // ------------------------------------------------------- boss worlds

    private static MineCatalog bossCatalog() {
        Map<String, Long> fragments = new LinkedHashMap<>();
        fragments.put("sword", 50L);
        return new MineCatalog(List.of(
                mine("Relic", "Ruins", "pickaxe"),
                mine("Oak", "Overworld", "axe"),
                new Mine("boss-ruins-angry-archaeologist", "boss", "Ruins", "Angry Archaeologist", fragments, null),
                new Mine("boss-ocean-guardian", "boss", "Ocean", "Guardian o' Toole", fragments, null)));
    }

    private static void bossWorldsFromSheetAndBroadcasts() {
        MineCatalog catalog = bossCatalog();
        BossWorlds worlds = new BossWorlds();

        assertEquals("spreadsheet places a known boss", Optional.of("Ruins"),
                worlds.worldOf("Angry Archaeologist", catalog));
        assertEquals("chat spelling matches the sheet's", Optional.of("Ocean"),
                worlds.worldOf("Guardian 'o Toole", catalog));

        assertTrue("a sheet boss is never relearned",
                !worlds.learn("Angry Archaeologist", Optional.of("Overworld"), catalog));
        assertTrue("unknown world teaches nothing", !worlds.learn("Sky Tyrant", Optional.empty(), catalog));
        assertTrue("a new boss is learned from where it was heard",
                worlds.learn("Sky Tyrant", Optional.of("SKYBOUND"), catalog));
        assertEquals("and remembered", Optional.of("SKYBOUND"), worlds.worldOf("sky  tyrant", catalog));
        assertTrue("hearing it again in the same world is no change",
                !worlds.learn("Sky Tyrant", Optional.of("skybound"), catalog));

        BossWorlds restored = new BossWorlds();
        restored.importAll(worlds.export());
        assertEquals("survives a restart", Optional.of("SKYBOUND"), restored.worldOf("Sky Tyrant", catalog));

        assertEquals("world from the mine", Optional.of("Ruins"),
                BossWorlds.currentWorld(catalog.byName("Relic"), Optional.of("RUINBOUND")));
        assertEquals("world tag for a mine the data lacks", Optional.of("SKYBOUND"),
                BossWorlds.currentWorld(Optional.of(new Mine(null, "mine", "", "Cloud", Map.of(), null)),
                        Optional.of("SKYBOUND")));
        assertTrue("nothing mined yet, no world",
                BossWorlds.currentWorld(Optional.empty(), Optional.empty()).isEmpty());
    }

    /**
     * Seen in game: the chat names bosses differently from the sheet, and each mismatch left a
     * boss with no world, so Atheris showed in the Ocean.
     */
    private static void chatSpellingsFindTheSheetsBoss() {
        Map<String, Long> fragments = new LinkedHashMap<>();
        fragments.put("sword", 10L);
        MineCatalog catalog = new MineCatalog(List.of(
                mine("Granite", "Aether", "pickaxe"),
                new Mine("boss-aether-aetheris", "boss", "Aether", "Aetheris", fragments, null),
                new Mine("boss-aether-zeus", "boss", "Aether", "Zeus", fragments, null),
                mine("Sponge", "Ocean", "pickaxe"),
                new Mine("boss-ocean-guardian", "boss", "Ocean", "Guardian o' Toole", fragments, null),
                new Mine("boss-arctic-bjorn", "boss", "Arctic", "Bjorn Rebjorn", fragments, null),
                new Mine("boss-woodland-watcher", "boss", "Woodland", "Watcher", fragments, null),
                new Mine("boss-woodland-ravager", "boss", "Woodland", "Ravager", fragments, null),
                new Mine("boss-ruins-angry-archaeologist", "boss", "Ruins", "Angry Archaeologist", fragments, null)));
        BossWorlds worlds = new BossWorlds();

        assertEquals("one letter off", Optional.of("Aether"), worlds.worldOf("Atheris", catalog));
        assertEquals("with a \"The\" in front", Optional.of("Woodland"), worlds.worldOf("The Watcher", catalog));
        assertEquals("another \"The\"", Optional.of("Woodland"), worlds.worldOf("The Ravager", catalog));
        assertEquals("a shared first name", Optional.of("Arctic"), worlds.worldOf("Björn Ironside", catalog));
        assertEquals("without \"Angry\"", Optional.of("Ruins"), worlds.worldOf("Archaeologist", catalog));
        assertTrue("a boss nothing like any listed stays unknown",
                worlds.worldOf("The Kraken", catalog).isEmpty());
        assertTrue("a short name is not stretched to fit", worlds.worldOf("Zeta", catalog).isEmpty());

        // A wrong world learned before the names matched no longer counts.
        worlds.importAll(Map.of("The Watcher", "Ruins"));
        assertEquals("the sheet beats an old wrong guess", Optional.of("Woodland"),
                worlds.worldOf("The Watcher", catalog));
        assertTrue("and a matched boss is not learned again",
                !worlds.learn("Atheris", Optional.of("Ocean"), catalog));

        BossTracker tracker = new BossTracker();
        tracker.onSlain("Atheris", 0L);
        tracker.onSlain("Guardian 'o Toole", 0L);
        tracker.onSlain("The Watcher", 0L);
        List<String> inOcean = worlds.filter(tracker.views(1_000L), Optional.of("Ocean"), catalog, false)
                .stream().map(BossTracker.BossView::displayName).toList();
        assertEquals("in the Ocean only the Ocean's boss", List.of("Guardian 'o Toole"), inOcean);

        assertEquals("shop gear in the chat's spelling finds the boss", Optional.of("Aetheris"),
                catalog.boss("Atheris").map(Mine::name));
        assertTrue("a mine is never taken for a boss", catalog.boss("Granite").isEmpty());
    }

    private static void bossPanelShowsOnlyThisWorld() {
        MineCatalog catalog = bossCatalog();
        BossWorlds worlds = new BossWorlds();
        BossTracker tracker = new BossTracker();
        tracker.onSlain("Angry Archaeologist", 0L);
        tracker.onSlain("Guardian 'o Toole", 0L);
        tracker.onSlain("Brand New Boss", 0L);   // world not learned yet
        List<BossTracker.BossView> all = tracker.views(1_000L);

        List<String> inRuins = worlds.filter(all, Optional.of("Ruins"), catalog, false).stream()
                .map(BossTracker.BossView::displayName).toList();
        assertTrue("this world's boss shown", inRuins.contains("Angry Archaeologist"));
        assertTrue("another world's boss hidden", !inRuins.contains("Guardian 'o Toole"));
        assertTrue("a boss of unknown world still shown, learning", inRuins.contains("Brand New Boss"));

        assertEquals("world not known yet shows everything", 3,
                worlds.filter(all, Optional.empty(), catalog, false).size());
        assertEquals("show-all setting shows everything", 3,
                worlds.filter(all, Optional.of("Ruins"), catalog, true).size());
        assertEquals("world names compare loosely", 2,
                worlds.filter(all, Optional.of("ruins"), catalog, false).size());
    }

    /** Two clean 180s cycles measured, then killed at {@code killedAt}. */
    private static BossTracker measured(String boss, long killedAt) {
        BossTracker t = new BossTracker();
        t.onSlain(boss, 0L);
        t.onSpawned(boss, 180_000L);
        t.onSlain(boss, 200_000L);
        t.onSpawned(boss, 380_000L);
        t.onSlain(boss, killedAt);
        return t;
    }

    private static void reminderNeedsATrustedTimer() {
        BossTracker once = new BossTracker();
        once.onSlain("Warden", 0L);
        once.onSpawned("Warden", 180_000L);
        once.onSlain("Warden", 200_000L);
        assertTrue("one sample is a guess, no reminder",
                BossAlerts.active(once.views(375_000L), 10_000L).isEmpty());

        BossTracker twice = measured("Warden", 400_000L);
        assertTrue("too early, no reminder", BossAlerts.active(twice.views(560_000L), 10_000L).isEmpty());
        assertEquals("inside the last ten seconds", 1, BossAlerts.active(twice.views(571_000L), 10_000L).size());
        assertTrue("overdue is not about to respawn",
                BossAlerts.active(twice.views(590_000L), 10_000L).isEmpty());

        twice.onSpawned("Warden", 580_000L);
        assertTrue("alive bosses are not about to respawn",
                BossAlerts.active(twice.views(581_000L), 10_000L).isEmpty());

        assertEquals("panel text", "Warden is about to respawn!",
                HudModel.alertPanel(List.of("Warden")).get(0).text());
        assertTrue("nothing due, nothing drawn", HudModel.alertPanel(List.of()).isEmpty());
    }

    private static void reminderRingsOncePerRespawn() {
        BossAlerts alerts = new BossAlerts();
        BossTracker t = measured("Warden", 400_000L);
        assertEquals("rings on entering the window", 1, alerts.newlyDue(t.views(571_000L), 571_000L, 10_000L).size());
        assertTrue("silent for the rest of the window", alerts.newlyDue(t.views(575_000L), 575_000L, 10_000L).isEmpty());

        t.onSpawned("Warden", 580_000L);
        t.onSlain("Warden", 600_000L);
        assertEquals("rings again for the next respawn", 1,
                alerts.newlyDue(t.views(771_000L), 771_000L, 10_000L).size());
    }

    private static void bossRowsCanBeHidden() {
        BossTracker tracker = new BossTracker();
        tracker.onSpawned("Warden", 0L);
        tracker.onSlain("Ravager", 0L);
        var base = HudModel.Options.defaults();
        var noLearning = new HudModel.Options(true, false, false, 200.0, true, 5,
                HudModel.MineLines.all(), new HudModel.BossLines(true, false), HudModel.ProgressLines.all());
        List<String> rows = HudModel.bossPanel(tracker.views(1_000L), noLearning).stream()
                .map(HudModel.Line::text).toList();
        assertTrue("alive row kept", rows.stream().anyMatch(r -> r.startsWith("Warden: UP")));
        assertTrue("learning row hidden", rows.stream().noneMatch(r -> r.contains("learning")));

        var nothing = new HudModel.Options(true, false, false, 200.0, true, 5,
                HudModel.MineLines.all(), new HudModel.BossLines(false, false), HudModel.ProgressLines.all());
        assertTrue("every row off draws no lone header",
                HudModel.bossPanel(tracker.views(1_000L), nothing).isEmpty());
        assertEquals("defaults show both", 3, HudModel.bossPanel(tracker.views(1_000L), base).size());
    }

    private static void resourcesNameTheirWorld() {
        MineCatalog catalog = bossCatalog();
        ResourcePickups pickups = new ResourcePickups();
        List<String> lore = List.of("SKYBOUND");
        pickups.observe(List.of(new ResourcePickups.Item("Cloud", lore, 1)), catalog);
        pickups.observe(List.of(new ResourcePickups.Item("Cloud", lore, 5)), catalog);
        assertEquals("tag of what was just mined", Optional.of("SKYBOUND"), pickups.lastWorldTag());
        pickups.reset();
        assertTrue("forgotten on relog", pickups.lastWorldTag().isEmpty());
        assertTrue("a gain alongside a mined block is mining",
                ResourcePickups.fromMining(10_000L, 9_000L, 3_000L));
        assertTrue("a gain after mining stopped is an inventory shuffle, not mining",
                !ResourcePickups.fromMining(20_000L, 9_000L, 3_000L));
        assertTrue("nothing mined since joining, nothing counts",
                !ResourcePickups.fromMining(20_000L, 0L, 3_000L));
        assertTrue("gear lore is not a world tag",
                ResourcePickups.worldTag(List.of("RUINBOUND SHOVEL")).isEmpty());

        // As the server writes it, November 2026: small capitals, some of them Cyrillic ("ѕ").
        assertEquals("small capitals are a world tag", Optional.of("RUINBOUND"),
                ResourcePickups.worldTag(List.of("§7ʀᴜɪɴʙᴏᴜɴᴅ")));
        assertEquals("borrowed letters too", Optional.of("FROSTBOUND"),
                ResourcePickups.worldTag(List.of("ꜰʀᴏѕᴛʙᴏᴜɴᴅ")));
        assertTrue("gear lore in small capitals is not one either",
                ResourcePickups.worldTag(List.of("ʀᴜɪɴʙᴏᴜɴᴅ ʜᴇʟᴍᴇᴛ")).isEmpty());
        assertTrue("plain words ending in bound are not a world tag",
                ResourcePickups.worldTag(List.of("Soulbound", "Unbound", "§7Spellbound")).isEmpty());
        assertEquals("invisible padding after the tag", Optional.of("SIFTBOUND"),
                ResourcePickups.worldTag(List.of("ꜱɪꜰᴛʙᴏᴜɴᴅ‌‌")));

        // Mined Cloud, then walked to a new mine whose resource has not gone up yet.
        pickups.observe(List.of(new ResourcePickups.Item("Cloud", List.of("ꜱᴋʏʙᴏᴜɴᴅ"), 1)), catalog);
        pickups.observe(List.of(new ResourcePickups.Item("Cloud", List.of("ꜱᴋʏʙᴏᴜɴᴅ"), 9)), catalog);
        assertEquals("the tag is the mined resource's", Optional.of("SKYBOUND"), pickups.lastWorldTagOf("cloud"));
        assertTrue("and says nothing of another mine", pickups.lastWorldTagOf("Pyramid").isEmpty());
        pickups.observe(List.of(new ResourcePickups.Item("Bulb", List.of("ꜱɪꜰᴛʙᴏᴜɴᴅ"), 1)), catalog);
        pickups.observe(List.of(new ResourcePickups.Item("Bulb", List.of("ꜱɪꜰᴛʙᴏᴜɴᴅ"), 4)), catalog);
        assertEquals("either spelling of the mine", Optional.of("SIFTBOUND"), pickups.lastWorldTagOf("Blub"));
        pickups.reset();
        assertTrue("forgotten on relog for its mine too", pickups.lastWorldTagOf("Cloud").isEmpty());
    }

    // ------------------------------------------------------------ turrets

    /** Expected values computed by running the original turret_calculator V2.py formula. */
    private static void turretMergesMatchTheOriginal() {
        var r = TurretCalculator.combine(300, 500, 0);
        assertEquals("300 + 500", "689", TurretCalculator.size(r));
        assertTrue("exact value", Math.abs(r.size() - 688.8888888888889) < 1e-9);
        assertEquals("order does not matter", r, TurretCalculator.combine(500, 300, 0));
        assertEquals("detail line as in the original",
                "63.0% of smaller turret added  •  Merge #1  •  Max 1,900", TurretCalculator.details(r));

        assertEquals("small turret fully added", "1,100", TurretCalculator.size(TurretCalculator.combine(100, 1000, 0)));
        assertEquals("equal turrets: half added", "1,500", TurretCalculator.size(TurretCalculator.combine(1000, 1000, 0)));
        assertEquals("size 0 adds nothing", "800", TurretCalculator.size(TurretCalculator.combine(0, 800, 0)));

        var capped = TurretCalculator.combine(1200, 900, 3);
        assertEquals("three merges cap at 1,600", "1,600", TurretCalculator.size(capped));
        assertEquals("capped detail", "50.6% of smaller turret added  •  Merge #4  •  Max 1,600  (capped)",
                TurretCalculator.details(capped));
        assertEquals("five merges", "1,400", TurretCalculator.size(TurretCalculator.combine(2000, 1500, 5)));
        assertEquals("cap reaches zero at merge 20", "0", TurretCalculator.size(TurretCalculator.combine(50, 60, 19)));
        assertEquals("and stays there", 0.0, TurretCalculator.combine(10, 10, 20).cap());

        // Reverse: smallest whole merger, checked by brute force against the original formula.
        long[][] cases = {
                { 1400, 1900, 0, 1000 },   // the example: a 1000 merger adds 500 at 50%
                { 300, 1500, 0, 1312 },    // needs a bigger turret than yours
                { 281, 312, 0, 31 },       // the Sponge Turret in the reforger screenshot
                { 1000, 1200, 0, 325 },
                { 500, 900, 2, 623 },
                { 1800, 1850, 0, 50 },
                { 100, 250, 0, 150 } };
        for (long[] c : cases) {
            var n = TurretCalculator.needed(c[0], c[1], (int) c[2]);
            assertEquals(c[0] + " to " + c[1] + " needs", c[3], n.merger());
            assertTrue(c[0] + " to " + c[1] + " really gets there",
                    n.result().orElseThrow().size() >= c[1] - 1e-9);
        }
        assertEquals("1400 to 1900 is a smaller merger", TurretCalculator.Need.SMALLER_MERGER,
                TurretCalculator.needed(1400, 1900, 0).need());
        assertEquals("300 to 1500 is a bigger one", TurretCalculator.Need.LARGER_MERGER,
                TurretCalculator.needed(300, 1500, 0).need());
        assertEquals("1900 after one merge is over the cap", TurretCalculator.Need.OVER_CAP,
                TurretCalculator.needed(1400, 1900, 1).need());
        assertEquals("over-cap says the most it can reach", "Above the cap: this merge can reach at most 1,800",
                TurretCalculator.explain(TurretCalculator.needed(1400, 1900, 1)));
        assertEquals("nothing to do", TurretCalculator.Need.ALREADY_THERE,
                TurretCalculator.needed(1400, 1300, 0).need());
        assertEquals("explanation for the example", "50.0% of it is added  •  Merge #1  •  Max 1,900",
                TurretCalculator.explain(TurretCalculator.needed(1400, 1900, 0)));

        // Reading turrets off their items. The reforger tooltip, transcribed from the screenshot.
        List<String> reforger = List.of(
                "| Level: 0", "| EXP: 0/50",
                "| Size: 281 → 312 (+31)",
                "| Size Cap: 2000 → 1900 (-100)",
                "", "❤ Health: +1.87", "♣ Luck: +0.374", "✤ Fortune: +250", "",
                "ʙʟᴏᴄᴋ ᴛᴜʀʀᴇᴛ", "- ᴇᴠᴇʀʏ 20 ʜɪᴛꜱ:",
                "⚒ 0 → 1x ᴍᴇʀɢᴇᴅ • ꜱɪᴢᴇ ᴄᴀᴘ: 2000 → 1900",
                "ʟᴇɢᴇɴᴅᴀʀʏ");
        var sponge = TurretItem.parse("Sponge Turret", reforger).orElse(null);
        assertTrue("a turret is recognised", sponge != null);
        if (sponge != null) {
            assertEquals("its size now, not after the merge", 281.0, sponge.size());
            assertEquals("no merges yet", 0, sponge.merges());
            assertEquals("button label", "Sponge 281", sponge.label());
        }
        var twice = TurretItem.parse("§6Ceramic Turret", List.of("| Size: 1,400", "| Size Cap: 1800",
                "⚒ 2x ᴍᴇʀɢᴇᴅ • ꜱɪᴢᴇ ᴄᴀᴘ: 1800")).orElseThrow();
        assertEquals("size with a thousands separator", 1400.0, twice.size());
        assertEquals("two merges, from the cap", 2, twice.merges());
        assertEquals("merges from the MERGED count when there is no cap line", 3,
                TurretItem.parse("Rust Turret", List.of("Size: 900", "⚒ 3x ᴍᴇʀɢᴇᴅ")).orElseThrow().merges());
        assertTrue("not a turret", TurretItem.parse("[Debris Shovel] [VI]", List.of("Size: 5")).isEmpty());
        assertTrue("a turret without a size is not usable", TurretItem.parse("Sponge Turret", List.of("Level: 2")).isEmpty());

        boolean refused = false;
        try {
            TurretCalculator.combine(-1, 5, 0);
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        assertTrue("negative sizes refused, as in the original", refused);
    }

    /** The player's own click in the salvage menu, on a slot of their own inventory. */
    private static SalvageGuard.Click salvageClick(int menu, int slot, String input, TurretItem.Turret inSlot) {
        return new SalvageGuard.Click(menu, slot, 0, input, SalvageGuard.Origin.OWN, true, inSlot, null, null);
    }

    private static SalvageGuard.Verdict salvage(SalvageGuard guard, int slot, String input,
                                                TurretItem.Turret inSlot, long now) {
        return guard.check(salvageClick(5, slot, input, inSlot), 1000, now).verdict();
    }

    /** A click the game makes by itself as a double click is let go. */
    private static SalvageGuard.Verdict salvageRelease(SalvageGuard guard, int slot, String input,
                                                       TurretItem.Turret inSlot, long now) {
        return guard.check(new SalvageGuard.Click(5, slot, 0, input, SalvageGuard.Origin.GAME, true, inSlot, null, null), 1000, now)
                .verdict();
    }

    private static void salvageGuardNeedsASecondClick() {
        final SalvageGuard.Verdict PASS = SalvageGuard.Verdict.PASS;
        final SalvageGuard.Verdict WARN = SalvageGuard.Verdict.WARN;
        final SalvageGuard.Verdict WARN_KEY = SalvageGuard.Verdict.WARN_KEY;
        final SalvageGuard.Verdict BLOCK = SalvageGuard.Verdict.BLOCK;
        final SalvageGuard.Verdict CONFIRMED = SalvageGuard.Verdict.CONFIRMED;

        // The menu's title, read off the player's screenshot.
        assertTrue("the salvage menu", SalvageGuard.isSalvageMenu("Shift+Click Turrets Inside"));
        assertTrue("coloured", SalvageGuard.isSalvageMenu("§8§lShift+Click Turrets Inside"));
        assertTrue("in the server's small capitals",
                SalvageGuard.isSalvageMenu("ѕʜɪꜰᴛ+ᴄʟɪᴄᴋ ᴛᴜʀʀᴇᴛѕ ɪɴѕɪᴅᴇ"));
        assertTrue("reworded a little", SalvageGuard.isSalvageMenu("Shift-Click turrets inside!"));
        assertTrue("padded by a resource pack", SalvageGuard.isSalvageMenu("\uF808".repeat(200) + "Shift+Click Turrets Inside"));
        assertTrue("in full-width letters", SalvageGuard.isSalvageMenu("Ｓｈｉｆｔ＋Ｃｌｉｃｋ Ｔｕｒｒｅｔｓ Ｉｎｓｉｄｅ"));
        for (String other : List.of("Boss Index", "Turret Size Calculator", "Crafting", "Turrets", "Large Chest", "")) {
            assertTrue("'" + other + "' is not the salvage menu", !SalvageGuard.isSalvageMenu(other));
        }
        assertTrue("no title", !SalvageGuard.isSalvageMenu(null));
        assertTrue("a title of thousands of characters is not read at all",
                !SalvageGuard.isSalvageMenu(" ".repeat(60_000) + "Shift+Click Turrets Inside"));

        // Turrets read off their items, the way the click sees them.
        TurretItem.Turret jade = SalvageGuard.read("§aJade Turret", List.of("| Size: 1,800", "| Size Cap: 1900"));
        TurretItem.Turret small = SalvageGuard.read("Sponge Turret", List.of("| Size: 281"));
        TurretItem.Turret exact = SalvageGuard.read("Rust Turret", List.of("Size: 1000"));
        TurretItem.Turret justOver = SalvageGuard.read("Rust Turret", List.of("Size: 1,001"));
        assertEquals("a turret's size is read", 1800.0, jade.size());
        assertEquals("and its name", "Jade Turret", jade.name());
        // The server's small capitals borrow ѕ and х from Cyrillic (910 and 91 times in the
        // player's saved shop text; the Latin ꜱ not once).
        assertEquals("the size line in the server's small capitals", 1800.0,
                SalvageGuard.read("Jade Turret", List.of("ѕɪᴢᴇ: 1,800")).size());
        assertEquals("merges written with the server's own x", 3,
                TurretItem.parse("Rust Turret", List.of("Size: 900", "⚒ 3х ᴍᴇʀɢᴇᴅ")).orElseThrow().merges());
        assertTrue("not a turret", SalvageGuard.read("[Debris Shovel] [VI]", List.of("Size: 5")) == null);
        assertTrue("no name", SalvageGuard.read(null, List.of("Size: 5")) == null);

        assertTrue("1,800 is above 1,000", SalvageGuard.guarded(jade, 1000));
        assertTrue("281 is not", !SalvageGuard.guarded(small, 1000));
        assertTrue("exactly the size is not above it", !SalvageGuard.guarded(exact, 1000));
        assertTrue("one over is", SalvageGuard.guarded(justOver, 1000));
        assertTrue("no turret, nothing to guard", !SalvageGuard.guarded(null, 1000));
        assertTrue("a size of 0 guards every turret", SalvageGuard.guarded(small, 0));
        assertTrue("a higher size lets the 1,800 go", !SalvageGuard.guarded(jade, 1800));

        // A turret the size cannot be read off is guarded whatever the size set: a reworded size
        // line must not switch the guard off.
        TurretItem.Turret reworded = SalvageGuard.read("Sponge Turret", List.of("Level: 2"));
        assertTrue("a turret without a size line is still a turret", reworded != null);
        if (reworded == null) {
            return;
        }
        assertEquals("of unreadable size", SalvageGuard.UNREADABLE, reworded.size());
        assertTrue("guarded even at the highest size", SalvageGuard.guarded(reworded, SalvageGuard.MAX_SIZE));
        assertEquals("something after the name", SalvageGuard.UNREADABLE,
                SalvageGuard.read("Jade Turret [Lv 5]", List.of("| Size: 281")).size());
        assertEquals("no lore at all", SalvageGuard.UNREADABLE, SalvageGuard.read("Jade Turret", null).size());

        // An unplaced turret is a kit without a size (tooltip seen November 2026): nothing to
        // lose, so it moves on one click instead of warning every time.
        List<String> kitLore = List.of("§7UNBUILT TURRET KIT", "", "§7??? Damage, Health, Fortune",
                "§7Deploy in: §f/plot", "", "§eRight Click on plot to deploy!", "§d§lMYTHIC");
        assertTrue("an unbuilt kit is not guarded", SalvageGuard.read("§6Shale Turret §f/plot", kitLore) == null);
        assertTrue("nor one in the server's small capitals",
                SalvageGuard.read("Ichor Turret /plot", List.of("ᴜɴʙᴜɪʟᴛ ᴛᴜʀʀᴇᴛ ᴋɪᴛ")) == null);
        assertEquals("a /plot name without the kit line still warns", SalvageGuard.UNREADABLE,
                SalvageGuard.read("Jade Turret /plot", List.of("Deploy in: /plot")).size());
        assertEquals("a built turret is still read", 1800.0,
                SalvageGuard.read("Jade Turret", List.of("| Size: 1,800", "turret kit")).size());
        assertEquals("a size read wins over the kit line", 1800.0,
                SalvageGuard.read("Jade Turret", List.of("UNBUILT TURRET KIT", "| Size: 1,800")).size());
        assertTrue("an endless lore line is not taken for the kit line",
                SalvageGuard.read("Jade Turret", List.of("unbuilt turret kit " + "x".repeat(500))) != null);
        // A line of thousands of digits takes the patterns seconds; a server could send one.
        String endless = "9".repeat(50_000);
        long started = System.nanoTime();
        assertEquals("an endless lore line is skipped, the real one read", 1800.0,
                SalvageGuard.read("Jade Turret", List.of(endless, "| Size: 1,800", endless + " merged")).size());
        assertTrue("an endless name is not read", SalvageGuard.read("Jade " + "x".repeat(50_000) + " Turret",
                List.of("Size: 1,800")) == null);
        List<String> hostile = new java.util.ArrayList<>(java.util.Collections.nCopies(63, "9".repeat(120)));
        hostile.add("| Size: 1,800");
        assertEquals("the 64th lore line is still read", 1800.0, SalvageGuard.read("Jade Turret", hostile).size());
        hostile.add(63, "9".repeat(120));
        assertEquals("the 65th is not", SalvageGuard.UNREADABLE, SalvageGuard.read("Jade Turret", hostile).size());
        assertTrue("and none of it takes any time", System.nanoTime() - started < 1_000_000_000L);

        long t = 1_000_000L;
        SalvageGuard guard = new SalvageGuard();
        var first = guard.check(salvageClick(5, 60, "QUICK_MOVE", jade), 1000, t);
        assertEquals("the first shift-click on a big turret is stopped", WARN, first.verdict());
        assertTrue("and stops the click", first.verdict().stops());
        assertEquals("the warning names the turret", jade, first.turret());
        var second = guard.check(salvageClick(5, 60, "QUICK_MOVE", jade), 1000, t + 500);
        assertEquals("the second goes through", CONFIRMED, second.verdict());
        assertTrue("and does not stop the click", !second.verdict().stops());
        assertEquals("a third starts over", WARN, salvage(guard, 60, "QUICK_MOVE", jade, t + 600));

        guard = new SalvageGuard();
        assertEquals("a plain click to pick it up is stopped first", WARN, salvage(guard, 60, "PICKUP", jade, t));
        assertEquals("and the second click may be a shift-click", CONFIRMED,
                salvage(guard, 60, "QUICK_MOVE", jade, t + 200));

        // How far apart the two clicks may be.
        guard = new SalvageGuard();
        salvage(guard, 60, "PICKUP", jade, t);
        assertEquals("three seconds is still in time", CONFIRMED, salvage(guard, 60, "PICKUP", jade, t + 3_000));
        guard = new SalvageGuard();
        salvage(guard, 60, "PICKUP", jade, t);
        assertEquals("later than that warns again", WARN, salvage(guard, 60, "PICKUP", jade, t + 3_001));
        assertEquals("and that warning can be confirmed", CONFIRMED, salvage(guard, 60, "PICKUP", jade, t + 4_000));
        guard = new SalvageGuard();
        salvage(guard, 60, "PICKUP", jade, t);
        assertEquals("a quick double click is two clicks", CONFIRMED, salvage(guard, 60, "PICKUP", jade, t + 90));
        guard = new SalvageGuard();
        salvage(guard, 60, "PICKUP", jade, t);
        assertEquals("a clock set back does not confirm", WARN, salvage(guard, 60, "PICKUP", jade, t - 60_000));

        // A mouse switch that bounces presses twice within a few milliseconds. With shift held the
        // game takes that for a double click, and as the button is let go shift-clicks every stack
        // like the turret, the turret included: it never left, both presses were stopped.
        guard = new SalvageGuard();
        assertEquals("one shift-click", WARN, salvage(guard, 60, "QUICK_MOVE", jade, t));
        assertEquals("its bounce is not a second click", BLOCK, salvage(guard, 60, "QUICK_MOVE", jade, t + 10));
        assertEquals("nor is the game's own click on letting go", BLOCK,
                salvageRelease(guard, 60, "QUICK_MOVE", jade, t + 100));
        assertEquals("nor on letting go late", BLOCK, salvageRelease(guard, 60, "QUICK_MOVE", jade, t + 900));
        assertEquals("the real second click still moves it", CONFIRMED, salvage(guard, 60, "QUICK_MOVE", jade, t + 1_400));
        // Without shift the game gathers stacks instead, with nothing on the cursor.
        guard = new SalvageGuard();
        salvage(guard, 60, "PICKUP", jade, t);
        assertEquals("a bounced plain click", BLOCK, salvage(guard, 60, "PICKUP", jade, t + 10));
        assertEquals("the gathering passes", PASS, salvageRelease(guard, 60, "PICKUP_ALL", null, t + 100));
        assertEquals("and does not end the wait", CONFIRMED, salvage(guard, 60, "PICKUP", jade, t + 600));
        guard = new SalvageGuard();
        salvage(guard, 60, "PICKUP", jade, t);
        assertEquals("just under the bounce time is one press", BLOCK, salvage(guard, 60, "PICKUP", jade, t + 79));
        guard = new SalvageGuard();
        salvage(guard, 60, "PICKUP", jade, t);
        assertEquals("at it, a second click", CONFIRMED, salvage(guard, 60, "PICKUP", jade, t + 80));

        // Releasing a shift double click, the game shift-clicks every identical stack as well.
        // Those are not the player's clicks, however long the button was held: stopped quietly,
        // and no first click for the twin.
        guard = new SalvageGuard();
        salvage(guard, 60, "QUICK_MOVE", jade, t);
        assertEquals("the double click moves the turret", CONFIRMED, salvage(guard, 60, "QUICK_MOVE", jade, t + 180));
        assertEquals("its twin is stopped quietly on letting go", BLOCK,
                salvageRelease(guard, 61, "QUICK_MOVE", jade, t + 900));
        assertEquals("so is the next twin", BLOCK, salvageRelease(guard, 62, "QUICK_MOVE", jade, t + 900));
        assertEquals("and the same slot, if the turret could not be placed", BLOCK,
                salvageRelease(guard, 60, "QUICK_MOVE", jade, t + 900));
        assertEquals("the twin has not had its first click", WARN, salvage(guard, 61, "QUICK_MOVE", jade, t + 1_500));
        assertEquals("until now", CONFIRMED, salvage(guard, 61, "QUICK_MOVE", jade, t + 1_900));

        // Touchscreen mode (1.21.11 and 26.1) makes a drag two clicks at once, on letting go: the slot
        // dragged from, then the slot dragged to. The second has no press of its own, and must
        // not end the wait.
        guard = new SalvageGuard();
        assertEquals("a drag picks the turret up: stopped", WARN, salvage(guard, 60, "PICKUP", jade, t));
        assertEquals("the slot dragged to passes", PASS, guard.check(new SalvageGuard.Click(5, 10, 0, "PICKUP",
                SalvageGuard.Origin.OTHER, true, null, null, null), 1000, t).verdict());
        assertEquals("the second drag moves it", CONFIRMED, salvage(guard, 60, "PICKUP", jade, t + 1_000));

        // Another mod's shortcut, a scroll wheel that moves items say, clicks with no press of the
        // mouse button behind it. It never moves a big turret, and says so rather than fail quietly.
        guard = new SalvageGuard();
        var shortcut = new SalvageGuard.Click(5, 60, 0, "QUICK_MOVE", SalvageGuard.Origin.OTHER, true, jade, null, null);
        assertEquals("a shortcut on a big turret is refused, with the reason", WARN_KEY, guard.check(shortcut, 1000, t).verdict());
        assertEquals("again and again", BLOCK, guard.check(shortcut, 1000, t + 400).verdict());
        assertEquals("and never moves it", BLOCK, guard.check(shortcut, 1000, t + 2_000).verdict());
        guard = new SalvageGuard();
        salvage(guard, 60, "QUICK_MOVE", jade, t);
        assertEquals("a shortcut is no second click", WARN_KEY, guard.check(shortcut, 1000, t + 400).verdict());
        assertEquals("and ends the wait for one", WARN, salvage(guard, 60, "QUICK_MOVE", jade, t + 800));
        assertEquals("a shortcut on a small turret is left alone", PASS, guard.check(new SalvageGuard.Click(
                5, 60, 0, "QUICK_MOVE", SalvageGuard.Origin.OTHER, true, small, null, null), 1000, t).verdict());

        // Whose click it is: from the mouse button going down and up, and from whether the click
        // arrives while the game is handling one of those.
        final SalvageGuard.Origin OWN = SalvageGuard.Origin.OWN;
        final SalvageGuard.Origin GAME = SalvageGuard.Origin.GAME;
        final SalvageGuard.Origin OTHER = SalvageGuard.Origin.OTHER;
        SalvageGuard.Presses presses = new SalvageGuard.Presses();
        presses.click();
        assertEquals("nothing seen of the game's handling yet: every click is the player's", OWN,
                presses.origin("QUICK_MOVE"));
        presses.click();
        assertEquals("and stays so", OWN, presses.origin("QUICK_MOVE"));
        // An ordinary click is made while the game handles the press.
        presses.pressed(false);
        presses.click();
        assertEquals("the click a press causes is the player's", OWN, presses.origin("QUICK_MOVE"));
        assertTrue("with nothing in between", !presses.skippedAPress());
        presses.click();
        assertEquals("a second from the same press is not", OTHER, presses.origin("QUICK_MOVE"));
        presses.pressDone();
        presses.released();
        presses.releaseDone();
        // From here the handling is known to work, and a click outside it has no press behind it.
        presses.click();
        assertEquals("a click outside the game's handling is a shortcut", OTHER, presses.origin("QUICK_MOVE"));
        presses.pressed(false);
        presses.pressDone();
        presses.released();
        presses.releaseDone();
        presses.click();
        assertEquals("also right after a press that clicked nothing", OTHER, presses.origin("QUICK_MOVE"));
        // With something on the cursor the game sends the click when the button is let go.
        presses.pressed(false);
        presses.pressDone();
        presses.released();
        presses.click();
        assertEquals("a click on letting go is the player's if it is the press's first", OWN, presses.origin("PICKUP"));
        presses.click();
        assertEquals("a second on letting go, a touchscreen drag's, is not", OTHER, presses.origin("PICKUP"));
        presses.releaseDone();
        // The second press of a double click moves a warned turret; what follows on letting go is the game's.
        presses.pressed(true);
        presses.click();
        assertEquals("the second press of a double click is the player's", OWN, presses.origin("QUICK_MOVE"));
        presses.pressDone();
        presses.released();
        presses.click();
        assertEquals("the sweep on letting go is the game's", GAME, presses.origin("QUICK_MOVE"));
        presses.click();
        assertEquals("all of it", GAME, presses.origin("QUICK_MOVE"));
        presses.click();
        assertEquals("the gathering too", GAME, presses.origin("PICKUP_ALL"));
        presses.releaseDone();
        presses.click();
        assertEquals("once it is let go, a shortcut is a shortcut again and not the game's", OTHER,
                presses.origin("QUICK_MOVE"));
        // Something on the cursor, and a second press quickly after the first but on another slot:
        // the game sends a plain click on letting go, not a sweep.
        presses.pressed(true);
        presses.pressDone();
        presses.released();
        presses.click();
        assertEquals("a plain click as a double press is let go is the player's", OWN, presses.origin("PICKUP"));
        presses.releaseDone();
        // A double click on the menu's frame causes no click, then is let go over the inventory:
        // the game shift-clicks every stack like the last one shift-clicked.
        presses.pressed(false);
        presses.click();
        presses.origin("QUICK_MOVE");
        presses.pressDone();
        presses.released();
        presses.releaseDone();
        presses.pressed(false);
        presses.pressDone();
        presses.released();
        presses.releaseDone();
        presses.pressed(true);
        presses.pressDone();
        presses.released();
        presses.click();
        assertEquals("a sweep after a double click on the frame is the game's", GAME, presses.origin("QUICK_MOVE"));
        assertTrue("and presses went by that clicked nothing", presses.skippedAPress());
        presses.releaseDone();
        // One press on the frame, then a real click: the player's, but after doing something else.
        presses.pressed(false);
        presses.pressDone();
        presses.released();
        presses.releaseDone();
        presses.pressed(false);
        presses.click();
        assertEquals("a click after a press on the frame is the player's", OWN, presses.origin("QUICK_MOVE"));
        assertTrue("after a press that clicked nothing", presses.skippedAPress());
        presses.pressDone();
        presses.released();
        presses.releaseDone();
        presses.pressed(false);
        presses.click();
        presses.origin("QUICK_MOVE");
        assertTrue("which the next ordinary click is not", !presses.skippedAPress());
        // A client that handles the mouse its own way: presses are counted, but no click ever
        // arrives while the game handles one. Refusing them all would lock every big turret.
        presses = new SalvageGuard.Presses();
        presses.pressed(false);
        presses.pressDone();
        presses.click();
        assertEquals("clicks never seen inside the handling: every click is the player's", OWN,
                presses.origin("QUICK_MOVE"));
        presses.click();
        assertEquals("the next as well", OWN, presses.origin("QUICK_MOVE"));

        // What the game does by itself never ends a wait, on a turret or beside it.
        guard = new SalvageGuard();
        salvage(guard, 60, "QUICK_MOVE", jade, t);
        assertEquals("the game shift-clicking something else passes", PASS, salvageRelease(guard, 40, "QUICK_MOVE", null, t + 200));
        assertEquals("and the wait goes on", CONFIRMED, salvage(guard, 60, "QUICK_MOVE", jade, t + 600));
        assertEquals("a key is a key whatever the mouse is doing", WARN_KEY, guard.check(new SalvageGuard.Click(
                5, 60, 0, "THROW", GAME, true, jade, null, null), 1000, t + 5_000).verdict());
        // With nothing on the cursor, a click outside the window arrives as a drop on no slot.
        guard = new SalvageGuard();
        salvage(guard, 60, "QUICK_MOVE", jade, t);
        assertEquals("a click outside the window passes", PASS, guard.check(new SalvageGuard.Click(
                5, -999, 0, "THROW", OWN, false, null, null, null), 1000, t + 300).verdict());
        assertEquals("and ends the wait", WARN, salvage(guard, 60, "QUICK_MOVE", jade, t + 600));

        guard = new SalvageGuard();
        salvage(guard, 60, "QUICK_MOVE", jade, t);
        guard.forget();
        assertEquals("that press in between ends the wait", WARN, salvage(guard, 60, "QUICK_MOVE", jade, t + 600));

        // The second click has to be on the same turret in the same slot of the same menu.
        guard = new SalvageGuard();
        salvage(guard, 60, "QUICK_MOVE", jade, t);
        assertEquals("another slot warns for itself", WARN, salvage(guard, 61, "QUICK_MOVE", jade, t + 500));
        assertEquals("and the first slot is no longer waiting", WARN, salvage(guard, 60, "QUICK_MOVE", jade, t + 1_000));
        assertEquals("another turret in that slot warns for itself", WARN,
                salvage(guard, 60, "QUICK_MOVE", justOver, t + 1_500));
        assertEquals("the menu opened again warns again", WARN,
                guard.check(salvageClick(6, 60, "QUICK_MOVE", justOver), 1000, t + 2_000).verdict());
        guard.reset();
        assertEquals("nothing waits across a join", WARN,
                guard.check(salvageClick(6, 60, "QUICK_MOVE", justOver), 1000, t + 2_500).verdict());

        // Any other click of the player's in between ends the wait, and the game clicking the
        // warned turret by itself never counts as the second click.
        guard = new SalvageGuard();
        salvage(guard, 60, "QUICK_MOVE", jade, t);
        assertEquals("a click on something else passes", PASS, salvage(guard, 40, "PICKUP", null, t + 300));
        assertEquals("and the turret has to be warned again", WARN, salvage(guard, 60, "QUICK_MOVE", jade, t + 600));
        guard = new SalvageGuard();
        salvage(guard, 60, "QUICK_MOVE", jade, t);
        assertEquals("the game clicking the turret then is no second click", BLOCK,
                salvageRelease(guard, 60, "QUICK_MOVE", jade, t + 300));
        // Two big turrets in the same moment: one warning, and the wait is for neither.
        guard = new SalvageGuard();
        assertEquals("the first of two warns", WARN, salvage(guard, 61, "QUICK_MOVE", jade, t));
        assertEquals("the other, a moment later, is stopped quietly", BLOCK, salvage(guard, 62, "QUICK_MOVE", jade, t + 50));
        assertEquals("and ended the first one's wait", WARN, salvage(guard, 61, "QUICK_MOVE", jade, t + 400));
        guard = new SalvageGuard();
        salvage(guard, 61, "QUICK_MOVE", jade, t);
        salvage(guard, 62, "QUICK_MOVE", jade, t + 50);
        assertEquals("the one stopped quietly has not had its first click", WARN,
                salvage(guard, 62, "QUICK_MOVE", jade, t + 600));

        // What is left alone.
        guard = new SalvageGuard();
        assertEquals("a small turret moves on one click", PASS, salvage(guard, 60, "QUICK_MOVE", small, t));
        assertEquals("a turret of exactly the size too", PASS, salvage(guard, 60, "QUICK_MOVE", exact, t));
        assertEquals("anything that is not a turret", PASS, salvage(guard, 60, "QUICK_MOVE", null, t));
        assertEquals("a click outside the window", PASS, guard.check(
                new SalvageGuard.Click(5, -999, 0, "PICKUP", SalvageGuard.Origin.OWN, false, null, null, null), 1000, t).verdict());
        assertEquals("taking a big turret back out of the menu", PASS, guard.check(
                new SalvageGuard.Click(5, 12, 0, "PICKUP", SalvageGuard.Origin.OWN, false, jade, null, null), 1000, t).verdict());
        assertEquals("dragging over a slot", PASS, salvage(guard, 60, "QUICK_CRAFT", jade, t));
        assertEquals("a kind of click this version does not know", PASS, salvage(guard, 60, null, jade, t));

        // Keys never move a big turret here. A held key repeats by itself, half a second after
        // the press and then thirty times a second, so it must not count as a second click.
        guard = new SalvageGuard();
        assertEquals("the drop key over a big turret is refused", WARN_KEY, salvage(guard, 60, "THROW", jade, t));
        assertEquals("held, its repeat is not a second click", BLOCK, salvage(guard, 60, "THROW", jade, t + 500));
        assertEquals("nor the next", BLOCK, salvage(guard, 60, "THROW", jade, t + 533));
        assertEquals("nor after three seconds", BLOCK, salvage(guard, 60, "THROW", jade, t + 3_000));
        assertEquals("and it warns once in three seconds, not at every repeat", WARN_KEY,
                salvage(guard, 60, "THROW", jade, t + 3_001));
        assertEquals("a key press is not a first click for the mouse either", WARN,
                salvage(guard, 60, "QUICK_MOVE", jade, t + 4_000));
        assertEquals("the mouse still takes two", CONFIRMED, salvage(guard, 60, "QUICK_MOVE", jade, t + 4_400));
        guard = new SalvageGuard();
        salvage(guard, 60, "QUICK_MOVE", jade, t);
        assertEquals("a key between the two clicks is refused", WARN_KEY, salvage(guard, 60, "SWAP", jade, t + 300));
        assertEquals("and ends the wait", WARN, salvage(guard, 60, "QUICK_MOVE", jade, t + 600));
        guard = new SalvageGuard();
        salvage(guard, 60, "QUICK_MOVE", jade, t);
        assertEquals("a key on something else passes", PASS, salvage(guard, 40, "SWAP", null, t + 300));
        assertEquals("and ends the wait too", WARN, salvage(guard, 60, "QUICK_MOVE", jade, t + 600));

        // A number key pressed over one of the menu's slots moves the turret on that hotbar slot in.
        guard = new SalvageGuard();
        var keyed = new SalvageGuard.Click(5, 12, 3, "SWAP", SalvageGuard.Origin.OWN, false, null, jade, null);
        var otherKey = new SalvageGuard.Click(5, 12, 4, "SWAP", SalvageGuard.Origin.OWN, false, null, jade, null);
        assertEquals("a hotbar key over the menu is refused", WARN_KEY, guard.check(keyed, 1000, t).verdict());
        for (long later : new long[] { 250, 500, 1_000, 2_900 }) {
            assertEquals("and again " + later + " ms later", BLOCK, guard.check(keyed, 1000, t + later).verdict());
        }
        assertEquals("another key in that time is another turret, with its own warning", WARN_KEY,
                guard.check(otherKey, 1000, t + 2_950).verdict());
        guard = new SalvageGuard();
        guard.check(keyed, 1000, t);
        assertEquals("but right after the first warning it is stopped quietly", BLOCK,
                guard.check(otherKey, 1000, t + 100).verdict());
        assertEquals("and warns for itself a moment later", WARN_KEY, guard.check(otherKey, 1000, t + 200).verdict());
        assertEquals("a hotbar key over your own inventory only shuffles it", PASS, new SalvageGuard().check(
                new SalvageGuard.Click(5, 60, 3, "SWAP", SalvageGuard.Origin.OWN, true, small, jade, null), 1000, t).verdict());
        assertEquals("the turret on a key only counts for a key press", PASS, new SalvageGuard().check(
                new SalvageGuard.Click(5, 12, 3, "PICKUP", SalvageGuard.Origin.OWN, false, null, jade, null), 1000, t).verdict());

        // A double click gathers the twins of what is on the cursor.
        assertEquals("not with a big turret on the cursor", BLOCK, new SalvageGuard().check(
                new SalvageGuard.Click(5, 60, 0, "PICKUP_ALL", SalvageGuard.Origin.GAME, true, null, null, jade), 1000, t).verdict());
        assertEquals("a small one gathers as usual", PASS, new SalvageGuard().check(
                new SalvageGuard.Click(5, 60, 0, "PICKUP_ALL", SalvageGuard.Origin.GAME, true, null, null, small), 1000, t).verdict());
        // With something on the cursor, a quick second click on the turret arrives as a gathering.
        guard = new SalvageGuard();
        salvage(guard, 60, "PICKUP", jade, t);
        assertEquals("a gathering that is the player's own click passes", PASS, guard.check(
                new SalvageGuard.Click(5, 60, 0, "PICKUP_ALL", SalvageGuard.Origin.OWN, true, null, null, null), 1000, t + 200).verdict());
        assertEquals("and the wait goes on", CONFIRMED, salvage(guard, 60, "PICKUP", jade, t + 600));

        // A turret whose size could not be read takes two clicks like a big one.
        guard = new SalvageGuard();
        assertEquals("unreadable is stopped first", WARN, salvage(guard, 60, "QUICK_MOVE", reworded, t));
        assertEquals("and moves on the second click", CONFIRMED, salvage(guard, 60, "QUICK_MOVE", reworded, t + 400));

        assertEquals("the chat line",
                "[MineRefine] Jade Turret is size 1,800, above your salvage warning of 1,000. "
                        + "Click it again within 3 seconds to move it.",
                SalvageGuard.warning(jade, 1000, false));
        assertEquals("the chat line for a key",
                "[MineRefine] Jade Turret is size 1,800, above your salvage warning of 1,000. "
                        + "Keys and shortcuts do not move it here: click it twice with the mouse.",
                SalvageGuard.warning(jade, 1000, true));
        assertEquals("the chat line for a size that could not be read",
                "[MineRefine] Sponge Turret looks like a turret but its size could not be read. "
                        + "Click it again within 3 seconds to move it.",
                SalvageGuard.warning(reworded, 1000, false));
        assertEquals("a size with a fraction keeps it",
                "[MineRefine] Rust Turret is size 1,000.04, above your salvage warning of 1,000. "
                        + "Click it again within 3 seconds to move it.",
                SalvageGuard.warning(new TurretItem.Turret("Rust Turret", 1000.04, 0), 1000, false));
    }

    // ------------------------------------------------------------- helpers

    private static void catalogUnderstandsServerSpelling() {
        MineCatalog catalog = new MineCatalog(List.of(
                mine("Rusty", "Trials", "pickaxe"),
                mine("Pine Tree", "Arctic", "axe"),
                mine("Pale Tree", "Arctic", "axe"),
                mine("Björn Gear", "Arctic", "pickaxe"),
                mine("Gear", "Trials", "pickaxe")));

        // As seen in game: the spreadsheet says Rusty, the gear says "[Rust Pickaxe]".
        assertEquals("gear spelling resolves", "Rusty",
                catalog.detectFrom("[Rust Pickaxe] [II]").orElseThrow().name());
        assertEquals("spreadsheet spelling still works", "Rusty",
                catalog.detectFrom("Rusty").orElseThrow().name());
        assertEquals("Pine is Pine Tree", "Pine Tree",
                catalog.detectFrom("[Pine Sword] [III]").orElseThrow().name());
        assertEquals("Pale Wood is Pale Tree", "Pale Tree",
                catalog.detectFrom("[Pale Wood Helmet] [I]").orElseThrow().name());
        assertEquals("prices are looked up under the gear spelling", "Rust", catalog.serverName("Rusty"));
        assertEquals("for every renamed mine", "Pale Wood", catalog.serverName("Pale Tree"));
        assertEquals("accents ignored", "Björn Gear",
                catalog.detectFrom("Bjorn Gear").orElseThrow().name());
    }

    private static void detectorFallsBackToItems() {
        MineCatalog catalog = new MineCatalog(List.of(
                mine("Debris", "Ruins", "shovel"),
                mine("Marrow", "Ruins", "pickaxe")));

        var fromHeld = MineDetector.detect(catalog, Optional.empty(),
                Optional.of("Debris"), Optional.of("Marrow"));
        assertEquals("held item used when nothing is being mined", "Debris",
                fromHeld.mine().orElseThrow().name());
        assertEquals("held item source", MineDetector.Source.HELD_ITEM, fromHeld.source());

        var fromShop = MineDetector.detect(catalog, Optional.empty(), Optional.empty(), Optional.of("Marrow"));
        assertEquals("shop used last", MineDetector.Source.SHOP, fromShop.source());

        var unpriced = MineDetector.detect(catalog, Optional.empty(), Optional.of("Nether Quartz"),
                Optional.empty());
        assertEquals("unpriced mine still named", "Nether Quartz",
                unpriced.mine().orElseThrow().name());

        List<HudModel.Line> lines = HudModel.minePanel(unpriced.mine(), Optional.empty(),
                HudModel.Options.defaults());
        String rendered = String.join("\n", lines.stream().map(HudModel.Line::text).toList());
        assertTrue("unpriced mine says so", rendered.contains("no prices yet, open this mine's shop"));
        assertTrue("unpriced mine shows no zero costs", !rendered.contains("Sword"));

        var mined = MineDetector.detect(catalog, Optional.of("Marrow"),
                Optional.of("Debris"), Optional.of("Debris"));
        assertEquals("the block being mined beats the held item and the shop", "Marrow",
                mined.mine().orElseThrow().name());
        assertEquals("mining source", MineDetector.Source.MINING, mined.source());

        assertEquals("shop mine is the majority", "Marrow",
                MineDetector.mostCommon(List.of("Marrow", "Debris", "Marrow", "Marrow")).orElseThrow());
        assertTrue("empty shop has no mine", MineDetector.mostCommon(List.of()).isEmpty());

        assertTrue("nothing anywhere is not found",
                !MineDetector.detect(catalog, Optional.empty(), Optional.empty(), Optional.empty()).found());

        // At Marrow, mining bone blocks the mod has never placed, holding a Suspicious Sand tool.
        MineCatalog ruins = new MineCatalog(List.of(
                mine("Rubble", "Ruins", "pickaxe"),
                mine("Suspicious Sand", "Ruins", "shovel"),
                mine("Marrow", "Ruins", "pickaxe")));
        var ruledOut = java.util.Set.of("Rubble", "Suspicious Sand");
        var atMarrow = MineDetector.detect(ruins, Optional.empty(), Optional.of("Suspicious Sand"),
                Optional.of("Marrow"), ruledOut);
        assertEquals("a mine whose block is known is not the unknown one", "Marrow",
                atMarrow.mine().orElseThrow().name());
        assertTrue("nothing left means unknown, not a stale guess",
                !MineDetector.detect(ruins, Optional.empty(), Optional.of("Suspicious Sand"),
                        Optional.of("Rubble"), ruledOut).found());

        MiningBlocks blocks = new MiningBlocks();
        blocks.teach("block/suspicious_sand", "Suspicious Sand");
        Map<String, Long> balances = new LinkedHashMap<>();
        balances.put("Suspicious Sand", 5_690_000_000L);   // has a block: cannot be this one
        balances.put("Marrow", 5_700_000_000L);            // read from the Marrow shop earlier
        balances.put("Rubble", 919_000_000L);
        assertTrue("an unknown block just above one known balance is learned",
                blocks.inferFromBalances("block/bone_block", 5_710_000_000L, balances));
        assertEquals("as that mine, spelt as a guess", "marrow",
                blocks.lookup("block/bone_block", ruins).orElseThrow().mine());
        Map<String, Long> close = new LinkedHashMap<>();
        close.put("Marrow", 5_700_000_000L);
        close.put("Ceramic", 5_650_000_000L);
        assertTrue("two that fit teach nothing",
                !new MiningBlocks().inferFromBalances("block/bone_block", 5_710_000_000L, close));
        assertTrue("far above any balance teaches nothing",
                !new MiningBlocks().inferFromBalances("block/bone_block", 9_000_000_000L, Map.of("Marrow", 5_700_000_000L)));
        assertTrue("well below a balance is not that resource being mined",
                !new MiningBlocks().inferFromBalances("block/bone_block", 5_000_000_000L, Map.of("Marrow", 5_700_000_000L)));

        // Arrived at Debris from Sniffer Egg, wrong tool, opened the Debris shop: as seen in game.
        assertEquals("a shop opened after the last mined block wins", Optional.empty(),
                MineDetector.stillMining(Optional.of("Sniffer Egg"), 100_000L, 160_000L));
        assertEquals("mining again takes over", Optional.of("Debris"),
                MineDetector.stillMining(Optional.of("Debris"), 200_000L, 160_000L));
        var atDebris = MineDetector.detect(new MineCatalog(List.of(
                        mine("Sniffer Egg", "Ruins", "pickaxe"), mine("Debris", "Ruins", "shovel"))),
                MineDetector.stillMining(Optional.of("Sniffer Egg"), 100_000L, 160_000L),
                Optional.empty(), Optional.of("Debris"));
        assertEquals("so the panel shows the new mine", "Debris", atDebris.mine().orElseThrow().name());

        // Leaving Scaffold (an axe mine, wood arrives as items) for Sniffer Egg.
        MiningBlocks learnedBlocks = new MiningBlocks();
        learnedBlocks.teach("block/green_glazed_terracotta", "Sniffer Egg");
        assertTrue("a leftover log pickup does not relabel a known block",
                !learnedBlocks.teach("block/green_glazed_terracotta", "Scaffold"));
        assertEquals("still Sniffer Egg", "Sniffer Egg",
                learnedBlocks.learned().get("block/green_glazed_terracotta"));
        assertTrue("a pickup while mining names the mine, known block or not",
                ResourcePickups.namesTheMine(10_000L, 9_500L, 3_000L));
        assertTrue("a pickup long after the last block does not",
                !ResourcePickups.namesTheMine(20_000L, 9_500L, 3_000L));

        // Woodland Copper and Rust show the same icon. Seen in game, October 2026: mining Woodland
        // Copper showed Rust after the icon had been filed under Rust.
        MineCatalog woodsAndTrials = new MineCatalog(List.of(
                mine("Woodland Copper", "Woodland", "pickaxe"), mine("Rusty", "Trials", "pickaxe")));
        String copperOre = "block/deepslate_copper_ore";
        assertEquals("the resource picked up under the icon wins", Optional.of("Woodland Copper"),
                MineDetector.minedMine(Optional.of("Rust"), Optional.of("Woodland Copper")));
        assertEquals("without one the icon still names it", Optional.of("Rust"),
                MineDetector.minedMine(Optional.of("Rust"), Optional.empty()));

        MiningBlocks sharedIcon = new MiningBlocks();
        sharedIcon.teach(copperOre, "Woodland Copper");
        assertTrue("one other pickup is not enough",
                !sharedIcon.onPickup(copperOre, "Rust", woodsAndTrials, 0L));
        assertTrue("nor a quick handful, like leftover logs",
                !sharedIcon.onPickup(copperOre, "Rust", woodsAndTrials, 1_000L)
                        && !sharedIcon.onPickup(copperOre, "Rust", woodsAndTrials, 2_000L));
        assertTrue("still Woodland Copper's", !sharedIcon.isShared(copperOre));
        assertTrue("disagreeing for twenty seconds marks it shared",
                sharedIcon.onPickup(copperOre, "Rust", woodsAndTrials, 21_000L));
        assertTrue("so it names no mine by itself",
                sharedIcon.lookup(copperOre, woodsAndTrials).isEmpty());
        assertTrue("and no shop visit or pickup files it under one mine again",
                !sharedIcon.teach(copperOre, "Woodland Copper") && !sharedIcon.learned().containsKey(copperOre));
        assertTrue("an agreeing pickup resets the count",
                resetsOnAgreement(woodsAndTrials, copperOre));
        MiningBlocks restoredShared = new MiningBlocks();
        restoredShared.importShared(sharedIcon.shared());
        restoredShared.importLearned(Map.of(copperOre, "Rust"));
        assertTrue("shared survives a restart, over an old learned entry",
                restoredShared.lookup(copperOre, woodsAndTrials).isEmpty());
        assertTrue("forget clears it", restoredShared.forget(copperOre) && !restoredShared.isShared(copperOre));

        // As played, no pickups at all: Copper shop, mine; Rust shop, mine; back to Woodland Copper.
        MiningBlocks played = new MiningBlocks();
        played.onShopBalance("Woodland Copper", 2_000_000_000L, 0L);
        played.onMining(copperOre, 2_010_000_000L, 10_000L);
        assertEquals("the Copper shop teaches the icon", "Woodland Copper", played.learned().get(copperOre));
        played.onShopBalance("Rust", 700_000_000L, 300_000L);
        played.onMining(copperOre, 701_000_000L, 310_000L);
        assertTrue("the Rust shop no longer takes it over: shared by both",
                played.isShared(copperOre) && played.shared().get(copperOre).size() == 2);
        Map<String, Long> bothKnown = Map.of("woodland copper", 2_010_000_000L, "rust", 701_000_000L);
        assertEquals("back at Woodland Copper its balance decides", Optional.of("Woodland Copper"),
                played.sharedByBalance(copperOre, 2_020_000_000L, bothKnown, woodsAndTrials));
        assertEquals("and at Rust, Rust", Optional.of("Rust"),
                played.sharedByBalance(copperOre, 702_000_000L, bothKnown, woodsAndTrials));
        assertTrue("a total matching neither is not guessed from balances",
                played.sharedByBalance(copperOre, 50_000L, bothKnown, woodsAndTrials).isEmpty());
        assertEquals("with no balance known the tool in hand hints", Optional.of("Woodland Copper"),
                played.sharedByHint(copperOre, Optional.of("Woodland Copper"), Optional.of("Rust"), woodsAndTrials));
        assertEquals("then the mine last mined", Optional.of("Rust"),
                played.sharedByHint(copperOre, Optional.of("Zircon"), Optional.of("Rust"), woodsAndTrials));

        // Built in, so it works before either shop is opened, over an old entry saying Rust.
        MiningBlocks fresh = new MiningBlocks();
        fresh.importShared(MiningBlocks.KNOWN_SHARED);
        fresh.importLearned(Map.of(copperOre, "Rust"));
        assertTrue("deepslate copper ore is known shared", fresh.isShared(copperOre)
                && fresh.lookup(copperOre, woodsAndTrials).isEmpty());

        // The icon's total was filed under the wrong mine: the pickup puts that balance back.
        minerefinehud.progress.ResourceBalances wallet = new minerefinehud.progress.ResourceBalances();
        wallet.update("Woodland Copper", 500L, 0L);
        var before = wallet.get("Woodland Copper");
        wallet.update("Woodland Copper", 9_000L, 1_000L);
        wallet.restore("Woodland Copper", before);
        assertEquals("misfiled reading undone", 500L, wallet.get("Woodland Copper").orElseThrow().amount());
        wallet.update("Rust", 9_000L, 1_000L);
        wallet.restore("Rust", Optional.empty());
        assertTrue("a currency that held nothing goes back to nothing", wallet.get("Rust").isEmpty());

        // Boss gear is sold under a short name; its spreadsheet totals are still found.
        Map<String, Long> fragments = new LinkedHashMap<>();
        fragments.put("sword", 40L);
        Map<String, Long> pieces = new LinkedHashMap<>();
        pieces.put("chestplate", 40L);
        MineCatalog bosses = new MineCatalog(List.of(
                mine("Chamber", "Trials", "pickaxe"),
                new Mine("boss-trials-brass-colossus", "boss", "Trials", "Brass Colossus", fragments, pieces),
                new Mine("boss-ruins-angry-archaeologist", "boss", "Ruins", "Angry Archaeologist", fragments, pieces),
                new Mine("boss-ocean-guardian", "boss", "Ocean", "Guardian o' Toole", fragments, pieces)));
        assertEquals("boss by its full name", java.util.OptionalLong.of(40L), bosses.pieceTotal("Brass Colossus", "chestplate"));
        assertEquals("boss by the end of its name", java.util.OptionalLong.of(40L), bosses.pieceTotal("Archaeologist", "sword"));
        assertEquals("boss by the start of its name", java.util.OptionalLong.of(40L), bosses.pieceTotal("Guardian o'", "chestplate"));
        assertTrue("a boss is never detected as a mine",
                !MineDetector.detect(bosses, Optional.empty(), Optional.of("Brass Colossus"), Optional.empty())
                        .mine().map(m -> m.isBoss()).orElse(false));
    }

    private static void hudSplitsIntoPanels() {
        BossTracker tracker = new BossTracker();
        tracker.onSlain("Angry Archaeologist", 0L);
        Optional<Mine> debris = Optional.of(mine("Debris", "Ruins", "shovel"));
        var options = HudModel.Options.defaults();

        List<HudModel.Line> minePart = HudModel.minePanel(debris, Optional.empty(), options);
        List<HudModel.Line> bossPart = HudModel.bossPanel(tracker.views(1_000L), options);
        List<HudModel.Line> whole = HudModel.build(debris, tracker.views(1_000L), options, 1_000L);

        assertTrue("mine panel has no bosses",
                minePart.stream().noneMatch(l -> l.text().contains("Archaeologist")));
        assertTrue("boss panel has no mine", bossPart.stream().noneMatch(l -> l.text().contains("Debris")));
        assertEquals("combined is both plus one separator",
                minePart.size() + bossPart.size() + 1, whole.size());
        assertTrue("no boss panel before any boss is seen",
                HudModel.bossPanel(List.of(), options).isEmpty());
    }

    private static void resourcePickupsNameTheMine() {
        MineCatalog catalog = new MineCatalog(List.of(
                mine("Zircon", "Ruins", "pickaxe"),
                mine("Rubble", "Ruins", "pickaxe"),
                mine("Pine Tree", "Arctic", "axe"),
                mine("Debris", "Ruins", "shovel")));
        List<String> tag = List.of("RUINBOUND");

        assertEquals("plain resource", "Zircon",
                ResourcePickups.resourceName("Zircon", tag, catalog).orElseThrow());
        assertEquals("compressed", "Zircon",
                ResourcePickups.resourceName("Compressed Zircon", tag, catalog).orElseThrow());
        assertEquals("very compressed", "Zircon",
                ResourcePickups.resourceName("Very Compressed Zircon", tag, catalog).orElseThrow());
        assertEquals("server spelling kept", "Rubble",
                ResourcePickups.resourceName("Rubble", List.of(), catalog).orElseThrow());
        assertEquals("the resource's own name, which is the shop's currency", "Pine Tree",
                ResourcePickups.resourceName("Compressed Pine Tree", List.of(), catalog).orElseThrow());
        assertEquals("unlisted mine recognised by its world tag", "Netherrack",
                ResourcePickups.resourceName("Netherrack", List.of("NETHERBOUND"), catalog).orElseThrow());

        assertTrue("gear named after the mine is not the resource",
                ResourcePickups.resourceName("[Zircon Pickaxe] [II]", List.of("RUINBOUND PICKAXE"), catalog)
                        .isEmpty());
        assertTrue("special tool is not a resource",
                ResourcePickups.resourceName("Khan's Spoil 3[item/book@items]", List.of("5✪ 5✪"), catalog)
                        .isEmpty());
        assertTrue("an unknown name without a world tag is not a resource",
                ResourcePickups.resourceName("Cobblestone", List.of(), catalog).isEmpty());

        ResourcePickups pickups = new ResourcePickups();
        List<ResourcePickups.Item> start = List.of(
                new ResourcePickups.Item("Zircon", tag, 10),
                new ResourcePickups.Item("Debris", tag, 40));
        assertTrue("first scan only records", pickups.observe(start, catalog).isEmpty());

        List<ResourcePickups.Item> mined = List.of(
                new ResourcePickups.Item("Zircon", tag, 13),
                new ResourcePickups.Item("Debris", tag, 40));
        assertEquals("the resource that went up is the mine", "Zircon",
                pickups.observe(mined, catalog).orElseThrow());

        assertTrue("owning without gaining says nothing", pickups.observe(mined, catalog).isEmpty());

        List<ResourcePickups.Item> compressed = List.of(
                new ResourcePickups.Item("Compressed Zircon", tag, 1),
                new ResourcePickups.Item("Debris", tag, 40));
        assertTrue("compressing is not mining", pickups.observe(compressed, catalog).isEmpty());

        List<ResourcePickups.Item> newMine = List.of(
                new ResourcePickups.Item("Compressed Zircon", tag, 1),
                new ResourcePickups.Item("Debris", tag, 40),
                new ResourcePickups.Item("Rubble", tag, 5));
        assertEquals("a resource appearing for the first time counts", "Rubble",
                pickups.observe(newMine, catalog).orElseThrow());

        pickups.reset();
        assertTrue("after a relog the first scan only records again",
                pickups.observe(start, catalog).isEmpty());

        // Seen in game, October 2026: "◆ Very Compressed Rust", lore "4,096 RUST" and "TRIALBOUND".
        MineCatalog trials = new MineCatalog(List.of(
                mine("Rusty", "Trials", "pickaxe"), mine("Woodland Copper", "Woodland", "pickaxe")));
        List<String> trialbound = List.of("4,096 RUST", "TRIALBOUND");
        assertEquals("the glyph and the compression are stripped", "Rust",
                ResourcePickups.resourceName("◆ Very Compressed Rust", trialbound, trials).orElseThrow());
        assertEquals("plain compressed Woodland Copper", "Woodland Copper",
                ResourcePickups.resourceName("◆ Compressed Woodland Copper", List.of("WOODBOUND"), trials)
                        .orElseThrow());

        ResourcePickups atRust = new ResourcePickups();
        atRust.observe(List.of(new ResourcePickups.Item("◆ Compressed Rust", trialbound, 63),
                new ResourcePickups.Item("◆ Compressed Woodland Copper", trialbound, 5)), trials);
        assertEquals("a compressed Rust coming in is Rust", "Rust",
                atRust.observe(List.of(new ResourcePickups.Item("◆ Compressed Rust", trialbound, 64),
                        new ResourcePickups.Item("◆ Compressed Woodland Copper", trialbound, 5)), trials)
                        .orElseThrow());
        assertTrue("the server merging 64 into one Very Compressed is not a pickup",
                atRust.observe(List.of(new ResourcePickups.Item("◆ Very Compressed Rust", trialbound, 1),
                        new ResourcePickups.Item("◆ Compressed Woodland Copper", trialbound, 5)), trials)
                        .isEmpty());
        assertEquals("the next one after the merge counts again", "Rust",
                atRust.observe(List.of(new ResourcePickups.Item("◆ Very Compressed Rust", trialbound, 1),
                        new ResourcePickups.Item("◆ Compressed Rust", trialbound, 1),
                        new ResourcePickups.Item("◆ Compressed Woodland Copper", trialbound, 5)), trials)
                        .orElseThrow());
    }

    private static Mine mine(String name, String world, String toolKey) {
        Map<String, Long> items = new LinkedHashMap<>();
        items.put("sword", 30_530_000_000L);
        items.put(toolKey, 28_050_000_000L);
        items.put("armor", 100_820_000_000L);
        items.put("charm", 15_700_000_000L);
        return new Mine("mine-" + name.toLowerCase().replace(' ', '-'), "mine", world, name,
                items, null);
    }

    private static void check(String what, Optional<BossMessageParser.Event> actual,
                              BossMessageParser.Kind kind, String name) {
        if (actual.isEmpty()) {
            fail(what, kind + " " + name, "nothing matched");
            return;
        }
        BossMessageParser.Event e = actual.get();
        if (e.kind() == kind && e.bossName().equals(name)) {
            pass(what);
        } else {
            fail(what, kind + " " + name, e.kind() + " " + e.bossName());
        }
    }

    private static void assertEquals(String what, Object expected, Object actual) {
        if (expected.equals(actual)) {
            pass(what);
        } else {
            fail(what, String.valueOf(expected), String.valueOf(actual));
        }
    }

    private static void assertTrue(String what, boolean condition) {
        if (condition) {
            pass(what);
        } else {
            fail(what, "true", "false");
        }
    }

    private static void pass(String what) {
        passed++;
        System.out.println("  ok   " + what);
    }

    private static void fail(String what, String expected, String actual) {
        failed++;
        System.out.println("  FAIL " + what + "  expected <" + expected + "> got <" + actual + ">");
    }

    /** Two other-mine pickups, then one that agrees, then two more: never shared. */
    private static boolean resetsOnAgreement(MineCatalog catalog, String sprite) {
        MiningBlocks b = new MiningBlocks();
        b.teach(sprite, "Woodland Copper");
        b.onPickup(sprite, "Rust", catalog, 0L);
        b.onPickup(sprite, "Rust", catalog, 10_000L);
        b.onPickup(sprite, "Woodland Copper", catalog, 15_000L);
        b.onPickup(sprite, "Rust", catalog, 25_000L);
        b.onPickup(sprite, "Rust", catalog, 30_000L);
        return !b.isShared(sprite);
    }

    /** No shop opened at all: Woodland and Trials are placed by mining their other mines. */
    private static void sharedIconDecidedByWhereYouStand() {
        MineCatalog catalog = new MineCatalog(List.of(
                mine("Woodland Copper", "Woodland", "pickaxe"), mine("Podzol", "Woodland", "shovel"),
                mine("Rusty", "Trials", "pickaxe"), mine("Lodestone", "Trials", "pickaxe")));
        List<String> both = List.of("Woodland Copper", "Rust");
        minerefinehud.mine.MineSpots spots = new minerefinehud.mine.MineSpots();
        assertTrue("nothing known: no guess", spots.nearest(both,
                new minerefinehud.mine.MineSpots.Spot("minecraft:overworld", 0, 0), catalog).isEmpty());

        // Same dimension, areas apart.
        assertTrue("mining Podzol places Woodland",
                spots.record("Podzol", new minerefinehud.mine.MineSpots.Spot("minecraft:overworld", 1000, 1000)));
        spots.record("Lodestone", new minerefinehud.mine.MineSpots.Spot("minecraft:overworld", -2000, 500));
        assertEquals("by Podzol, the copper ore is Woodland Copper", Optional.of("Woodland Copper"),
                spots.nearest(both, new minerefinehud.mine.MineSpots.Spot("minecraft:overworld", 1080, 950), catalog));
        assertEquals("by Lodestone, Rust", Optional.of("Rust"),
                spots.nearest(both, new minerefinehud.mine.MineSpots.Spot("minecraft:overworld", -1950, 520), catalog));
        assertTrue("far from both: no guess", spots.nearest(both,
                new minerefinehud.mine.MineSpots.Spot("minecraft:overworld", 5000, 5000), catalog).isEmpty());
        assertTrue("halfway: no guess", spots.nearest(both,
                new minerefinehud.mine.MineSpots.Spot("minecraft:overworld", -500, 750), catalog).isEmpty());

        // Areas as separate dimensions.
        minerefinehud.mine.MineSpots worlds = new minerefinehud.mine.MineSpots();
        worlds.record("Podzol", new minerefinehud.mine.MineSpots.Spot("server:woodland", 0, 0));
        worlds.record("Lodestone", new minerefinehud.mine.MineSpots.Spot("server:trials", 0, 0));
        assertEquals("the dimension alone decides", Optional.of("Rust"),
                worlds.nearest(both, new minerefinehud.mine.MineSpots.Spot("server:trials", 10, 10), catalog));

        // A mine's own spot wins over its world's, but only inside its world's area: one in
        // another area was recorded while another mine's block was taken for it.
        worlds.record("Woodland Copper", new minerefinehud.mine.MineSpots.Spot("server:trials", 300, 0));
        assertEquals("own spot in another world's area does not count", Optional.of("Rust"),
                worlds.nearest(both, new minerefinehud.mine.MineSpots.Spot("server:trials", 290, 0), catalog));
        worlds.record("Woodland Copper", new minerefinehud.mine.MineSpots.Spot("server:woodland", 300, 0));
        assertEquals("own spot counts", Optional.of("Woodland Copper"),
                worlds.nearest(List.of("Woodland Copper", "Podzol"),
                        new minerefinehud.mine.MineSpots.Spot("server:woodland", 290, 0), catalog));
        assertTrue("small moves are not saved", !worlds.record("Podzol",
                new minerefinehud.mine.MineSpots.Spot("server:woodland", 5, 5)));

        minerefinehud.mine.MineSpots restored = new minerefinehud.mine.MineSpots();
        restored.importAll(spots.export());
        assertEquals("survives a restart", Optional.of("Woodland Copper"),
                restored.nearest(both, new minerefinehud.mine.MineSpots.Spot("minecraft:overworld", 1080, 950), catalog));
    }

    /**
     * As seen in game, October 2026, from the player's saved data: the new area's first mine,
     * Shale, showed correctly from its shop, then "wood" from the first block mined. Shale's icon
     * had been guessed as Wood (its first total sat just above the Wood balance), the Shale shop
     * then made the icon shared by both, and the guess had placed Wood right at Shale, so where
     * the player stood picked Wood every block.
     */
    private static void shaleIsNotWood() {
        MineCatalog catalog = new MineCatalog(List.of(mine("Wood", "Starter", "axe")));
        String icon = "block/cut_red_sandstone";
        var atShale = new minerefinehud.mine.MineSpots.Spot("minecraft:minerefine", 55010, 55020);

        // The saved data as it was: the old code turns it into Wood here.
        minerefinehud.mine.MineSpots spots = new minerefinehud.mine.MineSpots();
        spots.importAll(Map.of("wood", new minerefinehud.mine.MineSpots.Spot("minecraft:minerefine",
                55001.6, 55029.7)));
        assertTrue("a mine never placed may be right here: no answer from spots",
                spots.nearest(List.of("wood", "Shale"), atShale, catalog).isEmpty());

        MiningBlocks saved = new MiningBlocks();
        var dropped = saved.importShared(Map.of(icon, List.of("wood", "Shale"),
                "block/deepslate_copper_ore", List.of("Woodland Copper", "Rust")));
        assertEquals("the guess is dropped on load", java.util.Set.of("wood"), dropped);
        saved.importLearned(Map.of(icon, "wood"));
        assertEquals("and the icon is Shale's again", Optional.of("Shale"),
                saved.lookup(icon, catalog).map(MiningBlocks.Match::mine));
        assertTrue("two proven mines stay shared", saved.isShared("block/deepslate_copper_ore"));
        assertTrue("its spot is forgotten", spots.forget("wood") && spots.size() == 0);
        MiningBlocks onlyGuesses = new MiningBlocks();
        assertTrue("guesses with nothing proven stay as they were",
                onlyGuesses.importShared(Map.of(icon, List.of("wood", "stone"))).isEmpty()
                        && onlyGuesses.isShared(icon));

        // How it started, played again: Shale's first block, the Wood balance close by.
        MiningBlocks played = new MiningBlocks();
        Map<String, Long> wallet = Map.of("wood", 59_000_000L, "tuff", 259_260_416L);
        assertTrue("over 3% above a balance is not that mine's first block",
                !played.inferFromBalances(icon, 60_900_000L, wallet));
        assertTrue("a mine placed far from here is not guessed",
                !played.inferFromBalances(icon, 59_100_000L, wallet, m -> m.equals("wood")));
        assertTrue("otherwise it still is", played.inferFromBalances(icon, 59_100_000L, wallet));
        assertTrue("filed as a guess", MiningBlocks.isGuess(played.learned().get(icon))
                && !MiningBlocks.isGuess("Shale") && !MiningBlocks.isGuess("123"));
        assertTrue("fragments are no mine's balance", !new MiningBlocks().inferFromBalances(icon, 12L,
                Map.of("warden fragment", 12L)));
        played.onShopBalance("Shale", 59_150_000L, 0L);
        played.onMining(icon, 59_200_000L, 1_000L);
        assertTrue("the Shale shop replaces the guess instead of sharing with it",
                !played.isShared(icon) && "Shale".equals(played.learned().get(icon)));
        MiningBlocks proven = new MiningBlocks();
        proven.onShopBalance("Shale", 59_150_000L, 0L);
        proven.onMining(icon, 59_200_000L, 1_000L);
        proven.onShopBalance("Rust", 700_000_000L, 300_000L);
        proven.onMining(icon, 701_000_000L, 310_000L);
        assertTrue("two shops still share an icon", proven.isShared(icon));
        MiningBlocks sharedGuess = new MiningBlocks();
        sharedGuess.markShared(icon, List.of("wood", "stone"));
        sharedGuess.onShopBalance("Shale", 59_150_000L, 0L);
        sharedGuess.onMining(icon, 59_200_000L, 1_000L);
        assertEquals("a shop proving one mine of a guessed shared icon takes it", "Shale",
                sharedGuess.learned().get(icon));
        MiningBlocks pickedUp = new MiningBlocks();
        pickedUp.inferFromBalances(icon, 59_100_000L, wallet);
        for (long t : new long[] {0L, 10_000L, 21_000L}) {
            pickedUp.onPickup(icon, "Shale", catalog, t);
        }
        assertEquals("Shale picked up under a guessed icon for twenty seconds takes it", "Shale",
                pickedUp.learned().get(icon));

        minerefinehud.mine.MineSpots placed = new minerefinehud.mine.MineSpots();
        placed.record("Wood", new minerefinehud.mine.MineSpots.Spot("minecraft:minerefine", 0, 0));
        assertTrue("far from Wood's spot is elsewhere", placed.elsewhere("wood", atShale)
                && !placed.elsewhere("wood", new minerefinehud.mine.MineSpots.Spot("minecraft:minerefine", 10, 10))
                && !placed.elsewhere("Shale", atShale));
    }

    /**
     * As seen in game, November 2026, from the player's saved data: in the Sift every block but
     * Shale's was read as a mine from another world. The Sift reuses older mines' icons, an icon
     * filed under one mine named it anywhere, and a mine's spot followed its icon: Crystalite's
     * moved into the Sift (item/diamond) and Amethyst's too (Charoite mines amethyst blocks).
     */
    private static void siftMinesAreNotOtherWorlds() {
        MineCatalog catalog = new MineCatalog(List.of(
                mine("Frost", "Darkwater Palace", "pickaxe"), mine("Slush", "Darkwater Palace", "pickaxe"),
                mine("Crystalite", "Darkwater Palace", "pickaxe"), mine("Silt", "Darkwater Palace", "pickaxe"),
                mine("Endstone", "End", "pickaxe"), mine("Purpur", "End", "pickaxe"),
                mine("Amethyst", "End", "pickaxe"), mine("Shulker", "End", "pickaxe"),
                mine("Granite", "Aether", "pickaxe"), mine("Diorite", "Aether", "pickaxe"),
                mine("Aethermud", "Aether", "shovel"),
                mine("Ruby", "Sculk", "pickaxe"), mine("Onyx", "Sculk", "pickaxe"),
                mine("Blackstone", "Sculk", "pickaxe")));
        String dim = "minecraft:minerefine";
        var sift = new minerefinehud.mine.MineSpots.Spot(dim, 55010, 55020);
        minerefinehud.mine.MineSpots spots = new minerefinehud.mine.MineSpots();
        Map<String, minerefinehud.mine.MineSpots.Spot> saved = new LinkedHashMap<>();
        saved.put("frost", new minerefinehud.mine.MineSpots.Spot(dim, 4742, -41));
        saved.put("slush", new minerefinehud.mine.MineSpots.Spot(dim, 4948, 103));
        saved.put("silt", new minerefinehud.mine.MineSpots.Spot(dim, 4870, -166));
        saved.put("crystalite", new minerefinehud.mine.MineSpots.Spot(dim, 55000.5, 55000.5));
        saved.put("endstone", new minerefinehud.mine.MineSpots.Spot(dim, 10044, 9888));
        saved.put("purpur", new minerefinehud.mine.MineSpots.Spot(dim, 10263, 9847));
        saved.put("shulker", new minerefinehud.mine.MineSpots.Spot(dim, 10045, 10127));
        saved.put("amethyst", new minerefinehud.mine.MineSpots.Spot(dim, 54858, 55054));
        saved.put("granite", new minerefinehud.mine.MineSpots.Spot(dim, 15041, 15027));
        saved.put("aethermud", new minerefinehud.mine.MineSpots.Spot(dim, 14957, 15078));
        saved.put("ruby", new minerefinehud.mine.MineSpots.Spot(dim, 35249, 34971));
        saved.put("onyx", new minerefinehud.mine.MineSpots.Spot(dim, 35178, 35155));
        saved.put("shale", new minerefinehud.mine.MineSpots.Spot(dim, 54977, 55029));
        spots.importAll(saved);

        assertTrue("even before the clean-up, a mine moved into the Sift does not win there",
                spots.nearest(List.of("Crystalite", "Frost", "Granite"), sift, catalog).isEmpty());
        assertEquals("spots outside their own world are dropped on start",
                java.util.Set.of("crystalite", "amethyst"), spots.dropStrays(catalog));
        assertTrue("and nothing else", spots.size() == saved.size() - 2);

        // Every old mine is out of area in the Sift, whichever way it was filed.
        for (String old : List.of("Crystalite", "Frost", "Amethyst", "Aethermud", "Diorite", "Ruby", "Onyx")) {
            assertTrue(old + " is not mined in the Sift", spots.outOfArea(old, sift, catalog));
        }
        assertTrue("a mine of the price data is in area at its own world",
                !spots.outOfArea("Diorite", new minerefinehud.mine.MineSpots.Spot(dim, 15000, 15050), catalog)
                        && !spots.outOfArea("Crystalite", new minerefinehud.mine.MineSpots.Spot(dim, 4800, 0), catalog));
        assertTrue("a new area's mine goes by its own spot", !spots.outOfArea("Shale", sift, catalog)
                && spots.outOfArea("Shale", new minerefinehud.mine.MineSpots.Spot(dim, 4800, 0), catalog)
                && !spots.outOfArea("Thicket", sift, catalog));
        assertTrue("nothing from another world is recorded",
                !spots.record("Aethermud", sift, catalog) && !spots.record("Crystalite", sift, catalog)
                        && spots.record("Thicket", sift, catalog));
        assertTrue("so Thicket is placed in the Sift", !spots.outOfArea("Thicket", sift, catalog)
                && spots.outOfArea("Thicket", new minerefinehud.mine.MineSpots.Spot(dim, 15000, 15050), catalog));
        assertTrue("shared by old mines only: no answer in the Sift",
                spots.nearest(List.of("Crystalite", "Frost", "Granite"), sift, catalog).isEmpty());
        assertEquals("shared with a Sift mine: that one", Optional.of("Thicket"),
                spots.nearest(List.of("Crystalite", "Thicket", "Frost"), sift, catalog));

        // Standing on a mine's own spot beats a mine placed only by its world-mates' spots.
        var atOnyx = new minerefinehud.mine.MineSpots.Spot(dim, 35180, 35150);
        assertEquals("Onyx at Onyx, not Blackstone", Optional.of("Onyx"),
                spots.nearest(List.of("Blackstone", "Ruby", "Onyx"), atOnyx, catalog));
        assertEquals("Frost at Frost, not Crystalite", Optional.of("Frost"),
                spots.nearest(List.of("Crystalite", "Frost"), new minerefinehud.mine.MineSpots.Spot(dim, 4745, -40), catalog));
        assertTrue("away from every own spot a world-mate estimate is no answer",
                spots.nearest(List.of("Crystalite", "Frost"), new minerefinehud.mine.MineSpots.Spot(dim, 4800, 0), catalog).isEmpty());

        // A pickup proves at once that an icon of an old mine is shared with the mine here.
        java.util.function.Predicate<String> notHere = m -> spots.outOfArea(m, sift, catalog);
        MiningBlocks blocks = new MiningBlocks();
        blocks.importLearned(Map.of("block/packed_mud", "Aethermud"));
        assertTrue("one pickup marks it shared", blocks.onPickup("block/packed_mud", "Thicket", catalog, 0L, notHere)
                && blocks.isShared("block/packed_mud"));
        assertEquals("by both", List.of("Aethermud", "Thicket"), blocks.shared().get("block/packed_mud"));
        MiningBlocks named = new MiningBlocks();
        assertTrue("an icon named after an old mine is shared too, not taken over",
                named.onPickup("block/diorite", "Charoite", catalog, 0L, notHere)
                        && named.shared().get("block/diorite").equals(List.of("Diorite", "Charoite")));
        MiningBlocks home = new MiningBlocks();
        home.importLearned(Map.of("block/packed_mud", "Aethermud"));
        assertTrue("in its own world a single pickup still proves nothing",
                !home.onPickup("block/packed_mud", "Thicket", catalog, 0L,
                        m -> spots.outOfArea(m, new minerefinehud.mine.MineSpots.Spot(dim, 14960, 15070), catalog))
                        && !home.isShared("block/packed_mud"));

        // A shop proving a block named after an old mine shares it instead of taking it over.
        MiningBlocks shop = new MiningBlocks();
        shop.nameMinesFrom(() -> catalog);
        shop.onShopBalance("Charoite", 4_000_000_000L, 0L);
        shop.onMining("block/diorite", 4_010_000_000L, 1_000L);
        assertTrue("diorite stays Diorite's in the Aether", shop.isShared("block/diorite")
                && shop.shared().get("block/diorite").containsAll(List.of("Diorite", "Charoite")));
        assertEquals("and the balance check skips an old mine", Optional.of("Charoite"),
                shop.sharedByBalance("block/diorite", 4_020_000_000L,
                        Map.of("Diorite", 4_015_000_000L, "Charoite", 4_000_000_000L), catalog, notHere));
        assertTrue("as does the tool hint", shop.sharedByHint("block/diorite", Optional.of("Diorite"),
                Optional.empty(), catalog, notHere).isEmpty());
    }

    /**
     * As seen in game, November 2026: reading a new Sift mine's shop and then mining it showed no
     * mine for a long while. The shop shows a balance of 0 for a mine not started yet, and 0
     * matches no mining total, so only a later shop visit or a pickup taught the block.
     */
    private static void newMineFromItsShop() {
        MineCatalog catalog = new MineCatalog(List.of(mine("Aethermud", "Aether", "shovel"),
                mine("Granite", "Aether", "pickaxe")));
        java.util.function.Predicate<String> nowhere = m -> false;
        java.util.function.Predicate<String> aetherFar = m -> m.equalsIgnoreCase("Aethermud");

        MiningBlocks blocks = new MiningBlocks();
        blocks.importLearned(Map.of("block/emerald_block", "Jade"));
        blocks.onShopSeen("Nebula", 0L, 0L);
        blocks.onShopSeen("Siftite", 6_870_000_000L, 1_000L);
        assertEquals("the first unknown block after a new mine's shop is that mine's", Optional.of("Nebula"),
                blocks.inferFromNewShop("block/crimson_nylium", 30_000L, catalog, nowhere));
        assertEquals("and stays learned", "Nebula", blocks.learned().get("block/crimson_nylium"));
        assertTrue("only once", blocks.inferFromNewShop("block/stone", 31_000L, catalog, nowhere).isEmpty());

        MiningBlocks known = new MiningBlocks();
        known.importLearned(Map.of("block/emerald_block", "Jade"));
        known.onShopSeen("Nebula", 0L, 0L);
        assertTrue("a block known here is left alone",
                known.inferFromNewShop("block/emerald_block", 1_000L, catalog, nowhere).isEmpty()
                        && "Jade".equals(known.learned().get("block/emerald_block")));

        MiningBlocks late = new MiningBlocks();
        late.onShopSeen("Nebula", 0L, 0L);
        assertTrue("more than two minutes after the shop says nothing",
                late.inferFromNewShop("block/crimson_nylium", 3 * 60_000L, catalog, nowhere).isEmpty());

        MiningBlocks two = new MiningBlocks();
        two.onShopSeen("Nebula", 0L, 0L);
        two.onShopSeen("Comet", 0L, 5_000L);
        assertTrue("two new mines' shops: unclear, nothing learned",
                two.inferFromNewShop("block/crimson_nylium", 10_000L, catalog, nowhere).isEmpty());

        MiningBlocks started = new MiningBlocks();
        started.onShopSeen("Nebula", 0L, 0L);
        started.onShopSeen("Nebula", 2_000_000L, 5_000L);
        assertTrue("a shop showing the mine started is no new mine",
                started.inferFromNewShop("block/crimson_nylium", 10_000L, catalog, nowhere).isEmpty());

        MiningBlocks taken = new MiningBlocks();
        taken.importLearned(Map.of("block/warped_nylium", "Nebula"));
        taken.onShopSeen("Nebula", 0L, 0L);
        assertTrue("a mine with a block already is not given another",
                taken.inferFromNewShop("block/crimson_nylium", 10_000L, catalog, nowhere).isEmpty());

        MiningBlocks old = new MiningBlocks();
        old.importLearned(Map.of("block/packed_mud", "Aethermud"));
        old.onShopSeen("Nebula", 0L, 0L);
        assertEquals("an old area's block is shared with the new mine", Optional.of("Nebula"),
                old.inferFromNewShop("block/packed_mud", 10_000L, catalog, aetherFar));
        assertEquals("by both", List.of("Aethermud", "Nebula"), old.shared().get("block/packed_mud"));
        MiningBlocks oldHere = new MiningBlocks();
        oldHere.importLearned(Map.of("block/packed_mud", "Aethermud"));
        oldHere.onShopSeen("Nebula", 0L, 0L);
        assertTrue("but not in that old mine's own area",
                oldHere.inferFromNewShop("block/packed_mud", 10_000L, catalog, nowhere).isEmpty());
        MiningBlocks byName = new MiningBlocks();
        byName.onShopSeen("Nebula", 0L, 0L);
        assertEquals("a block named after a far mine is shared too", Optional.of("Nebula"),
                byName.inferFromNewShop("block/granite", 10_000L, catalog, m -> m.equalsIgnoreCase("Granite")));
        assertTrue("never taken over", byName.isShared("block/granite")
                && byName.shared().get("block/granite").containsAll(List.of("Granite", "Nebula")));
    }

    /**
     * As seen in game, November 2026, from the player's saved data: mining Siftite, the bar stood
     * still until something was bought. Siftite's block, pink glazed terracotta, had been guessed
     * as "blackstone" (a Sculk mine) long before. In the Sift that guess is rightly ignored, but it
     * also stopped the block being learned from the Siftite balance, so nothing named the mine.
     */
    /** 2026-11-02 reports: Rosewood/Ichor flipping, Jade shown as Blub, "sulfur" at Rosewood. */
    private static void siftMinesHoldTogether() {
        MineCatalog catalog = new MineCatalog(List.of(mine("Blackstone", "Sculk", "pickaxe")));
        String dim = "minecraft:minerefine";
        MineSpots spots = new MineSpots();
        spots.importAll(Map.of("rosewood", new MineSpots.Spot(dim, 54901, 55152),
                "jade", new MineSpots.Spot(dim, 55068, 55198), "blub", new MineSpots.Spot(dim, 55098, 55087)));
        MineSpots.Spot atJade = new MineSpots.Spot(dim, 55070, 55190);
        assertTrue("at Jade, a Blub pickaxe's mine is elsewhere", spots.awayFrom("Blub", atJade, catalog));
        assertTrue("and Jade is right here", spots.near("Jade", atJade, catalog) && !spots.awayFrom("Jade", atJade, catalog));
        assertTrue("a mine with no spot is neither", !spots.awayFrom("Ichor", atJade, catalog) && !spots.near("Ichor", atJade, catalog));
        assertTrue("another dimension is away", spots.awayFrom("Jade", new MineSpots.Spot("minecraft:halloween", 55070, 55190), catalog));

        java.util.function.Predicate<String> none = m -> false;
        assertTrue("a block learned as only Rosewood's ends an Ichor pickup's hold",
                MineDetector.anotherMinesBlock(Optional.of(new MiningBlocks.Match("Rosewood", MiningBlocks.How.LEARNED)),
                        "Ichor", catalog, none));
        assertTrue("a shared block does not",
                !MineDetector.anotherMinesBlock(Optional.of(new MiningBlocks.Match("Rosewood", MiningBlocks.How.SHARED)),
                        "Ichor", catalog, none));
        assertTrue("nor an unknown one", !MineDetector.anotherMinesBlock(Optional.empty(), "Ichor", catalog, none));
        assertTrue("nor a guess", !MineDetector.anotherMinesBlock(
                Optional.of(new MiningBlocks.Match("sulfur", MiningBlocks.How.LEARNED)), "Rosewood", catalog, none));
        assertTrue("nor the pickup's own mine", !MineDetector.anotherMinesBlock(
                Optional.of(new MiningBlocks.Match("Rosewood", MiningBlocks.How.LEARNED)), "rosewood", catalog, none));
        assertTrue("nor a mine of another area", !MineDetector.anotherMinesBlock(
                Optional.of(new MiningBlocks.Match("Blackstone", MiningBlocks.How.BY_NAME)), "Rosewood", catalog,
                m -> m.equalsIgnoreCase("blackstone")));

        MiningBlocks guessed = new MiningBlocks();
        guessed.importLearned(Map.of("block/pink_wool", "sulfur"));
        assertTrue("one Charoite pickup replaces a sulfur guess", guessed.onPickup("block/pink_wool", "Charoite", catalog, 0L, none)
                && "Charoite".equals(guessed.learned().get("block/pink_wool")));
        MiningBlocks proven = new MiningBlocks();
        proven.importLearned(Map.of("block/pink_wool", "Charoite"));
        assertTrue("but one pickup never overturns a proven block",
                !proven.onPickup("block/pink_wool", "Amber", catalog, 0L, none)
                        && "Charoite".equals(proven.learned().get("block/pink_wool")));

        assertTrue("Ichor taken out of a vault is not mined", ResourcePickups.fromMenu(10_000L, 9_000L));
        assertTrue("nor just after closing it", ResourcePickups.fromMenu(10_000L, 8_600L));
        assertTrue("but a while later it is", !ResourcePickups.fromMenu(10_000L, 5_000L));
        assertTrue("and with no menu ever open", !ResourcePickups.fromMenu(10_000L, 0L));
    }

    /**
     * 2026-11-02, the user's own: mining Ichor showed Jade on the armor and Total bars. Their saved
     * Sift spots, and the chat lines of a mining mob from their log.
     */
    private static void ichorIsNotJade() {
        MineCatalog catalog = new MineCatalog(List.of(mine("Jade", "The Sift", "pickaxe"),
                mine("Ichor", "The Sift", "pickaxe"), mine("Rosewood", "The Sift", "pickaxe"),
                mine("Siftite", "The Sift", "pickaxe"), mine("Timber", "Woodland", "axe"),
                mine("Vase", "Woodland", "pickaxe")));
        String dim = "minecraft:minerefine";
        MineSpots spots = new MineSpots();
        spots.importAll(Map.of(
                "ichor", new MineSpots.Spot(dim, 54892.4, 55189.0),
                "jade", new MineSpots.Spot(dim, 54963.1, 55186.8),
                "rosewood", new MineSpots.Spot(dim, 54901.4, 55152.3),
                "siftite", new MineSpots.Spot(dim, 54916.2, 55204.1)));
        MineSpots.Spot ichorJadeSide = new MineSpots.Spot(dim, 54912.0, 55190.0);
        assertTrue("on Ichor's Jade side Jade is within 64", new MineSpots.Spot(dim, 54963.1, 55186.8)
                .distanceTo(ichorJadeSide) < MineSpots.NEAR);
        assertTrue("but Jade is away there: Ichor and Siftite are far nearer", spots.awayFrom("Jade", ichorJadeSide, catalog)
                && !spots.near("Jade", ichorJadeSide, catalog));
        assertTrue("and Ichor is not", !spots.awayFrom("Ichor", ichorJadeSide, catalog));
        MineSpots.Spot atJade = new MineSpots.Spot(dim, 54955.0, 55180.0);
        assertTrue("at Jade, Jade is near", spots.near("Jade", atJade, catalog) && spots.awayFrom("Ichor", atJade, catalog));
        MineSpots.Spot between = new MineSpots.Spot(dim, 54898.0, 55166.0);
        assertTrue("between Rosewood and Ichor neither is ruled out",
                !spots.awayFrom("Rosewood", between, catalog) && !spots.awayFrom("Ichor", between, catalog));

        MineSpots.Spot behind = new MineSpots.Spot(dim, 54914.0, 55195.0);
        assertTrue("a spot up to 24 behind does not rule its mine out", !spots.awayFrom("Ichor", behind, catalog));
        MineSpots strays = new MineSpots();
        strays.importAll(Map.of("jade", new MineSpots.Spot(dim, 54963.1, 55186.8),
                "timber", new MineSpots.Spot(dim, 54930.0, 55186.8),
                "vase", new MineSpots.Spot(dim, 40003.7, 39860.3)));
        assertTrue("a stray spot of another world's mine does not", !strays.awayFrom("Jade",
                new MineSpots.Spot(dim, 54925.0, 55186.8), catalog));

        // Their Rosewood and Ichor balances were both 553.4B: cherry logs at Rosewood went to Ichor.
        MiningBlocks sift = new MiningBlocks();
        sift.importShared(Map.of("block/test_log", List.of("Amber", "Thicket")));
        Map<String, Long> tied = Map.of("thicket", 553_400_000_000L, "amber", 553_390_000_000L);
        assertEquals("two balances that both fit decide nothing", Optional.empty(),
                sift.sharedByBalance("block/test_log", 553_400_000_000L, tied, catalog));
        Map<String, Long> apart = Map.of("thicket", 553_400_000_000L, "amber", 600_000_000_000L);
        assertEquals("but a clearly closer one still does", Optional.of("Amber"),
                sift.sharedByBalance("block/test_log", 600_100_000_000L, apart, catalog));
        assertEquals("and the other way", Optional.of("Thicket"),
                sift.sharedByBalance("block/test_log", 553_500_000_000L, apart, catalog));

        minerefinehud.mine.MobDrops drops = new minerefinehud.mine.MobDrops();
        long t = 1_000_000L;
        assertEquals("a drop line alone names nothing", Optional.empty(),
                drops.onChat("+ ⬢ Ultra Compressed Ichor x33", t, catalog));
        assertEquals("nor the hunting line", Optional.empty(), drops.onChat("+ ⟡ 1,400 Hunting EXP", t, catalog));
        assertEquals("nor tokens", Optional.empty(), drops.onChat("+ 16 Tokens", t, catalog));
        assertEquals("nor a charm", Optional.empty(), drops.onChat("+ « Mob » - Charm x1", t, catalog));
        assertEquals("the mob's Ichor names Ichor", Optional.of("Ichor"),
                drops.onChat("+ ⬢ Ultra Compressed Ichor x33", t, catalog));
        assertEquals("as does the next line", Optional.of("Ichor"),
                drops.onChat("+ ⬟ Super Compressed Ichor x18", t + 100L, catalog));
        assertEquals("a player's message is not a drop", Optional.empty(),
                drops.onChat("[★1401] vrtualsin: + ⬢ Ultra Compressed Jade x29", t + 200L, catalog));
        assertEquals("a dungeon reward later is not the mine", Optional.empty(),
                drops.onChat("+ ⬢ Mega Compressed Timber x1", t + 60_000L, catalog));
        assertEquals("nor a resource the price data does not know", Optional.empty(),
                drops.onChat("+ ⬢ Ultra Compressed Nothing x3", t + 300L, catalog));
        drops.onChat("+ ⟡ 1,375 Hunting EXP", t + 90_000L, catalog);
        drops.reset();
        assertEquals("forgotten on a relog", Optional.empty(),
                drops.onChat("+ ⬢ Ultra Compressed Jade x29", t + 90_100L, catalog));
    }

    /**
     * 2026-11-02, the user's saved links after 1.6.4: Rosewood still showed Ichor and Ichor Jade.
     * Confirmed by them: Rosewood is cherry logs and stripped cherry logs, Ichor shroomlight, Jade
     * emerald blocks, none of them used by another Sift mine.
     */
    private static void siftBlocksAreVerified() {
        MineCatalog catalog = new MineCatalog(List.of(mine("Jade", "The Sift", "pickaxe"),
                mine("Ichor", "The Sift", "pickaxe"), mine("Rosewood", "The Sift", "pickaxe"),
                mine("Petal", "The Sift", "pickaxe")));
        MiningBlocks saved = new MiningBlocks();
        Map<String, List<String>> theirs = new LinkedHashMap<>();
        theirs.put("block/cherry_log", List.of("Ichor", "Rosewood"));
        theirs.put("block/shroomlight", List.of("Jade", "Ichor"));
        theirs.put("block/emerald_block", List.of("Jade", "Petal"));
        theirs.put("block/resin_clump", List.of("Amber", "Sulfur", "Charoite"));
        saved.importShared(theirs);
        saved.importLearned(Map.of("block/pink_petals", "Petal", "block/shroomlight", "Jade"));
        assertEquals("cherry logs are Rosewood's", Optional.of(new MiningBlocks.Match("Rosewood", MiningBlocks.How.LEARNED)),
                saved.lookup("block/cherry_log", catalog));
        assertEquals("stripped ones too", Optional.of(new MiningBlocks.Match("Rosewood", MiningBlocks.How.LEARNED)),
                saved.lookup("block/stripped_cherry_log", catalog));
        assertEquals("shroomlight is Ichor's", Optional.of(new MiningBlocks.Match("Ichor", MiningBlocks.How.LEARNED)),
                saved.lookup("block/shroomlight", catalog));
        assertEquals("emerald blocks are Jade's", Optional.of(new MiningBlocks.Match("Jade", MiningBlocks.How.LEARNED)),
                saved.lookup("block/emerald_block", catalog));
        assertTrue("none of them shared any more, and saved that way",
                !saved.shared().containsKey("block/cherry_log") && !saved.shared().containsKey("block/shroomlight")
                        && !saved.shared().containsKey("block/emerald_block")
                        && "Ichor".equals(saved.learned().get("block/shroomlight")));
        assertTrue("other shared icons are left as they were", saved.shared().get("block/resin_clump").size() == 3);
        assertTrue("and Petal keeps its own", "Petal".equals(saved.learned().get("block/pink_petals")));

        long t = 0L;
        for (int i = 0; i < 4; i++) {
            t += 10_000L;
            saved.onPickup("block/shroomlight", "Jade", catalog, t);
        }
        assertEquals("Jade picked up at Ichor again and again does not share it", "Ichor",
                saved.lookup("block/shroomlight", catalog).map(MiningBlocks.Match::mine).orElse(""));
        saved.onShopBalance("Ichor", 553_390_000_000L, t);
        saved.onMining("block/cherry_log", 553_400_000_000L, t + 1_000L);
        assertEquals("nor does a balance that happens to fit", "Rosewood",
                saved.lookup("block/cherry_log", catalog).map(MiningBlocks.Match::mine).orElse(""));
        assertTrue("nor marking it shared, or forgetting it", !saved.markShared("block/cherry_log", List.of("Ichor"))
                && !saved.forget("block/emerald_block") && !saved.teach("block/emerald_block", "Petal"));
        assertTrue("nor a balance guess", !saved.inferFromBalances("block/shroomlight", 7_240_000_000L,
                Map.of("jade", 7_200_000_000L), m -> false));
        saved.onShopBalance("Rosewood", 2_000_000L, t + 2_000L);
        saved.onMining("block/rosewood_test", 2_010_000L, t + 3_000L);
        assertTrue("a new icon taught to Rosewood keeps its cherry logs",
                "Rosewood".equals(saved.learned().get("block/cherry_log")));
        assertTrue("and is not filed under Rosewood: all its blocks are known",
                !saved.learned().containsKey("block/rosewood_test"));

        MiningBlocks stale = new MiningBlocks();
        stale.importShared(Map.of("block/red_wool", List.of("Ichor", "Amber"), "block/blue_wool", List.of("Jade", "Ichor")));
        stale.importLearned(Map.of("block/crimson_nylium", "Ichor", "block/pink_petals", "Petal"));
        assertTrue("another block saved as Ichor's is dropped", !stale.learned().containsKey("block/crimson_nylium"));
        assertEquals("one shared with Amber is Amber's", "Amber", stale.learned().get("block/red_wool"));
        assertTrue("one shared only by verified mines is forgotten",
                !stale.learned().containsKey("block/blue_wool") && !stale.shared().containsKey("block/blue_wool"));
        assertTrue("an Ichor pickup never shares another mine's block", !stale.onPickup("block/pink_petals", "Ichor",
                catalog, 0L, m -> m.equalsIgnoreCase("Petal")) && "Petal".equals(stale.learned().get("block/pink_petals")));
        assertTrue("sharing a block between verified mines only leaves it as it was",
                !stale.markShared("block/pink_petals", List.of("Jade", "Rosewood"))
                        && "Petal".equals(stale.learned().get("block/pink_petals")) && !stale.isShared("block/pink_petals"));
        assertTrue("and an unknown one stays unknown, not stuck shared by nobody",
                !stale.markShared("block/jade_test", List.of("Jade", "Ichor")) && !stale.isShared("block/jade_test")
                        && !stale.learned().containsKey("block/jade_test"));
    }

    private static void trillions() {
        assertEquals("a trillion balance in t", "1.03t", Formatting.blocks(1_034_000_000_000L));
        assertEquals("a user's Rosewood", "1.67t", Formatting.blocks(1_669_680_000_000L));
        assertEquals("billions as before", "553.4b", Formatting.blocks(553_400_000_000L));
        assertEquals("rounding up to a trillion says so", "1t", Formatting.blocks(999_999_000_000L));
        assertEquals("quadrillions", "2.5q", Formatting.blocks(2_500_000_000_000_000L));
        assertEquals("millions as before", "1.04m", Formatting.blocks(1_040_000L));
        assertEquals("small as before", "12,345", Formatting.blocks(12_345L));
        assertEquals("bar trillion to the billion", "1.294t", Formatting.barAmount(1_294_567_890_123L, false));
        assertEquals("bar trillion keeps zeroes", "1.500t", Formatting.barAmount(1_500_000_000_000L, false));
        assertEquals("bar cost rounds up", "1.670t", Formatting.barAmount(1_669_680_000_000L, true));
        assertEquals("exact cost not rounded up", "1.669t", Formatting.barAmount(1_669_000_000_000L, true));
        assertEquals("one trillion", "1.000t", Formatting.barAmount(1_000_000_000_000L, false));
        assertEquals("balance under a trillion stays in b", "999.99b", Formatting.barAmount(999_999_999_999L, false));
        assertEquals("cost just under a trillion rounds up to t", "1.000t", Formatting.barAmount(999_999_000_000L, true));
        assertEquals("cost just under a whole billion", "999.01b", Formatting.barAmount(999_000_000_001L, true));
        assertEquals("billions two decimals", "553.40b", Formatting.barAmount(553_400_000_000L, true));
        assertEquals("billion balance rounds down", "375.11b", Formatting.barAmount(375_112_109_877L, false));
        assertEquals("billion cost rounds up", "375.12b", Formatting.barAmount(375_112_109_877L, true));
        assertEquals("one billion", "1.00b", Formatting.barAmount(1_000_000_000L, false));
        assertEquals("balance under a billion stays in m", "999.99m", Formatting.barAmount(999_999_999L, false));
        assertEquals("balance just under the 1b switch", "999.99m", Formatting.barAmount(999_994_999L, false));
        assertEquals("cost just under a billion rounds up to b", "1.00b", Formatting.barAmount(999_996_000L, true));
        assertEquals("millions as before", "180m", Formatting.barAmount(180_000_000L, true));
        assertEquals("small as before", "12,345", Formatting.barAmount(12_345L, false));
        assertEquals("quadrillions stay in t", "2,500.000t", Formatting.barAmount(2_500_000_000_000_000L, false));
        assertEquals("long max does not overflow", "9,223,372.037t", Formatting.barAmount(Long.MAX_VALUE, true));
        assertEquals("server style T", "1.03T", Amounts.format(1_034_000_000_000L));
        assertEquals("server style Q", "1.5Q", Amounts.format(1_500_000_000_000_000L));
        assertEquals("1.034T read", java.util.OptionalLong.of(1_034_000_000_000L), Amounts.parse("1.034T"));
        assertEquals("Q read", java.util.OptionalLong.of(1_500_000_000_000_000L), Amounts.parse("1.5Q"));
        assertEquals("a trillion total on the action bar", Optional.of(new minerefinehud.progress.ActionBarReader.Reading(
                        1_030_000_000_000L, "block/cherry_log")),
                minerefinehud.progress.ActionBarReader.read("+12 EXP | 1.03T[block/cherry_log]"));
    }

    private static void siftiteWasBlackstone() {
        MineCatalog catalog = new MineCatalog(List.of(mine("Blackstone", "Sculk", "pickaxe"),
                mine("Onyx", "Sculk", "pickaxe")));
        String icon = "block/pink_glazed_terracotta";
        java.util.function.Predicate<String> inSift = m -> m.equalsIgnoreCase("blackstone");
        Map<String, Long> wallet = Map.of("siftite", 6_870_000_000L, "blackstone", 25_760_000_000L);

        MiningBlocks blocks = new MiningBlocks();
        blocks.importLearned(Map.of(icon, "blackstone"));
        assertTrue("in the Sift, the old guess gives way to the Siftite balance",
                blocks.inferFromBalances(icon, 6_900_000_000L, wallet, inSift));
        assertEquals("so the block is Siftite's", "siftite", blocks.learned().get(icon));

        MiningBlocks sculk = new MiningBlocks();
        sculk.importLearned(Map.of(icon, "blackstone"));
        assertTrue("in its own area the guess stands", !sculk.inferFromBalances(icon, 6_900_000_000L, wallet, m -> false)
                && "blackstone".equals(sculk.learned().get(icon)));
        MiningBlocks proven = new MiningBlocks();
        proven.importLearned(Map.of(icon, "Blackstone"));
        assertTrue("a block proven for a mine of another area is shared with the one matched here",
                proven.inferFromBalances(icon, 6_900_000_000L, wallet, inSift)
                        && proven.shared().get(icon).equals(List.of("Blackstone", "siftite")));
        assertEquals("which then decides its blocks here", Optional.of("siftite"),
                proven.sharedByBalance(icon, 6_950_000_000L, wallet, catalog, inSift));
        MiningBlocks provenHome = new MiningBlocks();
        provenHome.importLearned(Map.of(icon, "Blackstone"));
        assertTrue("but a proven block in its own area is never re-guessed",
                !provenHome.inferFromBalances(icon, 6_900_000_000L, wallet, m -> false));

        MiningBlocks newShop = new MiningBlocks();
        newShop.importLearned(Map.of(icon, "blackstone"));
        newShop.onShopSeen("Siftite", 0L, 0L);
        assertEquals("a new mine's shop replaces the guess too", Optional.of("Siftite"),
                newShop.inferFromNewShop(icon, 5_000L, catalog, inSift));
        assertTrue("instead of sharing with it", !newShop.isShared(icon) && "Siftite".equals(newShop.learned().get(icon)));

        MiningBlocks picked = new MiningBlocks();
        picked.importLearned(Map.of(icon, "blackstone"));
        picked.onPickup(icon, "Siftite", catalog, 0L, inSift);
        assertEquals("and so does one pickup", "Siftite", picked.learned().get(icon));
    }
}
