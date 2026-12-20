package io.github.linusx1402.garrison.mixin.reputation;

import io.github.linusx1402.garrison.reputation.ReputationEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ReputationEventHandler;
import net.minecraft.world.entity.ai.village.ReputationEventType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla reports trades, cures and crimes against villagers only through this method, and NeoForge has no event
 * for it. We observe the call at its head and never cancel or change it.
 */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    @Inject(method = "onReputationEvent", at = @At("HEAD"))
    private void garrison$observeReputationEvent(ReputationEventType type, Entity source, ReputationEventHandler target, CallbackInfo ci) {
        ReputationEvents.onReputationEvent((ServerLevel) (Object) this, type, source, target);
    }
}
