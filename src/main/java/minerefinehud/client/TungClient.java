package minerefinehud.client;

import minerefinehud.tung.TungMode;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

/**
 * The Minecraft side of the Tung Tung Tung mode: the drum and drawing the character. What the
 * mode changes lives in {@link TungMode}.
 */
public final class TungClient {

    /** Ticks between the drum's three hits: "tung ... tung ... tung". */
    private static final int HIT_GAP = 5;
    private static final int HITS = 3;

    /** Hits still to play, and ticks until the next one. Touched on the client thread only. */
    private static int hitsLeft;
    private static int wait;

    private TungClient() {
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> TungMode.forgetBars());
    }

    /** Tung, tung, tung: three bass drum hits, a quarter second apart. A drum already going restarts. */
    public static void drum() {
        hitsLeft = HITS;
        wait = 0;
        tick();
    }

    private static void tick() {
        if (hitsLeft <= 0) {
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        hitsLeft--;
        wait = HIT_GAP - 1;
        // The last hit a little lower, so it lands like the end of the call.
        float pitch = hitsLeft == 0 ? 0.8f : 1.0f;
        try {
            Minecraft.getInstance().getSoundManager()
                    .play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASEDRUM.value(), pitch, 1.0f));
        } catch (Exception | NoSuchMethodError | NoClassDefFoundError ignored) {
            // A missing sound costs only the sound.
            hitsLeft = 0;
        }
    }

    private static final Identifier TEXTURE =
            Identifier.fromNamespaceAndPath(MinerefineHudClient.MOD_ID, "textures/gui/tung.png");

    /** Draws Tung Tung Tung Sahur into the box, the whole picture scaled to fit it. */
    public static void draw(GuiGraphicsExtractor context, TungMode.Box box) {
        context.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, box.x(), box.y(), 0f, 0f, box.width(), box.height(),
                TungMode.TEXTURE_W, TungMode.TEXTURE_H, TungMode.TEXTURE_W, TungMode.TEXTURE_H);
    }

    /** Draws it {@code height} tall with its top left corner at (x, y). */
    public static void draw(GuiGraphicsExtractor context, int x, int y, int height) {
        draw(context, new TungMode.Box(x, y, TungMode.widthFor(height), height));
    }
}
