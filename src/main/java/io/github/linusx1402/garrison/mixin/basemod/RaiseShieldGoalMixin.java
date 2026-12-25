package io.github.linusx1402.garrison.mixin.basemod;

import io.github.linusx1402.garrison.ai.ShieldWatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Why: the base mod keeps the shield up the whole way towards an archer and drops it between 4 and 5 blocks, which
 * is the wrong way round. Against ranged threats {@link ShieldWatch} decides (block while a shot is coming, else close
 * in); every other case keeps the base result.
 */
@Mixin(targets = "tallestegg.guardvillagers.common.entities.Guard$RaiseShieldGoal")
public abstract class RaiseShieldGoalMixin {
    @Shadow
    public Guard guard;

    @Unique
    private final ShieldWatch garrison$watch = new ShieldWatch();

    @Inject(method = "raiseShield", at = @At("HEAD"), cancellable = true)
    private void garrison$shieldAgainstShots(CallbackInfoReturnable<Boolean> cir) {
        Boolean verdict = garrison$watch.evaluate(guard);
        if (verdict != null) cir.setReturnValue(verdict);
    }
}
