package io.github.linusx1402.garrison.mixin.client;

import io.github.linusx1402.garrison.client.highlight.MarkerCarrier;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Carries the follow-icon flag from extracting the render state to drawing it. */
@Mixin(EntityRenderState.class)
abstract class EntityRenderStateMixin implements MarkerCarrier {
    @Unique
    private boolean garrison$followMarker;

    @Override
    public boolean garrison$followMarker() {
        return garrison$followMarker;
    }

    @Override
    public void garrison$setFollowMarker(boolean on) {
        garrison$followMarker = on;
    }
}
