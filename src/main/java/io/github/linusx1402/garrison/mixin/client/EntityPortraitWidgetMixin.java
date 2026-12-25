package io.github.linusx1402.garrison.mixin.client;

import io.github.linusx1402.garrison.client.highlight.MarkerCarrier;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Entity portraits in GUIs (inventory, creative, mount screens) build their render state here. The follow icon is for
 * the world only, so the flag set by {@link EntityRendererMixin} is cleared on the returned state. Nothing is stored
 * between calls, so nothing can stay switched on if rendering throws.
 */
@Mixin(EntityPortraitWidget.class)
abstract class EntityPortraitWidgetMixin {
    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private static void garrison$noFollowIcon(net.minecraft.world.entity.Entity entity, CallbackInfoReturnable<EntityRenderState> cir) {
        ((MarkerCarrier) cir.getReturnValue()).garrison$setFollowMarker(false);
    }
}
