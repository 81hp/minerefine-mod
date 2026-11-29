package minerefinehud.data;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import minerefinehud.mine.MineSpots;

import java.io.InputStream;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Where the mines of the areas added after the bundled data are, shipped with the mod as
 * spots.json (read in game, November 2026). A new player standing in Sphinx Valley with a Siftite
 * pickaxe in hand was shown Siftite: with no spot known, nothing said the Sift was elsewhere until
 * every mine had been mined once.
 */
public final class BundledSpots {

    private static final String BUNDLED = "/assets/minerefine-hud/spots.json";
    private static final Type MAP = new TypeToken<Map<String, MineSpots.Spot>>() {}.getType();

    private BundledSpots() {
    }

    /** The shipped spots, or none if the file is missing or unreadable. */
    public static Map<String, MineSpots.Spot> load() {
        try (InputStream in = BundledSpots.class.getResourceAsStream(BUNDLED)) {
            if (in == null) {
                return Map.of();
            }
            Map<String, MineSpots.Spot> spots = new Gson().fromJson(
                    new String(in.readAllBytes(), StandardCharsets.UTF_8), MAP);
            return spots == null ? Map.of() : spots;
        } catch (Exception e) {
            // Without them spots are learned by mining, as before.
            return Map.of();
        }
    }
}
