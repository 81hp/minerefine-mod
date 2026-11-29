package minerefinehud.client;

import minerefinehud.boss.BossWorlds;
import minerefinehud.data.BundledSpots;
import minerefinehud.job.JobWorlds;
import minerefinehud.mine.Mine;
import minerefinehud.mine.MineCatalog;
import minerefinehud.mine.MineSpots;
import minerefinehud.mine.MiningBlocks;
import minerefinehud.mine.ResourcePickups;
import minerefinehud.progress.MineCosts;
import minerefinehud.shop.PriceLedger;
import minerefinehud.shop.PriceStore;
import minerefinehud.shop.ShopItemParser;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Areas added after the bundled spreadsheet, as a player who has just installed the mod sees them:
 * nothing learned, only what ships in the jar. As reported November 2026 by a player new to
 * Sphinx Valley: its mines were missing from the price lookup and job calculator, totals showed
 * "?", and a tool from the Sift named the mine.
 *
 * Needs Gson and the bundled data on the class path, so it runs from Gradle (`check`), not from
 * tools/run-core-tests.sh. Plain main(), no JUnit, like the other logic tests.
 */
public final class AreaTests {

    private static int passed = 0;
    private static int failed = 0;

    /** Where the player stood at each mine, from the saved data of the player who read the shops. */
    private static final MineSpots.Spot PYRAMID = new MineSpots.Spot("minecraft:minerefine", 60_058.7, 60_066.1);
    private static final MineSpots.Spot DUNE = new MineSpots.Spot("minecraft:minerefine", 60_132.7, 60_060.8);
    private static final MineSpots.Spot JADE = new MineSpots.Spot("minecraft:minerefine", 55_057, 55_197);

    public static void main(String[] args) {
        bundledDataIsWhole();
        freshPlayerSeesEveryMine();
        ownedTiersDoNotHideTheTotal();
        anOlderSavedPriceGivesWay();
        spotsPlaceTheArea();
        aNewMinesBlockIsLearnedFromItsShop();
        sphinxResourcesNameTheirMine();
        shopTooltipsAsTheServerSendsThem();
        damagedSphinxDataIsForgotten();
        oneSphinxMineIsForgotten();
        configResetsAtTheNextLaunch();

        System.out.println();
        System.out.println("passed: " + passed + "   failed: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static PriceLedger freshLedger() {
        PriceLedger ledger = new PriceLedger();
        PriceStore.loadTierCounts(ledger);
        PriceStore.loadVerifiedPrices(ledger);
        return ledger;
    }

    private static MineCatalog catalog() {
        minerefinehud.data.ProgressionData data = new minerefinehud.data.ProgressionData(
                java.nio.file.Path.of("no-such-dir", "progression.json"));
        data.load();
        return data.catalog();
    }

    private static List<String> names(String world) {
        return JobWorlds.AREAS.get(world).stream().map(g -> g.get(0)).toList();
    }

    // ------------------------------------------------------------------ data

    private static void bundledDataIsWhole() {
        PriceLedger ledger = freshLedger();
        for (String mine : names("Sphinx Valley")) {
            String key = mine.toLowerCase(java.util.Locale.ROOT);
            var gears = ledger.observedGears(key);
            yes(mine + ": sword, armour and charm shipped", gears.containsAll(
                    List.of("sword", "helmet", "chestplate", "leggings", "boots", "charm")));
            yes(mine + ": one tool shipped", gears.stream().filter(g -> List.of("pickaxe", "axe", "shovel")
                    .contains(g)).count() == 1);
            for (String gear : gears) {
                int max = ledger.maxLevel(key, gear);
                boolean whole = true;
                for (int level = 1; level <= max; level++) {
                    Optional<PriceLedger.Price> p = ledger.price(key, gear, level);
                    whole &= p.isPresent() && p.get().amount() > 0 && mine.equals(p.get().currency());
                }
                yes(mine + " " + gear + ": every tier priced, in " + mine, whole);
                yes(mine + " " + gear + ": no tier past the last", ledger.price(key, gear, max + 1).isEmpty());
            }
        }
        eq("a Sphinx Valley sword has 5 to 7 tiers, Pyramid 5", 5, ledger.maxLevel("pyramid", "sword"));
        eq("Sarcophagus sword 7", 7, ledger.maxLevel("sarcophagus", "sword"));
        eq("Dune armour 3", 3, ledger.maxLevel("dune", "helmet"));
        eq("Papyrus armour 5", 5, ledger.maxLevel("papyrus", "boots"));
        eq("a charm has one", 1, ledger.maxLevel("curse", "charm"));
        // A mine of an older area keeps exactly what it had: only these mines were added.
        yes("older areas untouched", ledger.price("jade", "sword", 1).isEmpty()
                || ledger.price("jade", "sword", 1).get().seenAt() < 1_795_000_000_000L);
    }

    // ------------------------------------------------------------------ lookup

    private static void freshPlayerSeesEveryMine() {
        PriceLedger ledger = freshLedger();
        MineCatalog catalog = catalog();
        JobSource.set(() -> catalog, ledger, Map::of);
        List<JobSource.Item> items = JobSource.items();
        List<String> worlds = JobSource.worlds(items);
        yes("Sphinx Valley is a world in the lookup", worlds.contains("Sphinx Valley"));
        eq("after the Sift", worlds.indexOf("Sift") + 1, worlds.indexOf("Sphinx Valley"));
        List<JobSource.Item> sphinx = JobSource.in(items, "Sphinx Valley");
        eq("its twelve mines in unlock order", names("Sphinx Valley"), sphinx.stream().map(JobSource.Item::name).toList());
        for (JobSource.Item item : sphinx) {
            yes(item.name() + " has a total", item.total().isPresent());
            yes(item.name() + ": every piece from the shop", item.view().pieces().stream()
                    .allMatch(p -> p.source() == MineCosts.Source.SHOP));
        }
        // The figures the player who read the shops has: their own total, to the last price.
        eq("Pyramid total", OptionalLong.of(733_770_000_000L), JobSource.find(items, "Pyramid").get().total());
        eq("Papyrus total", OptionalLong.of(3_393_840_000_000L), JobSource.find(items, "papyrus").get().total());
        yes("a boss of the area is not a mine", JobSource.find(items, "Anubis").isEmpty()
                && JobSource.find(items, "Sphinx").isEmpty());
        eq("the Sift still lists its eleven", 11, JobSource.in(items, "Sift").size());

        // A world tag left from another area does not move a known mine.
        JobSource.set(() -> catalog, ledger, () -> Map.of("pyramid", "Sift", "jade", "Sphinx"));
        List<JobSource.Item> stale = JobSource.items();
        eq("Pyramid stays in Sphinx Valley", "Sphinx Valley", JobSource.find(stale, "Pyramid").get().world());
        eq("Jade stays in the Sift", "Sift", JobSource.find(stale, "Jade").get().world());
        eq("and is listed once", 1L, stale.stream().filter(i -> i.name().equalsIgnoreCase("Pyramid")).count());
    }

    private static void ownedTiersDoNotHideTheTotal() {
        // Owning Pyramid sword I and II, the shop lists only III to V.
        PriceLedger ledger = freshLedger();
        long now = 1_796_000_000_000L;
        for (int level = 3; level <= 5; level++) {
            long amount = ledger.price("pyramid", "sword", level).get().amount();
            ledger.record(new ShopItemParser.Entry("Pyramid", "sword", level, "Pyramid", amount), now);
        }
        MineCosts.View view = MineCosts.of("pyramid", Optional.empty(), ledger, true);
        MineCosts.Piece sword = view.pieces().stream().filter(p -> p.gear().equals("sword")).findFirst().get();
        eq("the sword is whole, not II-V", MineCosts.Source.SHOP, sword.source());
        eq("and the total stands", OptionalLong.of(733_770_000_000L), view.total());
    }

    private static void anOlderSavedPriceGivesWay() {
        // A player who read the Pyramid shop before its prices settled.
        PriceLedger ledger = new PriceLedger();
        ledger.importAll(List.of(new PriceLedger.Persisted("pyramid|sword|1", 1L, "Pyramid", 1_790_000_000_000L)));
        PriceStore.loadTierCounts(ledger);
        PriceStore.loadVerifiedPrices(ledger);
        yes("the shipped price replaces an older one", ledger.price("pyramid", "sword", 1).get().amount() > 1L);
        // And one read after the shipped data stays.
        PriceLedger later = new PriceLedger();
        later.importAll(List.of(new PriceLedger.Persisted("pyramid|sword|1", 7L, "Pyramid", 1_899_000_000_000L)));
        PriceStore.loadVerifiedPrices(later);
        eq("a newer reading of the player's own stays", 7L, later.price("pyramid", "sword", 1).get().amount());
    }

    // ------------------------------------------------------------------ where

    private static void spotsPlaceTheArea() {
        Map<String, MineSpots.Spot> shipped = BundledSpots.load();
        for (String mine : names("Sphinx Valley")) {
            if (!mine.equals("Sarcophagus")) {
                yes(mine + " has a shipped spot", shipped.containsKey(mine.toLowerCase(java.util.Locale.ROOT)));
            }
        }
        // Under the spelling the game uses: the saved spots say Sulfur and Blub.
        for (List<String> group : JobWorlds.SIFT) {
            yes(group.get(0) + " has a shipped spot", group.stream()
                    .anyMatch(n -> shipped.containsKey(n.toLowerCase(java.util.Locale.ROOT))));
        }
        // Each area's mines lie together, and far from the other area's.
        for (Map.Entry<String, MineSpots.Spot> a : shipped.entrySet()) {
            for (Map.Entry<String, MineSpots.Spot> b : shipped.entrySet()) {
                boolean same = JobWorlds.of(a.getKey(), null).equals(JobWorlds.of(b.getKey(), null));
                double d = a.getValue().distanceTo(b.getValue());
                if (same && d > 400) {
                    fail(a.getKey() + " and " + b.getKey() + " within 400", "<= 400", d);
                } else if (!same && d < 2_000) {
                    fail(a.getKey() + " and " + b.getKey() + " areas apart", ">= 2000", d);
                }
            }
        }
        yes("every shipped spot is a known mine", shipped.keySet().stream().allMatch(k -> JobWorlds.known(k, null)));

        MineCatalog catalog = catalog();
        MineSpots spots = new MineSpots();
        spots.importMissing(shipped);
        yes("a Siftite tool in Pyramid is not the mine", spots.outOfArea("Siftite", PYRAMID, catalog));
        yes("Pyramid is", !spots.outOfArea("Pyramid", PYRAMID, catalog));
        yes("nor is Pyramid in the Sift", spots.outOfArea("Pyramid", JADE, catalog));
        eq("sand at Dune is Dune", Optional.of("Dune"), spots.nearest(List.of("Dune", "Pyramid"), DUNE, catalog));
        eq("sand at Pyramid is Pyramid", Optional.of("Pyramid"),
                spots.nearest(List.of("Dune", "Pyramid"), PYRAMID, catalog));
        yes("standing in Pyramid, Dune is elsewhere only by the area", !spots.elsewhere("Dune", PYRAMID));
        yes("and the Sift is elsewhere", spots.elsewhere("Jade", PYRAMID));
    }

    private static void aNewMinesBlockIsLearnedFromItsShop() {
        // A new player reads the Pyramid shop (nothing mined yet, balance 0) and mines its block.
        // Sand is Dune's and Pyramid's both, but shipping that as shared made Pyramid count as a
        // mine with a block already, so its own sandstone was no longer learned this way.
        MineCatalog catalog = catalog();
        MiningBlocks blocks = new MiningBlocks();
        blocks.importShared(MiningBlocks.KNOWN_SHARED);
        blocks.nameMinesFrom(() -> catalog);
        blocks.onShopSeen("Pyramid", 0L, 3_000L);
        eq("sandstone learned as Pyramid", Optional.of("Pyramid"),
                blocks.inferFromNewShop("block/sandstone", 4_000L, catalog, m -> false));
        eq("and found from then on", Optional.of("Pyramid"),
                blocks.lookup("block/sandstone", catalog).map(MiningBlocks.Match::mine));
        // Two new mines' shops read: which one a block is, is not guessed.
        MiningBlocks two = new MiningBlocks();
        two.nameMinesFrom(() -> catalog);
        two.onShopSeen("Dune", 0L, 1_000L);
        two.onShopSeen("Pyramid", 0L, 1_500L);
        eq("two new shops, no guess", Optional.empty(), two.inferFromNewShop("block/sand", 2_000L, catalog, m -> false));
    }

    // ------------------------------------------------------------------ tags

    private static void sphinxResourcesNameTheirMine() {
        MineCatalog catalog = catalog();
        ResourcePickups pickups = new ResourcePickups();
        // UNVERIFIED: the resource's tag line; gear lore reads "ʀᴜɪɴʙᴏᴜɴᴅ ʜᴇʟᴍᴇᴛ", Cyrillic х in "ᴀхᴇ".
        List<String> lore = List.of("", "§7ꜱᴘʜɪɴхʙᴏᴜɴᴅ");
        pickups.observe(List.of(new ResourcePickups.Item("Papyrus", lore, 1)), catalog);
        eq("Papyrus is a resource", Optional.of("Papyrus"),
                pickups.observe(List.of(new ResourcePickups.Item("Papyrus", lore, 6)), catalog));
        eq("its tag, Cyrillic x and all", Optional.of("SPHINXBOUND"), pickups.lastWorldTagOf("Papyrus"));
        eq("compressed too", Optional.of("Papyrus"), pickups.observe(List.of(
                new ResourcePickups.Item("Papyrus", lore, 6),
                new ResourcePickups.Item("Compressed Papyrus", lore, 3)), catalog));
        eq("the tag gives one word", "Sphinx", JobWorlds.fromTag("SPHINXBOUND").get());
        eq("which does not rename the area", "Sphinx Valley", JobWorlds.of("Papyrus", Map.of("papyrus", "Sphinx")));

        // Walked from Papyrus to Pyramid, nothing mined there yet: no tag for Pyramid, so a boss
        // heard now is not filed under what Papyrus said, nor anything else.
        Mine pyramid = new Mine(null, "mine", "", "Pyramid", Map.of(), null);
        yes("no tag for a mine whose resource did not rise", pickups.lastWorldTagOf("Pyramid").isEmpty());
        eq("so the world is not known", Optional.empty(),
                BossWorlds.currentWorld(Optional.of(pyramid), pickups.lastWorldTagOf("Pyramid")));
        yes("a fragment is never the resource", pickups.observe(List.of(
                new ResourcePickups.Item("Anubis Fragment", lore, 1)), catalog).isEmpty());
    }

    private static void shopTooltipsAsTheServerSendsThem() {
        // As the server shows them (format of the saved shop tooltips, Sphinx Valley prices).
        List<String> lore = List.of(" ", " Damage: +5‌⚔", " ", "ꜱᴘʜɪɴхʙᴏᴜɴᴅ ꜱᴡᴏʀᴅ", " ", "Cost: ",
                "➼ [Pyramid Sword] [II] x1 (0) ✗", "➼ Pyramid x52.78B (0) ✗", " ", "CLICK to purchase!");
        Optional<ShopItemParser.Entry> e = ShopItemParser.parse("[Pyramid Sword] [III]", lore);
        yes("read", e.isPresent());
        e.ifPresent(entry -> {
            eq("mine", "Pyramid", entry.mine());
            eq("gear", "sword", entry.gear());
            eq("tier", 3, entry.level());
            eq("currency", "Pyramid", entry.currency());
            eq("price", 52_780_000_000L, entry.price());
        });
        List<String> tera = List.of("ꜱᴘʜɪɴхʙᴏᴜɴᴅ ʜᴇʟᴍᴇᴛ", "Cost: ", "➼ [Curse Helmet] [III] x1 (0) ✗",
                "➼ Curse x1.06T (205.6B) ✔");
        eq("a price in T", Optional.of(1_060_000_000_000L),
                ShopItemParser.parse("[Curse Helmet] [IV]", tera).map(ShopItemParser.Entry::price));
        yes("the gear's tag line is not a resource's", ResourcePickups.worldTag(List.of("ꜱᴘʜɪɴхʙᴏᴜɴᴅ ꜱᴡᴏʀᴅ")).isEmpty());
    }

    // ------------------------------------------------------------------ util

    /**
     * November 2026: a player's Sphinx Valley blocks were filed under the neighbouring mine, and
     * its spot and balance with them. The Mine tab's reset forgets everything learned for Sphinx
     * Valley, and nothing else. Shapes as in the dev's saved config.
     */
    private static void damagedSphinxDataIsForgotten() {
        ModConfig c = new ModConfig();
        c.minedBlocks.put("block/chiseled_polished_blackstone", "Hieroglyph");
        c.minedBlocks.put("block/gold_block", "sarcophagus");
        c.minedBlocks.put("block/cobblestone", "Rubble");
        c.sharedIcons.put("block/sand", new java.util.ArrayList<>(List.of("Dune", "Pyramid")));
        c.sharedIcons.put("block/calcite", new java.util.ArrayList<>(List.of("Platinum", "Cloudite", "Limestone")));
        c.sharedIcons.put("block/terracotta", new java.util.ArrayList<>(List.of("Woodland Copper", "Vase")));
        c.sharedIcons.put("block/jungle_log", new java.util.ArrayList<>(List.of("Palm", "Diorite")));
        c.mineSpots.put("hieroglyph", new MineSpots.Spot("minecraft:minerefine", 59_958, 60_140));
        c.mineSpots.put("jade", JADE);
        c.savedBalances.put("hieroglyph", 1_420_000_000L);
        c.savedBalances.put("hieroglyph tablet", 0L);
        c.savedBalances.put("rubble", 5L);
        c.progressBars.clear();
        c.showStats = true;

        c.sphinxShops.put("Tomb", new MineSpots.Spot("minecraft:minerefine", 60_000, 60_200));
        yes("something forgotten", c.forgetSphinxMines(List.of()));
        yes("a Sphinx block is forgotten", !c.minedBlocks.containsKey("block/chiseled_polished_blackstone"));
        yes("a guessed one too", !c.minedBlocks.containsKey("block/gold_block"));
        eq("another area's block stays", "Rubble", c.minedBlocks.get("block/cobblestone"));
        yes("an icon only Sphinx mines shared is gone", !c.sharedIcons.containsKey("block/sand"));
        eq("Limestone taken off a shared icon, the rest kept", List.of("Platinum", "Cloudite"),
                c.sharedIcons.get("block/calcite"));
        eq("another area's shared icon stays", List.of("Woodland Copper", "Vase"), c.sharedIcons.get("block/terracotta"));
        eq("one mine left: it is that mine's", "Diorite", c.minedBlocks.get("block/jungle_log"));
        yes("Sphinx spots forgotten", !c.mineSpots.containsKey("hieroglyph"));
        eq("other spots kept", JADE, c.mineSpots.get("jade"));
        yes("Sphinx balance forgotten", !c.savedBalances.containsKey("hieroglyph"));
        yes("an item's balance is not a mine's", c.savedBalances.containsKey("hieroglyph tablet"));
        eq("other balances kept", 5L, c.savedBalances.get("rubble"));
        yes("settings untouched", c.showStats && c.progressBars.isEmpty());
        yes("shops forgotten", c.sphinxShops.isEmpty());
        yes("nothing left to forget", !c.forgetSphinxMines(List.of()));
    }

    /** The Extras tab's "Reset config": only at the next launch, once, with the old file kept. */
    private static void configResetsAtTheNextLaunch() {
        try {
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("mrhud-reset");
            java.nio.file.Path config = dir.resolve("config.json");
            java.nio.file.Files.writeString(config, "{\"showStats\":true}");
            yes("nothing asked: nothing reset", !ConfigReset.applyAtLaunch(dir));
            yes("config still there", java.nio.file.Files.exists(config));
            yes("asked", ConfigReset.mark(dir, true));
            yes("taken back", !ConfigReset.mark(dir, false));
            yes("taken back: nothing reset", !ConfigReset.applyAtLaunch(dir) && java.nio.file.Files.exists(config));
            ConfigReset.mark(dir, true);
            yes("asked: reset at launch", ConfigReset.applyAtLaunch(dir));
            yes("config gone", !java.nio.file.Files.exists(config));
            java.util.List<java.nio.file.Path> kept = backups(dir);
            eq("old file kept once", 1, kept.size());
            eq("old file kept", "{\"showStats\":true}", java.nio.file.Files.readString(kept.get(0)));
            yes("request gone", !ConfigReset.marked(dir));
            java.nio.file.Files.writeString(config, "{}");
            yes("only once", !ConfigReset.applyAtLaunch(dir) && java.nio.file.Files.exists(config));
            yes("fresh after the reset", ModConfig.load(config) != null);
            Thread.sleep(1100);
            ConfigReset.mark(dir, true);
            yes("a second reset", ConfigReset.applyAtLaunch(dir));
            eq("the first copy is not written over", 2, backups(dir).size());
            eq("the real one still there", "{\"showStats\":true}", java.nio.file.Files.readString(kept.get(0)));
            yes("no config folder yet: asked anyway", ConfigReset.mark(dir.resolve("new"), true));
        } catch (java.io.IOException | InterruptedException e) {
            fail("temp files", "no error", e);
        }
    }

    private static java.util.List<java.nio.file.Path> backups(java.nio.file.Path dir) throws java.io.IOException {
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.list(dir)) {
            return files.filter(f -> f.getFileName().toString().startsWith("config.json.before-reset-"))
                    .sorted().toList();
        }
    }

    /** Resetting one Sphinx mine from the Mine tab leaves the others as they were learned. */
    private static void oneSphinxMineIsForgotten() {
        ModConfig c = new ModConfig();
        c.minedBlocks.put("block/chiseled_polished_blackstone", "Tomb");
        c.minedBlocks.put("block/polished_granite", "Obelisk");
        c.minedBlocks.put("block/cobblestone", "Rubble");
        c.sharedIcons.put("block/chiseled_sandstone", new java.util.ArrayList<>(List.of("Hieroglyph", "Tomb")));
        c.sharedIcons.put("block/sand", new java.util.ArrayList<>(List.of("Dune", "Pyramid", "Tomb")));
        c.mineSpots.put("tomb", new MineSpots.Spot("minecraft:minerefine", 60_000, 60_200));
        c.mineSpots.put("obelisk", new MineSpots.Spot("minecraft:minerefine", 60_100, 60_300));
        c.sphinxShops.put("Tomb", new MineSpots.Spot("minecraft:minerefine", 60_000, 60_200));
        c.sphinxShops.put("Obelisk", new MineSpots.Spot("minecraft:minerefine", 60_100, 60_300));
        c.savedBalances.put("tomb", 7L);
        c.savedBalances.put("obelisk", 8L);

        yes("Tomb forgotten", c.forgetSphinxMines(List.of("tomb")));
        yes("Tomb's block gone", !c.minedBlocks.containsKey("block/chiseled_polished_blackstone"));
        eq("Obelisk's block stays", "Obelisk", c.minedBlocks.get("block/polished_granite"));
        eq("another area's block stays", "Rubble", c.minedBlocks.get("block/cobblestone"));
        eq("shared with Tomb alone: the other mine's now", "Hieroglyph", c.minedBlocks.get("block/chiseled_sandstone"));
        eq("Tomb off a shared icon, the rest kept", List.of("Dune", "Pyramid"), c.sharedIcons.get("block/sand"));
        yes("Tomb's spot gone", !c.mineSpots.containsKey("tomb"));
        yes("Obelisk's spot stays", c.mineSpots.containsKey("obelisk"));
        yes("Tomb's shop gone", !c.sphinxShops.containsKey("Tomb"));
        yes("Obelisk's shop stays", c.sphinxShops.containsKey("Obelisk"));
        yes("Tomb's balance gone", !c.savedBalances.containsKey("tomb"));
        eq("Obelisk's balance stays", 8L, c.savedBalances.get("obelisk"));
        yes("Tomb again: nothing left", !c.forgetSphinxMines(List.of("Tomb")));
    }

    private static void eq(String what, Object expected, Object actual) {
        if (expected == null ? actual == null : expected.equals(actual)) pass(what); else fail(what, expected, actual);
    }

    private static void yes(String what, boolean c) {
        if (c) pass(what); else fail(what, "true", "false");
    }

    private static void pass(String what) {
        passed++;
    }

    private static void fail(String what, Object expected, Object actual) {
        failed++;
        System.out.println("  FAIL " + what + ": expected " + expected + ", got " + actual);
    }
}
