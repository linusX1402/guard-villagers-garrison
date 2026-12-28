package io.github.linusx1402.garrison.mixin.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import tallestegg.guardvillagers.client.models.GuardModel;
import tallestegg.guardvillagers.client.models.GuardSteveModel;
import tallestegg.guardvillagers.client.renderer.state.GuardRenderState;

/**
 * Why: the base mod raises the weapon arm of every fighting guard to a fixed angle. That overwrites vanilla's spear pose,
 * so a charging guard held its spear up instead of lowering it at the enemy. Arms in the spear pose are left alone.
 */
@Mixin({GuardModel.class, GuardSteveModel.class})
abstract class GuardSpearPoseMixin {
    @WrapWithCondition(method = "setupAnim(Ltallestegg/guardvillagers/client/renderer/state/GuardRenderState;)V",
            at = @At(value = "INVOKE", target = "holdWeaponHigh(Lnet/minecraft/world/entity/HumanoidArm;)V"))
    private boolean garrison$keepSpearPose(@Coerce Object model, HumanoidArm arm, @Local(argsOnly = true) GuardRenderState state) {
        return state.getArmPose(arm) != HumanoidModel.ArmPose.SPEAR;
    }
}
