package io.github.linusx1402.garrison.mixin.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.linusx1402.garrison.client.orders.OrdersClient;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Escape first ends the guard mode of the orders scroll, and opens the pause menu only when there was none. There is no
 * event for this: the key event cannot be cancelled, and the screen event also fires when the window loses the focus.
 */
@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerMixin {
    @WrapWithCondition(method = "keyPress", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;pauseGame(Z)V"))
    private boolean garrison$escape(Minecraft minecraft, boolean withoutMenu, long handle, int action, KeyEvent event) {
        return withoutMenu || !OrdersClient.INSTANCE.onEscape(action != InputConstants.PRESS);
    }
}
