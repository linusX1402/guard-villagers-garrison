package io.github.linusx1402.garrison.mixin.basemod;

import io.github.linusx1402.garrison.store.StoreUses;
import java.util.function.Predicate;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import tallestegg.guardvillagers.common.entities.ai.tasks.ShareGossipWithGuard;

/**
 * Why: a villager with spare food throws half a stack of it to a guard, whatever villagers eat, so raw potatoes and beetroot
 * too. The items of {@link StoreUses#NEVER_GIVEN} stay with the villager; another food the villager has is thrown instead.
 */
@Mixin(ShareGossipWithGuard.class)
public abstract class ShareGossipWithGuardMixin {
    @ModifyArg(method = "tick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/villager/Villager;J)V",
            at = @At(value = "INVOKE", target = "Ltallestegg/guardvillagers/common/entities/ai/tasks/ShareGossipWithGuard;throwHalfStack(Lnet/minecraft/world/entity/npc/villager/Villager;Ljava/util/function/Predicate;Lnet/minecraft/world/entity/LivingEntity;)V"),
            index = 1)
    private Predicate<ItemStack> garrison$noRawFood(Predicate<ItemStack> food) {
        return stack -> food.test(stack) && !stack.is(StoreUses.NEVER_GIVEN);
    }
}
