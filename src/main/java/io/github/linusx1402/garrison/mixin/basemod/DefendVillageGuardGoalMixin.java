package io.github.linusx1402.garrison.mixin.basemod;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Why: this base goal picks a player with a bad villager reputation, never asks {@code canAttack} and never forgets them. For
 * a player the guard must not attack ({@code ManagerPeace}) it would start and stop forever, hold the target flag and keep
 * the guard from fighting monsters.
 */
@Mixin(Guard.DefendVillageGuardGoal.class)
public abstract class DefendVillageGuardGoalMixin {
    @Shadow
    @Final
    private Guard guard;

    @Shadow
    private LivingEntity villageAggressorTarget;

    @ModifyReturnValue(method = "canUse", at = @At("RETURN"))
    private boolean garrison$onlyAttackable(boolean original) {
        if (!original || villageAggressorTarget == null || guard.canAttack(villageAggressorTarget)) return original;
        villageAggressorTarget = null;
        return false;
    }
}
