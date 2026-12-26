package io.github.linusx1402.garrison.mixin.server;

import io.github.linusx1402.garrison.ai.Allies;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A guard's spear stab never touches an ally.
 *
 * <p>Why a mixin and not an event: in {@code stabAttack} the knockback and the unseat ({@code stopRiding}) run whether
 * or not the damage is cancelled, so cancelling the damage event alone would still push and unseat an ally. Enemy
 * targets, riders included, are unaffected.
 */
@Mixin(LivingEntity.class)
abstract class LivingEntityStabMixin {
    @Inject(method = "stabAttack", at = @At("HEAD"), cancellable = true)
    private void garrison$sparesAllies(EquipmentSlot weaponSlot, Entity target, float baseDamage, boolean dealsDamage,
                                       boolean dealsKnockback, boolean dismounts, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Guard guard && Allies.isAlly(guard, target)) cir.setReturnValue(false);
    }
}
