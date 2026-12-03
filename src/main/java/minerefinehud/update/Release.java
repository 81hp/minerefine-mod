package minerefinehud.update;

import java.util.List;

/**
 * One GitHub release, as much of it as the updater and the changelog need. Read from GitHub's
 * releases list by client/GitHubReleases, kept free of Gson here so the choices made from it can be
 * tested without the game.
 *
 * @param tag        "V1.8.0"
 * @param draft      drafts are never offered
 * @param prerelease nor are pre-releases
 * @param body       the release notes, markdown
 * @param assets     the uploaded jars
 */
public record Release(String tag, boolean draft, boolean prerelease, String body, List<Asset> assets) {

    /**
     * @param name   "minerefine-mod-1.8.0+26.2.jar"
     * @param url    where it downloads from
     * @param sha256 lower case hex as GitHub reports it, or empty when GitHub gave none
     * @param size   bytes
     */
    public record Asset(String name, String url, String sha256, long size) {
    }

    public Release {
        tag = tag == null ? "" : tag;
        body = body == null ? "" : body;
        assets = assets == null ? List.of() : List.copyOf(assets);
    }

    /** The tag without its leading V: the version as it is written in the jar names. */
    public String versionText() {
        String t = tag.trim();
        return t.startsWith("v") || t.startsWith("V") ? t.substring(1) : t;
    }

    /**
     * Neither a draft nor a pre-release, and tagged with a plain release number: "V1.9.0-beta"
     * not ticked as a pre-release is still one, and once installed it would read as 1.9.0 and
     * keep the real 1.9.0 from ever looking newer.
     */
    public boolean published() {
        return !draft && !prerelease && versionText().matches("[0-9]+(\\.[0-9]+){0,3}");
    }
}
