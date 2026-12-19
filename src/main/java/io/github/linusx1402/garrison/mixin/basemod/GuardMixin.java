package io.github.linusx1402.garrison.mixin.basemod;

import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.registry.ModAttachments;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Why: the base mod follows its "owner", which it overwrites whenever someone opens the inventory and which
 * needs Hero of the Village. While a guard follows a Garrison leader, that leader is the owner.
 */
@Mixin(Guard.class)
public abstract class GuardMixin {
    @Inject(method = "getOwner", at = @At("HEAD"), cancellable = true)
    private void garrison$leaderIsOwner(CallbackInfoReturnable<LivingEntity> cir) {
        Guard self = (Guard) (Object) this;
        // The duty attachment never reaches the client, where the base result stays.
        if (!self.hasData(ModAttachments.GUARD_DUTY) || !self.isFollowing()) return;
        GuardDuty duty = self.getData(ModAttachments.GUARD_DUTY);
        if (duty.leader().isEmpty()) return;
        cir.setReturnValue(self.level().getPlayerByUUID(duty.leader().get()));
    }
}
