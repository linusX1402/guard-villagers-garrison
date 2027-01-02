package io.github.linusx1402.garrison.mixin.server;

import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A swimming guard always goes at the same pace.
 *
 * <p>Why a mixin: in {@code travelInWater} the speed follows the length of the input, which is the goal's speed
 * modifier times the move speed (roaming at 0.5 gave under 1 block per second). The horizontal part of the input is
 * turned to full length, so {@code GuardSwim} sets the pace. A guard that wants to stand still (input near zero) and
 * a rider (the mount swims) are left alone.
 */
@Mixin(LivingEntity.class)
abstract class LivingEntitySwimMixin {
    @ModifyVariable(method = "travelInWater", at = @At("HEAD"), argsOnly = true)
    private Vec3 garrison$steadySwim(Vec3 input) {
        if (!((Object) this instanceof Guard guard) || guard.isPassenger()) return input;
        // Depth Strider and Dolphin's Grace feed getSpeed() into the acceleration, a full-length input would be far too fast.
        if (guard.getAttributeValue(Attributes.WATER_MOVEMENT_EFFICIENCY) > 0
                || guard.hasEffect(MobEffects.DOLPHINS_GRACE)) return input;
        double len = Math.sqrt(input.x * input.x + input.z * input.z);
        if (len < 0.01) return input;
        return new Vec3(input.x / len, input.y, input.z / len);
    }
}
