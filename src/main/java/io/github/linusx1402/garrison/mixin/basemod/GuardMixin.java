package io.github.linusx1402.garrison.mixin.basemod;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.linusx1402.garrison.ai.BlacklistTargets;
import io.github.linusx1402.garrison.ai.GuardNavigation;
import io.github.linusx1402.garrison.ai.ManagerPeace;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.registry.ModAttachments;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.EntityAttachments;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tallestegg.guardvillagers.common.entities.Guard;

@Mixin(Guard.class)
public abstract class GuardMixin {
    /**
     * Why: the base mod returns its per-pose dimensions without attachments, so after the first {@code refreshDimensions}
     * the guard's VEHICLE attachment falls back to zero and the type's {@code ridingOffset(-0.7F)} is lost: a mounted
     * guard floated about 0.7 blocks above the saddle. Every pose gets the offset back; size and eye height stay.
     */
    @ModifyReturnValue(method = "getDefaultDimensions", at = @At("RETURN"))
    private EntityDimensions garrison$keepRidingOffset(EntityDimensions dims, Pose pose) {
        return dims.withAttachments(EntityAttachments.builder().attach(EntityAttachment.VEHICLE, 0.0F, 0.7F, 0.0F));
    }

    /** Why: guards plan routes over ladders; see {@link GuardNavigation}. Runs inside the Mob constructor. */
    @Inject(method = "createNavigation", at = @At("HEAD"), cancellable = true)
    private void garrison$ladderNavigation(Level level, CallbackInfoReturnable<PathNavigation> cir) {
        cir.setReturnValue(new GuardNavigation((Guard) (Object) this, level));
    }

    /**
     * Why: the base mod follows its "owner", which it overwrites whenever someone opens the inventory and which
     * needs Hero of the Village. While a guard follows a Garrison leader, that leader is the owner.
     */
    @Inject(method = "getOwner", at = @At("HEAD"), cancellable = true)
    private void garrison$leaderIsOwner(CallbackInfoReturnable<LivingEntity> cir) {
        Guard self = (Guard) (Object) this;
        // The duty attachment never reaches the client, where the base result stays.
        if (!self.hasData(ModAttachments.GUARD_DUTY) || !self.isFollowing()) return;
        GuardDuty duty = self.getData(ModAttachments.GUARD_DUTY);
        if (duty.leader().isEmpty()) return;
        cir.setReturnValue(self.level().getPlayerByUUID(duty.leader().get()));
    }

    /**
     * Why: the base mod's inventory screen is replaced by {@code GuardScreens}. {@code openGui} first overwrites the
     * guard's owner with whoever opens it (which would hand a personal guard to a stranger) and then opens the base
     * screen; nothing of that may happen on any path, so it never runs.
     */
    @Inject(method = "openGui", at = @At("HEAD"), cancellable = true)
    private void garrison$noBaseInventory(ServerPlayer player, CallbackInfo ci) {
        ci.cancel();
    }

    /**
     * Why: the base teleport would {@code snapTo} only the rider and leave the horse behind. A mounted follower is
     * teleported with its horse by {@code MountedFollowGoal}.
     */
    @Inject(method = "tryToTeleportToOwner", at = @At("HEAD"), cancellable = true)
    private void garrison$noRiderOnlyTeleport(CallbackInfo ci) {
        Guard self = (Guard) (Object) this;
        if (Mounts.ridesOwnMount(self) || Seats.isGunner(self)) ci.cancel();
    }

    /**
     * Why: the base mod never targets a Hero of the Village or its owner. For a player on this guard's settlement blacklist
     * (rule holds: radius, PvP, survival) both refusals are skipped, in {@code canAttack} and in {@code setTarget}.
     */
    @WrapOperation(method = "canAttack", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;hasEffect(Lnet/minecraft/core/Holder;)Z"))
    private boolean garrison$canAttackHero(LivingEntity target, Holder<MobEffect> effect, Operation<Boolean> original) {
        return original.call(target, effect) && !garrison$blacklisted(target);
    }

    @WrapOperation(method = "canAttack", at = @At(value = "INVOKE", target = "Ltallestegg/guardvillagers/common/entities/Guard;isOwner(Lnet/minecraft/world/entity/LivingEntity;)Z"))
    private boolean garrison$canAttackOwner(Guard self, LivingEntity target, Operation<Boolean> original) {
        return original.call(self, target) && !garrison$blacklisted(target);
    }

    @WrapOperation(method = "setTarget", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;hasEffect(Lnet/minecraft/core/Holder;)Z"))
    private boolean garrison$setTargetHero(LivingEntity target, Holder<MobEffect> effect, Operation<Boolean> original) {
        return original.call(target, effect) && !garrison$blacklisted(target);
    }

    @WrapOperation(method = "setTarget", at = @At(value = "INVOKE", target = "Ltallestegg/guardvillagers/common/entities/Guard;isOwner(Lnet/minecraft/world/entity/LivingEntity;)Z"))
    private boolean garrison$setTargetOwner(Guard self, LivingEntity target, Operation<Boolean> original) {
        return original.call(self, target) && !garrison$blacklisted(target);
    }

    /** Why: a guard never targets a player who may command it and manage its gear, so a target ends once they get the rights. */
    @ModifyReturnValue(method = "canAttack", at = @At("RETURN"))
    private boolean garrison$managerPeace(boolean result, LivingEntity target) {
        return result && !ManagerPeace.protects((Guard) (Object) this, target);
    }

    @Unique
    private boolean garrison$blacklisted(LivingEntity target) {
        return target instanceof ServerPlayer player && BlacklistTargets.applies((Guard) (Object) this, player, false);
    }
}
