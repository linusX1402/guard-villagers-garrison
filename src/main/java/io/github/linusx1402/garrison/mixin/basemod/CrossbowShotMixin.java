package io.github.linusx1402.garrison.mixin.basemod;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.linusx1402.garrison.rules.ShotAim;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CrossbowItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Why: vanilla aims a mob's crossbow at the target's current position with a fixed upward bias. For guards the shot is
 * replaced by one that leads a moving target and compensates drop and drag. Multishot spread is kept as a yaw offset.
 */
@Mixin(CrossbowItem.class)
public abstract class CrossbowShotMixin {
    @WrapOperation(method = "shootProjectile",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/Projectile;shoot(DDDFF)V"))
    private void garrison$guardAim(Projectile projectile, double x, double y, double z, float power, float uncertainty,
                                   Operation<Void> original,
                                   @Local(argsOnly = true, ordinal = 0) LivingEntity shooter,
                                   @Local(argsOnly = true, ordinal = 1) LivingEntity target) {
        if (!(shooter instanceof Guard) || target == null) {
            original.call(projectile, x, y, z, power, uncertainty);
            return;
        }
        double dx = target.getX() - shooter.getX();
        double dz = target.getZ() - shooter.getZ();
        double dy = target.getY(1.0 / 3.0) - projectile.getY();
        double yawOffset = Math.atan2(z, x) - Math.atan2(dz, dx);
        ShotAim.Aim aim = ShotAim.solve(dx, dy, dz, target.getX() - target.xo, target.getZ() - target.zo, power, yawOffset);
        if (aim.solved()) original.call(projectile, aim.x(), aim.y(), aim.z(), power, uncertainty);
        else original.call(projectile, x, y, z, power, uncertainty);
    }
}
