package io.github.linusx1402.garrison.mixin.basemod;

import io.github.linusx1402.garrison.worldgen.RangedOffhand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Why: the base mod rolls a village guard's gear on its first tick, with the mainhand and the shield rolled
 * independently of each other, so a bow or crossbow guard could carry a shield. Right after that roll the offhand is
 * fixed by {@link RangedOffhand}.
 */
@Mixin(Guard.class)
public abstract class GuardGearMixin {
    @Inject(method = "aiStep", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Ltallestegg/guardvillagers/common/entities/Guard;getItemsFromLootTable(Lnet/minecraft/world/entity/LivingEntity;)Ljava/util/List;"))
    private void garrison$rangedOffhand(CallbackInfo ci) {
        Guard self = (Guard) (Object) this;
        if (!self.level().isClientSide()) RangedOffhand.apply(self, self.getRandom());
    }
}
