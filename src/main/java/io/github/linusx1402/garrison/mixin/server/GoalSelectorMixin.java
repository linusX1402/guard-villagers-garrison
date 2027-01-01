package io.github.linusx1402.garrison.mixin.server;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.linusx1402.garrison.ai.GunnerGate;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Why: a guard on the back seat of a mount must fight without moving, and its goals are many (ours, the base mod's, other
 * mods'). One gate here, switched by {@link GunnerGate#sync}, holds back every goal that wants to move; see
 * {@link GunnerGate#allowed}. A selector that was never told is untouched.
 */
@Mixin(GoalSelector.class)
public abstract class GoalSelectorMixin implements GunnerGate.GoalSelectorGate {
    @Unique
    private boolean garrison$gunner;

    @Override
    public boolean garrison$gunner() {
        return garrison$gunner;
    }

    @Override
    public void garrison$setGunner(boolean gunner) {
        this.garrison$gunner = gunner;
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ai/goal/WrappedGoal;canUse()Z"))
    private boolean garrison$gateStart(WrappedGoal goal, Operation<Boolean> original) {
        return (!garrison$gunner || GunnerGate.allowed(goal)) && original.call(goal);
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ai/goal/WrappedGoal;canContinueToUse()Z"))
    private boolean garrison$gateContinue(WrappedGoal goal, Operation<Boolean> original) {
        return (!garrison$gunner || GunnerGate.allowed(goal)) && original.call(goal);
    }
}
