package io.github.linusx1402.garrison.mixin.basemod;

import io.github.linusx1402.garrison.support.ClericRaid;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tallestegg.guardvillagers.common.entities.ai.tasks.HealGuardAndHero;
import tallestegg.guardvillagers.common.entities.ai.tasks.VillagerHelp;

/**
 * Why: the base cleric waits a whole day after its last batch of heals, in the start check and in canStillUse. In a raid
 * a 15 second gate replaces that wait. Only the cleric's heal behaviour is touched, not other VillagerHelp tasks.
 */
@Mixin(VillagerHelp.class)
public abstract class VillagerHelpMixin {
    @Inject(method = "checkIfDayHavePassedFromLastActivity", at = @At("HEAD"), cancellable = true)
    private void garrison$raidGate(LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof HealGuardAndHero && ClericRaid.active(entity)) {
            cir.setReturnValue(ClericRaid.ready(entity));
        }
    }
}
