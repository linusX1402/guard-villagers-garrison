package io.github.linusx1402.garrison.mixin.basemod;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.linusx1402.garrison.ai.GuardDuties;
import io.github.linusx1402.garrison.command.Gates;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tallestegg.guardvillagers.GuardVillagers;
import tallestegg.guardvillagers.HandlerEvents;
import tallestegg.guardvillagers.common.entities.Guard;

/** Why: the base mod stores no recruiter, and its bell toggles every guard nearby, whoever owns it. */
@Mixin(HandlerEvents.class)
public abstract class HandlerEventsMixin {
    /** The villager is converted; remember the converting player as commander before the guard enters the world. */
    @Inject(method = "convertVillager", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private static void garrison$recordRecruiter(net.minecraft.world.entity.LivingEntity entity, Player player,
                                                 CallbackInfo ci, @Local Guard guard) {
        if (player instanceof ServerPlayer) {
            GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
            GuardDuties.set(guard, duty.withCommander(Optional.of(player.getUUID())));
        }
    }

    /**
     * The bell loop asks {@code canFollow} once per guard. Both overloads of onEntityInteract share a name, so the
     * descriptor is spelled out. The client keeps the original answer.
     */
    @WrapOperation(
            method = "onEntityInteract(Lnet/neoforged/neoforge/event/entity/player/PlayerInteractEvent$RightClickBlock;)V",
            at = @At(value = "INVOKE", target = "Ltallestegg/guardvillagers/GuardVillagers;canFollow(Lnet/minecraft/world/entity/player/Player;)Z"))
    private static boolean garrison$bellGate(Player player, Operation<Boolean> original, @Local Guard guard) {
        boolean base = original.call(player);
        if (player.level().isClientSide()) return base;
        return Gates.bellMayFollow(player, guard, base);
    }
}
