package minerefinehud.mixin;

import minerefinehud.client.MenuPoller;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets the automatic /bossindex and /stats checks read their menus without it ever opening: its packets go to
 * {@link MenuPoller} instead of the screen. Every other menu passes straight through.
 *
 * Each handler runs twice: first on the network thread, where vanilla only hands the packet to
 * the game thread, then on the game thread. Only the second call is looked at, so the poller is
 * only ever touched from the game thread.
 *
 * VERSION SENSITIVE, though these four handlers and packets are the same on 1.21.11, 26.1 and
 * 26.2. require = 0: a moved handler shows the menu once a check instead of crashing.
 */
@Mixin(ClientPacketListener.class)
public abstract class ContainerPacketMixin {

    private static boolean minerefine$onGameThread() {
        Minecraft client = Minecraft.getInstance();
        return client != null && client.isSameThread();
    }

    @Inject(method = "handleOpenScreen", at = @At("HEAD"), cancellable = true, require = 0)
    private void minerefine$openScreen(ClientboundOpenScreenPacket packet, CallbackInfo ci) {
        try {
            if (minerefine$onGameThread() && MenuPoller.onOpenScreen(packet.getContainerId(), packet.getTitle())) {
                ci.cancel();
            }
        } catch (Exception ignored) {
        }
    }

    @Inject(method = "handleContainerContent", at = @At("HEAD"), cancellable = true, require = 0)
    private void minerefine$content(ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
        try {
            if (minerefine$onGameThread() && MenuPoller.onContent(packet.containerId(), packet.stateId(), packet.items())) {
                ci.cancel();
            }
        } catch (Exception ignored) {
        }
    }

    @Inject(method = "handleContainerSetSlot", at = @At("HEAD"), cancellable = true, require = 0)
    private void minerefine$slot(ClientboundContainerSetSlotPacket packet, CallbackInfo ci) {
        try {
            if (minerefine$onGameThread()
                    && MenuPoller.onSlot(packet.getContainerId(), packet.getStateId(), packet.getSlot(), packet.getItem())) {
                ci.cancel();
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * The item on the cursor. A hidden page click can make the server send one for the hidden
     * menu (the arrow picked up, or put back); the client would put it on the player's own
     * inventory cursor instead, as a ghost item.
     */
    @Inject(method = "handleSetCursorItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void minerefine$cursor(net.minecraft.network.protocol.game.ClientboundSetCursorItemPacket packet,
                                   CallbackInfo ci) {
        try {
            if (minerefine$onGameThread() && MenuPoller.pagingHidden()) {
                ci.cancel();
            }
        } catch (Exception ignored) {
        }
    }

    @Inject(method = "handleContainerClose", at = @At("HEAD"), cancellable = true, require = 0)
    private void minerefine$close(ClientboundContainerClosePacket packet, CallbackInfo ci) {
        try {
            if (minerefine$onGameThread() && MenuPoller.onClose(packet.getContainerId())) {
                ci.cancel();
            }
        } catch (Exception ignored) {
        }
    }
}
