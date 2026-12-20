package io.github.linusx1402.garrison.mixin.client;

import io.github.linusx1402.garrison.client.WrappedOverlay;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla sets overlay messages (mount hint, sleep, record names) directly, with no event. We observe the call at its
 * head so our wrapped message gives way to a newer foreign one, and expose a way to clear vanilla's own message when
 * ours is shown. Nothing is cancelled or changed.
 */
@Mixin(Hud.class)
abstract class HudMixin implements WrappedOverlay.VanillaOverlay {
    @Shadow
    private int overlayMessageTime;

    @Inject(method = "setOverlayMessage", at = @At("HEAD"))
    private void garrison$observeOverlay(Component message, boolean animate, CallbackInfo ci) {
        WrappedOverlay.onForeign();
    }

    @Override
    public void garrison$clearVanillaOverlay() {
        overlayMessageTime = 0;
    }
}
