package io.github.linusx1402.garrison.mixin.server;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.linusx1402.garrison.ai.Camels;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.animal.camel.Camel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Why: a camel walks, sits and panics by its Brain, which runs beside the goals and so is not switched off by a rider. While
 * a guard is in front the Brain is not ticked and the activity not updated; the rest of the AI step stays. Without a guard
 * in front (unridden, a player driving) nothing changes.
 */
@Mixin(Camel.class)
public abstract class CamelMixin {
    @Unique
    private boolean garrison$guardInFront;

    /** Noticed here rather than on mounting, so it also covers a saved pair and a passenger moving up to the front. */
    @Inject(method = "customServerAiStep", at = @At("HEAD"))
    private void garrison$takeReins(ServerLevel level, CallbackInfo ci) {
        Camel camel = (Camel) (Object) this;
        boolean guard = camel.getFirstPassenger() instanceof Guard;
        if (guard && !garrison$guardInFront) Camels.wake(camel);
        garrison$guardInFront = guard;
    }

    @WrapWithCondition(method = "customServerAiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/Brain;tick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V"))
    private boolean garrison$tickBrain(Brain<?> brain, ServerLevel level, LivingEntity camel) {
        return !garrison$guardInFront;
    }

    @WrapWithCondition(method = "customServerAiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/animal/camel/CamelAi;updateActivity(Lnet/minecraft/world/entity/animal/camel/Camel;)V"))
    private boolean garrison$updateActivity(Camel camel) {
        return !garrison$guardInFront;
    }
}
