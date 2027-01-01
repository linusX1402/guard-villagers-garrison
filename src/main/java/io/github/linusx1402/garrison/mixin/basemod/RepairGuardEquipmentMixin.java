package io.github.linusx1402.garrison.mixin.basemod;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.linusx1402.garrison.support.SmithRepair;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tallestegg.guardvillagers.GuardDataAttachments;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.common.entities.ai.tasks.RepairGuardEquipment;

/**
 * Why: a smith visit restored only 0-4 durability points per item, armourers repaired weapons instead of armour (the base
 * compares a Component with a key), and the smith was blocked for a whole day after one guard.
 * Base flow: start = a guard nearby with a worn item at or below half durability; tick = repairGuardEquipment 3 times (walk to the
 * guard, repair when within 2 blocks); stop = after the third tick remember the time (blocks the smith for 24000 ticks).
 * Now: the first tick within 2 blocks repairs by the smith level's share ({@link SmithRepair}); the block only applies once the smith
 * helped its daily number of guards; a guard helped last is skipped while another one needs help.
 */
@Mixin(RepairGuardEquipment.class)
public abstract class RepairGuardEquipmentMixin {
    @Shadow
    private Guard guard;

    @Shadow
    private static boolean isHumanoidArmor(ItemStack stack) {
        throw new AssertionError();
    }

    /** Free until the daily number is reached, then blocked for the rest of the day. */
    @Inject(method = "timeToCheck", at = @At("HEAD"), cancellable = true)
    private void garrison$dailyGate(LivingEntity smith, CallbackInfoReturnable<Long> cir) {
        cir.setReturnValue(SmithRepair.gate(smith, 0L));
    }

    /** A visit that was cut short (the guard walked off, the smith panicked) leaves its tick count behind: each visit starts at 0. */
    @Inject(method = "start(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/villager/Villager;J)V", at = @At("HEAD"))
    private void garrison$freshVisit(ServerLevel level, Villager smith, long gameTime, CallbackInfo ci) {
        smith.setData(GuardDataAttachments.TIMES_REPAIRED_GUARD.get(), 0);
    }

    /** Replaces the repair: walk to the guard as before, repair once on the first tick within 2 blocks. */
    @Inject(method = "repairGuardEquipment", at = @At("HEAD"), cancellable = true)
    private void garrison$repair(Villager smith, CallbackInfo ci) {
        ci.cancel();
        BehaviorUtils.setWalkAndLookTargetMemories(smith, guard, 0.5F, 0);
        if (smith.distanceTo(guard) > 2.0) return;
        int visits = smith.getData(GuardDataAttachments.TIMES_REPAIRED_GUARD.get());
        smith.setData(GuardDataAttachments.TIMES_REPAIRED_GUARD.get(), visits + 1);
        if (visits > 0) return; // the later ticks of the same visit only count, as in the base mod
        if (smith.getVillagerData().profession().is(VillagerProfession.ARMORER)) {
            SmithRepair.visit(smith, guard, 0, 3, RepairGuardEquipmentMixin::isHumanoidArmor);
        } else {
            SmithRepair.visit(smith, guard, 4, 5, stack -> true);
        }
    }

    /** A guard that was helped last is not chosen again while another guard nearby needs help. */
    @WrapOperation(method = "checkExtraStartConditions(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/villager/Villager;)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;isAlive()Z"))
    private boolean garrison$takeTurns(LivingEntity entity, Operation<Boolean> original, @Local(argsOnly = true) Villager smith) {
        boolean alive = original.call(entity);
        if (!alive || !(entity instanceof Guard g)) return alive;
        List<LivingEntity> near = smith.getBrain().getMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES).orElse(List.of());
        boolean armourer = smith.getVillagerData().profession().is(VillagerProfession.ARMORER);
        boolean other = near.stream().anyMatch(e -> e != g && e.isAlive() && !e.isInvisible() && e instanceof Guard o && needs(o, armourer));
        return !SmithRepair.skipRepeat(smith, g, other);
    }

    private static boolean needs(Guard g, boolean armourer) {
        for (int slot = armourer ? 0 : 4; slot <= (armourer ? 3 : 5); slot++) {
            ItemStack s = g.guardInventory.getItem(slot);
            if (SmithRepair.needsRepair(s) && (!armourer || isHumanoidArmor(s))) return true;
        }
        return false;
    }
}
