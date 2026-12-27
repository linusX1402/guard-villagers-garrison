package io.github.linusx1402.garrison.mixin.reputation;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.linusx1402.garrison.reputation.ReputationEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.raid.Raid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla ends a won raid by awarding the win stat to each hero. We run the original call, then pay the renown with the
 * raid at hand, so its Bad Omen level counts. Nothing about the vanilla call changes.
 */
@Mixin(Raid.class)
abstract class RaidWinMixin {
    @WrapOperation(method = "tick",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;awardStat(Lnet/minecraft/resources/Identifier;)V"))
    private void garrison$payWin(ServerPlayer hero, Identifier stat, Operation<Void> original) {
        original.call(hero, stat);
        ReputationEvents.onRaidWin(hero, (Raid) (Object) this);
    }
}
