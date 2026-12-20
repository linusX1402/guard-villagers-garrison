package io.github.linusx1402.garrison.backgroundclient.mixin;

import com.mojang.blaze3d.platform.Window;
import org.lwjgl.sdl.SDLVideo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Creates the game window so that it can never become the foreground window. */
@Mixin(Window.class)
abstract class WindowMixin {
    @Shadow
    private boolean focused;

    @ModifyArg(
            method = "createWindow",
            at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/device/GpuBackend;createWindow(Ljava/lang/String;IIJ)J"),
            index = 3)
    private long garrison$notFocusable(long flags) {
        return flags | SDLVideo.SDL_WINDOW_NOT_FOCUSABLE;
    }

    /**
     * The game assumes focus until SDL reports a loss, which never comes for a window that never had it.
     * Believing it is focused, the game would move and grab the user's mouse when a world opens.
     */
    @Inject(method = "<init>", at = @At("RETURN"))
    private void garrison$startUnfocused(CallbackInfo ci) {
        this.focused = false;
    }

    /** Fullscreen would restore the window, which can activate it, and cover the user's monitor. The game falls back to windowed. */
    @Inject(method = "applyFullscreen", at = @At("HEAD"), cancellable = true)
    private void garrison$refuseFullscreen(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(false);
    }
}
