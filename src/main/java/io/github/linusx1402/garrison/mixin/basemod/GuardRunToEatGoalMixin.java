package io.github.linusx1402.garrison.mixin.basemod;

import io.github.linusx1402.garrison.ai.RetreatState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Why: this base goal starts for a hurt guard with food in its off hand as soon as it has a target, and drops that target.
 * A cornered guard would stop fighting the enemy in front of it. A retreat decides itself when the guard runs and eats.
 */
@Mixin(Guard.GuardRunToEatGoal.class)
public abstract class GuardRunToEatGoalMixin {
    @Shadow
    @Final
    private Guard guard;

    @Inject(method = "canUse", at = @At("HEAD"), cancellable = true)
    private void garrison$notWhileRetreating(CallbackInfoReturnable<Boolean> cir) {
        if (RetreatState.isRetreating(guard)) cir.setReturnValue(false);
    }
}
