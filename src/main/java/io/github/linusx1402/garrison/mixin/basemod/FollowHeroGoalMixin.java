package io.github.linusx1402.garrison.mixin.basemod;

import io.github.linusx1402.garrison.ai.Mounts;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Why: the base follow goal walks the rider only. While the guard rides its own mount, {@code MountedFollowGoal} (same
 * priority) drives the horse instead, so this goal neither starts nor continues.
 */
@Mixin(Guard.FollowHeroGoal.class)
public abstract class FollowHeroGoalMixin {
    @Shadow
    @Final
    private Guard guard;

    @Inject(method = "canUse", at = @At("HEAD"), cancellable = true)
    private void garrison$notWhileMounted(CallbackInfoReturnable<Boolean> cir) {
        if (Mounts.ridesOwnMount(guard)) cir.setReturnValue(false);
    }

    @Inject(method = "canContinueToUse", at = @At("HEAD"), cancellable = true)
    private void garrison$stopWhenMounted(CallbackInfoReturnable<Boolean> cir) {
        if (Mounts.ridesOwnMount(guard)) cir.setReturnValue(false);
    }
}
