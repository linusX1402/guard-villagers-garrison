package io.github.linusx1402.garrison.mixin.basemod;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.linusx1402.garrison.support.ClericRaid;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tallestegg.guardvillagers.common.entities.ai.tasks.HealGuardAndHero;

/**
 * Why: a raid heal must not use up the cleric's 3 heals per day, must not be capped by them, and must be paced.
 * Base flow: start = target hurt within 4 blocks + day gate; canStillUse = target + day gate + count below max;
 * tick = throwPotion (count + 1); stop = if count at max, remember the time and reset the count.
 * In a raid: the limit reads become unlimited, the count stays as it was, and the heal time is recorded for the gate.
 */
@Mixin(HealGuardAndHero.class)
public abstract class HealGuardAndHeroMixin {
    private static final String CAN_STILL_USE = "canStillUse(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/villager/Villager;J)Z";
    private static final String STOP = "stop(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/villager/Villager;J)V";
    private static final String LIMIT = "Lnet/neoforged/neoforge/common/ModConfigSpec$IntValue;get()Ljava/lang/Object;";

    @WrapOperation(method = CAN_STILL_USE, at = @At(value = "INVOKE", target = LIMIT))
    private Object garrison$limitInCanStillUse(ModConfigSpec.IntValue value, Operation<Object> original,
                                               @Local(argsOnly = true) Villager cleric) {
        return ClericRaid.limit(cleric, (Integer) original.call(value));
    }

    /** With no limit in a raid the day reset (count to 0, time stamp) never fires for raid heals. */
    @WrapOperation(method = STOP, at = @At(value = "INVOKE", target = LIMIT))
    private Object garrison$limitInStop(ModConfigSpec.IntValue value, Operation<Object> original,
                                        @Local(argsOnly = true) Villager cleric) {
        return ClericRaid.limit(cleric, (Integer) original.call(value));
    }

    /** The second argument of throwPotion is the throwing cleric. */
    @Inject(method = "throwPotion", at = @At("HEAD"))
    private void garrison$recordRaidHeal(net.minecraft.server.level.ServerLevel level, LivingEntity cleric, CallbackInfo ci) {
        if (ClericRaid.active(cleric)) ClericRaid.recordHeal(cleric);
    }

    /** The only setData in throwPotion is the count + 1; in a raid it is skipped, so the daily 3 stay untouched. */
    @WrapOperation(method = "throwPotion", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setData(Lnet/neoforged/neoforge/attachment/AttachmentType;Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object garrison$keepDailyCount(LivingEntity self, AttachmentType<Object> type, Object value,
                                           Operation<Object> original) {
        if (ClericRaid.active(self)) return self.getData(type);
        return original.call(self, type, value);
    }
}
