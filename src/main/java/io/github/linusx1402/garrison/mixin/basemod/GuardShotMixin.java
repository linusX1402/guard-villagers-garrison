package io.github.linusx1402.garrison.mixin.basemod;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.rules.ShotAim;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import tallestegg.guardvillagers.common.entities.Guard;

/** Range and aim of guards with bows and crossbows; the maths is in {@link ShotAim}. */
@Mixin(Guard.class)
public abstract class GuardShotMixin {
    /**
     * Why: the base mod gives crossbow guards a fixed 8-block radius, bow guards 15. The larger of the base setting and
     * our own range applies. The config may not be loaded yet when a guard is created very early; the base value stays.
     */
    @ModifyArg(method = "registerGoals",
            at = @At(value = "INVOKE",
                    target = "Ltallestegg/guardvillagers/common/entities/Guard$RangedCrossbowAttackPassiveGoal;<init>(Ltallestegg/guardvillagers/common/entities/Guard;DF)V"),
            index = 2)
    private float garrison$crossbowRange(float baseRadius) {
        if (!GarrisonConfig.SPEC.isLoaded()) return baseRadius;
        return (float) ShotAim.effectiveCrossbowRange(baseRadius, GarrisonConfig.CROSSBOW_RANGE.get());
    }

    /**
     * Why: the base mod fires crossbows with a null target, so the bolt flies along the view vector with no drop
     * compensation. With the target set, vanilla aims at it (and {@link CrossbowShotMixin} refines that).
     */
    @ModifyArg(method = "performCrossbowAttack",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/item/CrossbowItem;performShooting(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/ItemStack;FFLnet/minecraft/world/entity/LivingEntity;)V"),
            index = 6)
    private LivingEntity garrison$crossbowTarget(LivingEntity original) {
        return original != null ? original : ((Guard) (Object) this).getTarget();
    }

    /** Why: arrows from a bow guard lead a moving target and are corrected for drop and drag. */
    @WrapOperation(method = "performRangedAttack",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/projectile/arrow/AbstractArrow;shoot(DDDFF)V"))
    private void garrison$bowAim(AbstractArrow arrow, double x, double y, double z, float power, float uncertainty,
                                 Operation<Void> original, @Local(argsOnly = true) LivingEntity target) {
        double dx = target.getX() - arrow.getX();
        double dy = target.getY(1.0 / 3.0) - arrow.getY();
        double dz = target.getZ() - arrow.getZ();
        ShotAim.Aim aim = ShotAim.solve(dx, dy, dz, target.getX() - target.xo, target.getZ() - target.zo, power, 0);
        if (aim.solved()) original.call(arrow, aim.x(), aim.y(), aim.z(), power, uncertainty);
        else original.call(arrow, x, y, z, power, uncertainty);
    }
}
