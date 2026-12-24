package io.github.linusx1402.garrison.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.linusx1402.garrison.client.highlight.FollowMarkers;
import io.github.linusx1402.garrison.client.highlight.GuardHighlight;
import io.github.linusx1402.garrison.client.highlight.MarkerCarrier;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Client-side visuals for guards: the outline glow of {@link GuardHighlight} (vanilla derives glowing from the outline
 * colour of the render state, so setting that colour is all it takes; no team or effect is involved) and the follow icon
 * of {@link FollowMarkers}. Only render states are changed, never the entity.
 */
@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void garrison$extract(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
        int colour = GuardHighlight.outlineColor(entity.getId());
        if (colour != 0) state.outlineColor = colour;
        ((MarkerCarrier) state).garrison$setFollowMarker(FollowMarkers.shows(entity.getId()));
    }

    @Inject(method = "submit", at = @At("TAIL"))
    private void garrison$submit(EntityRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
        if (((MarkerCarrier) state).garrison$followMarker()) FollowMarkers.submit(state, pose, collector, camera);
    }
}
