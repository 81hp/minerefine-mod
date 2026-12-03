package minerefinehud;

import minerefinehud.update.ChangelogText;
import minerefinehud.update.Release;
import minerefinehud.update.ReleasePicker;
import minerefinehud.update.TextWrap;
import minerefinehud.update.UpdateHelper;
import minerefinehud.update.UpdateState;
import minerefinehud.update.Version;

import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

/**
 * The auto-updater's choices and the changelog's text, from the mod's real GitHub releases
 * (notes copied from the API as they were in December 2026).
 */
public final class UpdateTests {

    private static int passed = 0;
    private static int failed = 0;

    private static final String PREFIX = "https://github.com/81hp/minerefine-mod/releases/download/";
    private static final String SHA = "ed16c09860ad80f384333e0eacea8df5f43d36af6a966505995bfeb3d93df001";

    /** Release notes as CI writes them. */
    private static final String NOTES_180 = "## Changes\n- 1.8.0: resource bars count your exact balance from your "
            + "inventory, the full two-page /bossindex is read, armor set bars keep a maxed set, price change chat is "
            + "now a setting (off by default)\n\n## Which jar do I need?\n\nPick the jar that matches your Minecraft "
            + "version, and put it in your Fabric mods folder\ntogether with Fabric API.\n\n| Minecraft | Jar |\n"
            + "|---|---|\n| 1.21.11 | `minerefine-mod-1.8.0+1.21.11.jar` |\n| 26.1 \u2013 26.1.2 | "
            + "`minerefine-mod-1.8.0+26.1.2.jar` |\n| 26.2 | `minerefine-mod-1.8.0+26.2.jar` |\n";
    /** From before CI left out its own commits. */
    private static final String NOTES_120 = "## Changes\n- CI: game test caps its frame rate so slow machines load the "
            + "world in time, one retry\n- CI: smaller view distance in the game test so software rendering loads in "
            + "time; current Actions versions\n- 1.2.0: Minecraft 26.1 and 26.2 support, in-game tests, automatic "
            + "releases\n- 1.0.16: axe/shovel mines found where the bundled data lists no tools\n- 1.0.15: Axe/shovel "
            + "mines setting for the pickaxe bar\n\n## Which jar do I need?\n\nPick the jar that matches your "
            + "Minecraft version\n\n| Minecraft | Jar |\n|---|---|\n| 1.21.11 | `minerefine-mod-1.2.0+1.21.11.jar` |\n";
    /** Written by hand, Windows line ends, an italic note under a bullet. */
    private static final String NOTES_112 = "# New update\r\nThis new update fixes bugs and brings new features.\r\n\r\n"
            + "## Changes\r\n- You can now have a progress bar for an entire armor set\r\n- The total progress bar now "
            + "deducts resources you're already spent on upgrades \r\n    *Example of this: If you have a crystalite "
            + "pickaxe but the rest of your gear is platinum it'll deduct the resource price of the pickaxe from your "
            + "total*\r\n- Fixed a bug where if you had an archeologist chestplate";
    private static final String NOTES_100 = "See readme.md im not writing allat \ud83d\ude4f ";

    public static void main(String[] args) throws Exception {
        versions();
        picksTheRightJar();
        changelogSpan();
        changelogText();
        wrap();
        state();
        helperSwap();
        helperArguments();

        System.out.println();
        System.out.println("passed: " + passed + "   failed: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static Version v(String s) {
        return Version.parse(s).orElseThrow(() -> new IllegalArgumentException(s));
    }

    private static Release release(String version, String body, String... mcs) {
        List<Release.Asset> assets = new java.util.ArrayList<>();
        for (String mc : mcs) {
            String name = ReleasePicker.jarName("minerefine-mod", version, mc);
            assets.add(new Release.Asset(name, PREFIX + "V" + version + "/" + name, SHA, 611_710L));
        }
        return new Release("V" + version, false, false, body, assets);
    }

    private static void versions() {
        check("tag", v("V1.8.0").equals(v("1.8.0")));
        check("1.10.0 is newer than 1.9.0", v("1.10.0").newerThan(v("1.9.0")));
        check("1.8.1 is newer than 1.8.0", v("1.8.1").newerThan(v("1.8.0")));
        check("1.8 equals 1.8.0", v("1.8").equals(v("1.8.0")) && v("1.8").hashCode() == v("1.8.0").hashCode());
        check("jar version part", v("1.8.0+26.2").equals(v("1.8.0")));
        check("not a version", Version.parse("latest").isEmpty() && Version.parse("").isEmpty()
                && Version.parse(null).isEmpty() && Version.parse("1..2").isEmpty() && Version.parse("1.2.").isEmpty());
        eq("printed", "1.0.10", v("V1.0.10").toString());
    }

    private static void picksTheRightJar() {
        List<Release> real = List.of(
                release("1.8.0", NOTES_180, "1.21.11", "26.1.2", "26.2"),
                release("1.7.0", "", "1.21.11", "26.1.2", "26.2"),
                // The first release named its one jar without a Minecraft version.
                new Release("V1.0.0", false, false, NOTES_100, List.of(new Release.Asset("minerefine-mod-1.0.0.jar",
                        PREFIX + "V1.0.0/minerefine-mod-1.0.0.jar", SHA, 1L))));

        Optional<ReleasePicker.Update> up = ReleasePicker.newest(real, v("1.7.0"), "minerefine-mod", "26.2", PREFIX);
        check("1.7.0 on 26.2 gets 1.8.0", up.isPresent() && up.get().version().equals(v("1.8.0")));
        eq("its jar", "minerefine-mod-1.8.0+26.2.jar", up.map(u -> u.asset().name()).orElse(""));
        // The 26.1.2 jar is also the one for 26.1 and 26.1.1: matched by the build's version.
        eq("26.1.2 jar", "minerefine-mod-1.8.0+26.1.2.jar",
                ReleasePicker.newest(real, v("1.7.0"), "minerefine-mod", "26.1.2", PREFIX)
                        .map(u -> u.asset().name()).orElse(""));
        check("up to date: nothing", ReleasePicker.newest(real, v("1.8.0"), "minerefine-mod", "26.2", PREFIX).isEmpty());
        check("newer than GitHub (a test build): nothing",
                ReleasePicker.newest(real, v("1.8.1"), "minerefine-mod", "26.2", PREFIX).isEmpty());
        check("a Minecraft version with no jar: nothing",
                ReleasePicker.newest(real, v("1.7.0"), "minerefine-mod", "1.21.4", PREFIX).isEmpty());

        // The newest release dropped 1.21.11: that player gets the newest that still has it.
        List<Release> dropped = List.of(release("1.9.0", "", "26.1.2", "26.2"), real.get(0), real.get(1));
        eq("dropped version falls back", "1.8.0", ReleasePicker.newest(dropped, v("1.7.0"), "minerefine-mod",
                "1.21.11", PREFIX).map(u -> u.version().toString()).orElse(""));
        eq("order on GitHub does not matter", "1.9.0", ReleasePicker.newest(
                List.of(real.get(1), dropped.get(0), real.get(0)), v("1.7.0"), "minerefine-mod", "26.2", PREFIX)
                .map(u -> u.version().toString()).orElse(""));

        Release draft = new Release("V2.0.0", true, false, "", release("2.0.0", "", "26.2").assets());
        Release pre = new Release("V2.0.0", false, true, "", release("2.0.0", "", "26.2").assets());
        Release beta = new Release("V1.9.0-beta", false, false, "", List.of(new Release.Asset(
                "minerefine-mod-1.9.0-beta+26.2.jar", PREFIX + "V1.9.0-beta/minerefine-mod-1.9.0-beta+26.2.jar", SHA, 5L)));
        eq("a -beta tag not ticked as pre-release is still passed over", "1.8.0",
                ReleasePicker.newest(List.of(beta, real.get(0)), v("1.7.0"), "minerefine-mod", "26.2", PREFIX)
                        .map(u -> u.version().toString()).orElse(""));
        eq("drafts and pre-releases are passed over", "1.8.0", ReleasePicker.newest(List.of(draft, pre, real.get(0)),
                v("1.7.0"), "minerefine-mod", "26.2", PREFIX).map(u -> u.version().toString()).orElse(""));

        String name = "minerefine-mod-2.0.0+26.2.jar";
        Release elsewhere = new Release("V2.0.0", false, false, "", List.of(
                new Release.Asset(name, "https://example.com/" + name, SHA, 5L)));
        Release noSum = new Release("V2.0.0", false, false, "", List.of(new Release.Asset(name, PREFIX + name, "", 5L)));
        Release otherRepo = new Release("V2.0.0", false, false, "", List.of(new Release.Asset(name,
                "https://github.com/someone/minerefine-mod/releases/download/V2.0.0/" + name, SHA, 5L)));
        check("not from the repo, no checksum, or another repo: refused",
                ReleasePicker.newest(List.of(elsewhere, noSum, otherRepo), v("1.8.0"), "minerefine-mod", "26.2",
                        PREFIX).isEmpty());
        Release dotdot = new Release("V2.0.0", false, false, "", List.of(new Release.Asset(name,
                PREFIX + "../../../../evil/repo/releases/download/V2.0.0/" + name, SHA, 5L)));
        Release query = new Release("V2.0.0", false, false, "", List.of(new Release.Asset(name,
                PREFIX + "V2.0.0/" + name + "?x=1", SHA, 5L)));
        check("'..' out of the repo, or a query: refused", ReleasePicker.newest(List.of(dotdot, query),
                v("1.8.0"), "minerefine-mod", "26.2", PREFIX).isEmpty());
        // As GitHub really writes it: the + in the name encoded.
        Release real181 = new Release("V2.0.0", false, false, "", List.of(new Release.Asset(name,
                PREFIX + "V2.0.0/minerefine-mod-2.0.0%2B26.2.jar", SHA, 5L)));
        check("GitHub's own %2B link is accepted", ReleasePicker.newest(List.of(real181), v("1.8.0"),
                "minerefine-mod", "26.2", PREFIX).isPresent());
        String sneaky = "minerefine-mod-9.0.0+../../x+26.2.jar";
        Release traversal = new Release("V9.0.0+../../x", false, false, "", List.of(new Release.Asset(sneaky,
                PREFIX + "V9/" + "a.jar", SHA, 5L)));
        check("a tag that makes the name leave the folder: refused", ReleasePicker.newest(List.of(traversal),
                v("1.8.0"), "minerefine-mod", "26.2", PREFIX).isEmpty());
        eq("digest", SHA, ReleasePicker.sha256Of("sha256:" + SHA.toUpperCase()));
        eq("other digest", "", ReleasePicker.sha256Of("sha512:abc"));
    }

    private static void changelogSpan() {
        List<Release> real = List.of(release("1.8.2", "- 1.8.2: c"), release("1.8.1", "- 1.8.1: b"),
                release("1.8.0", NOTES_180), release("1.7.0", "- 1.7.0: a"),
                new Release("V1.8.3", false, true, "- pre", List.of()));
        List<ReleasePicker.Notes> jump = ReleasePicker.changelog(real, Optional.of(v("1.7.0")), v("1.8.2"));
        eq("1.7.0 to 1.8.2 lists three, newest first", List.of("1.8.2", "1.8.1", "1.8.0"),
                jump.stream().map(ReleasePicker.Notes::version).toList());
        eq("one step", List.of("1.8.1"), ReleasePicker.changelog(real, Optional.of(v("1.8.0")), v("1.8.1")).stream()
                .map(ReleasePicker.Notes::version).toList());
        eq("first launch: only this version", List.of("1.8.0"),
                ReleasePicker.changelog(real, Optional.empty(), v("1.8.0")).stream()
                        .map(ReleasePicker.Notes::version).toList());
        eq("downgrade: only this version", List.of("1.7.0"),
                ReleasePicker.changelog(real, Optional.of(v("1.8.2")), v("1.7.0")).stream()
                        .map(ReleasePicker.Notes::version).toList());
        check("a version not on GitHub: nothing",
                ReleasePicker.changelog(real, Optional.of(v("1.8.2")), v("1.8.3")).isEmpty());
    }

    private static void changelogText() {
        eq("1.8.0: the change, no jar table", List.of(ChangelogText.BULLET + "Resource bars count your exact balance "
                        + "from your inventory, the full two-page /bossindex is read, armor set bars keep a maxed set, "
                        + "price change chat is now a setting (off by default)"),
                ChangelogText.lines(NOTES_180, "1.8.0"));
        eq("1.2.0: build changes left out, older versions keep their number", List.of(
                        ChangelogText.BULLET + "Minecraft 26.1 and 26.2 support, in-game tests, automatic releases",
                        ChangelogText.BULLET + "1.0.16: axe/shovel mines found where the bundled data lists no tools",
                        ChangelogText.BULLET + "1.0.15: Axe/shovel mines setting for the pickaxe bar"),
                ChangelogText.lines(NOTES_120, "1.2.0"));
        List<String> old = ChangelogText.lines(NOTES_112, "1.1.2");
        eq("1.1.2: heading, text, bullets", "New update", old.get(0));
        eq("1.1.2: text", "This new update fixes bugs and brings new features.", old.get(1));
        eq("1.1.2: blank before the list", "", old.get(2));
        eq("1.1.2: first bullet", ChangelogText.BULLET + "You can now have a progress bar for an entire armor set",
                old.get(3));
        check("1.1.2: italic note stays under its bullet, without stars",
                old.get(5).startsWith("  Example of this:") && !old.get(5).contains("*"));
        eq("1.0.0: emoji out", List.of("See readme.md im not writing allat"), ChangelogText.lines(NOTES_100, "1.0.0"));
        eq("links, bold and code", List.of(ChangelogText.BULLET + "See the readme for jar names like a.jar, thanks to jee"),
                ChangelogText.lines("- See the [readme](https://x/y) for jar names like `a.jar`, thanks to **jee**", "1"));
        check("empty notes", ChangelogText.lines("", "1").isEmpty() && ChangelogText.lines(null, "1").isEmpty());
        check("only CI: nothing", ChangelogText.lines("## Changes\n- CI: x\n- ci: y\n", "1").isEmpty());
        eq("full changelog link dropped", List.of(ChangelogText.BULLET + "Fix"),
                ChangelogText.lines("- Fix\n\n**Full Changelog**: https://github.com/x/compare/a...b", "1"));
        eq("underscores in names kept", List.of(ChangelogText.BULLET + "Works with ui_utils and snake_case_names"),
                ChangelogText.lines("- works with ui_utils and snake_case_names", "1"));
    }

    private static void wrap() {
        java.util.function.ToIntFunction<String> chars = String::length;
        eq("fits", List.of("one two"), TextWrap.wrap("one two", 10, chars));
        eq("wraps at words", List.of("one two", "three"), TextWrap.wrap("one two three", 8, chars));
        String b = ChangelogText.BULLET;
        List<String> bullet = TextWrap.wrap(b + "alpha beta gamma", 10, chars);
        eq("bullet lines indent to the text", List.of(b + "alpha", "  beta", "  gamma"), bullet);
        List<String> link = TextWrap.wrap("https://github.com/81hp/minerefine-mod", 10, chars);
        check("a long word is cut, every piece fits", link.size() > 1 && link.stream().allMatch(l -> l.length() <= 10)
                && String.join("", link).equals("https://github.com/81hp/minerefine-mod"));
        eq("empty", List.of(""), TextWrap.wrap("", 10, chars));
        check("a tiny width still ends", TextWrap.wrap(b + "abc def", 1, chars).size() < 50);
        List<String> longFirst = TextWrap.wrap(b + "x".repeat(30), 12, chars);
        check("the dot never stands alone on a line", longFirst.get(0).startsWith(b + "x")
                && longFirst.stream().allMatch(l -> l.length() <= 12));
    }

    private static void state() throws Exception {
        Path dir = Files.createTempDirectory("mrh-update");
        Path file = dir.resolve("update-state.properties");
        UpdateState fresh = UpdateState.load(file);
        check("no file: nothing seen, any update allowed", fresh.last().isEmpty() && fresh.mayAttempt(v("1.8.1"), 0L));
        long now = 1_800_000_000_000L;
        fresh.lastVersion = "1.8.0";
        fresh.attempted(v("1.8.1"), now);
        check("saved", fresh.save(file));
        UpdateState back = UpdateState.load(file);
        check("read back", back.last().equals(Optional.of(v("1.8.0"))));
        check("same version not tried again at once", !back.mayAttempt(v("1.8.1"), now + 60_000L));
        check("tried again after half an hour", back.mayAttempt(v("1.8.1"), now + UpdateState.RETRY_AFTER_MS));
        check("a newer version is tried at once", back.mayAttempt(v("1.8.2"), now + 60_000L));
        check("clock set back", back.mayAttempt(v("1.8.1"), now - 60_000L));
        UpdateState tries = new UpdateState();
        for (int i = 0; i < UpdateState.MAX_ATTEMPTS; i++) {
            tries.attempted(v("1.8.1"), now + i * UpdateState.RETRY_AFTER_MS);
        }
        check("three failed tries at one version: no more closing for it",
                !tries.mayAttempt(v("1.8.1"), now + 99 * UpdateState.RETRY_AFTER_MS));
        check("a newer release starts the count again", tries.mayAttempt(v("1.8.2"), now)
                && afterAttempt(tries, v("1.8.2")) == 1);
        Files.writeString(file, "\u0000garbage=\\u12", StandardCharsets.ISO_8859_1);
        check("a broken file reads as empty", UpdateState.load(file).last().isEmpty());
    }

    private static int afterAttempt(UpdateState s, Version v) {
        s.attempted(v, 0L);
        return s.attempts;
    }

    private static void helperSwap() throws Exception {
        Path dir = Files.createTempDirectory("mrh-swap");
        Path mods = Files.createDirectories(dir.resolve("mods"));
        Path work = Files.createDirectories(dir.resolve("work"));
        Path old = Files.writeString(mods.resolve("minerefine-mod-1.7.0+26.2.jar"), "old");
        Path fresh = Files.writeString(work.resolve("minerefine-mod-1.8.0+26.2.jar.part"), "new");
        Path target = mods.resolve("minerefine-mod-1.8.0+26.2.jar");
        Path backup = work.resolve("old.jar.old");
        check("swapped", invokeSwap(old, fresh, target, backup, 1000L));
        check("only the new jar is in mods", !Files.exists(old) && "new".equals(Files.readString(target))
                && listing(mods).equals(List.of("minerefine-mod-1.8.0+26.2.jar")));
        check("nothing left behind", !Files.exists(fresh) && !Files.exists(backup));

        // A player who renamed the jar: the new one gets the release's name, the old name goes.
        Path renamed = Files.writeString(mods.resolve("minerefine.jar"), "old");
        Files.delete(target);
        fresh = Files.writeString(work.resolve("x.part"), "new");
        check("renamed jar swapped", invokeSwap(renamed, fresh, target, backup, 1000L)
                && listing(mods).equals(List.of("minerefine-mod-1.8.0+26.2.jar")));

        // The old jar held open with a lock, as a running game holds it on Windows.
        Files.delete(target);
        old = Files.writeString(mods.resolve("minerefine-mod-1.7.0+26.2.jar"), "old");
        fresh = Files.writeString(work.resolve("y.part"), "new");
        boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
        try (RandomAccessFile raf = new RandomAccessFile(old.toFile(), "rw");
             FileChannel ch = raf.getChannel(); FileLock lock = ch.lock()) {
            boolean swapped = invokeSwap(old, fresh, target, backup, 700L);
            if (windows) {
                check("locked: not swapped, old jar kept, download dropped",
                        !swapped && Files.exists(old) && !Files.exists(target) && !Files.exists(fresh));
            } else {
                // Other systems let a file in use be moved; the swap simply works there.
                check("unix: swapped even while open", swapped);
            }
        }

        // The download vanished (cleaned up by a second launch): the old jar stays.
        Path gone = work.resolve("gone.part");
        Files.deleteIfExists(target);
        if (!Files.exists(old)) {
            Files.writeString(old, "old");
        }
        check("missing download: old jar kept", !invokeSwap(old, gone, target, backup, 200L) && Files.exists(old));
    }

    private static boolean invokeSwap(Path old, Path fresh, Path target, Path backup, long retry) throws Exception {
        java.lang.reflect.Method m = UpdateHelper.class.getDeclaredMethod("swap", Path.class, Path.class, Path.class,
                Path.class, long.class);
        m.setAccessible(true);
        return (boolean) m.invoke(null, old, fresh, target, backup, retry);
    }

    private static List<String> listing(Path dir) throws Exception {
        try (var s = Files.list(dir)) {
            return s.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    private static void helperArguments() throws Exception {
        java.lang.reflect.Method quote = UpdateHelper.class.getDeclaredMethod("quote", String.class);
        quote.setAccessible(true);
        eq("path with a space", "\"C:\\\\Users\\\\Jo Smith\\\\.minecraft\"",
                quote.invoke(null, "C:\\Users\\Jo Smith\\.minecraft"));
        eq("quote inside", "\"say \\\"hi\\\"\"", quote.invoke(null, "say \"hi\""));

        java.lang.reflect.Method command = UpdateHelper.class.getDeclaredMethod("command", Properties.class);
        command.setAccessible(true);
        Properties p = new Properties();
        p.setProperty("cmd.count", "3");
        p.setProperty("cmd.0", "javaw");
        p.setProperty("cmd.1", "-cp");
        p.setProperty("cmd.2", "a;b");
        eq("command read back", List.of("javaw", "-cp", "a;b"), command.invoke(null, p));
        p.remove("cmd.1");
        eq("a gap: no relaunch at all", List.of(), command.invoke(null, p));
        eq("none", List.of(), command.invoke(null, new Properties()));

        java.lang.reflect.Method length = UpdateHelper.class.getDeclaredMethod("length", List.class);
        length.setAccessible(true);
        int shortLine = (int) length.invoke(null, List.of("javaw", "-cp", "a.jar", "Main"));
        int longLine = (int) length.invoke(null, List.of("javaw", "-cp", "x".repeat(40_000)));
        check("a normal command goes as plain arguments, a huge class path through a file",
                shortLine <= UpdateHelper.COMMAND_LINE_LIMIT && longLine > UpdateHelper.COMMAND_LINE_LIMIT);

        // The quoting round-trips through the real java launcher: an @file it reads back exactly.
        Path dir = Files.createTempDirectory("mrh-args");
        Path args = dir.resolve("a.args");
        String tricky = "C:\\Program Files\\x \"y\"\\";
        Files.writeString(args, quote.invoke(null, "-Dmrh.test=" + tricky) + "\n"
                + quote.invoke(null, "-cp") + "\n" + quote.invoke(null, System.getProperty("java.class.path")) + "\n"
                + quote.invoke(null, "minerefinehud.UpdateTests$Echo") + "\n", StandardCharsets.UTF_8);
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Process proc = new ProcessBuilder(java.toString(), "@" + args).redirectErrorStream(true).start();
        String out = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        proc.waitFor();
        eq("@file read back by java", tricky, out);
    }

    /** Started by helperArguments through an @file: prints the property it was given. */
    public static final class Echo {
        public static void main(String[] a) {
            System.out.print(System.getProperty("mrh.test"));
        }
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("  ok    " + name);
        } else {
            failed++;
            System.out.println("  FAIL  " + name);
        }
    }

    private static void eq(String name, Object expected, Object actual) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (ok) {
            passed++;
            System.out.println("  ok    " + name);
        } else {
            failed++;
            System.out.println("  FAIL  " + name + "\n        expected: " + expected + "\n        actual:   " + actual);
        }
    }
}
