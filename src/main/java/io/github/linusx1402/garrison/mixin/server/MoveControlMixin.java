package io.github.linusx1402.garrison.mixin.server;

import io.github.linusx1402.garrison.ai.PortalAvoid;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Backing off in a fight ({@code strafe}) moves without a path, and vanilla only checks one tick ahead from the mob's
 * centre, while the body reaches a portal cell half a width earlier. A guard (or its horse) that would step into a
 * portal holds its ground instead and keeps fighting; see {@link PortalAvoid}.
 */
@Mixin(MoveControl.class)
public abstract class MoveControlMixin {
    @Shadow @Final protected Mob mob;
    @Shadow protected float strafeForwards;
    @Shadow protected float strafeRight;

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;setXxa(F)V", shift = At.Shift.AFTER), require = 1)
    private void guardvillagersgarrison$notIntoPortal(CallbackInfo ci) {
        // Cheap type checks first: this runs for every mob that strafes.
        if (!(mob instanceof tallestegg.guardvillagers.common.entities.Guard) && !(mob instanceof net.minecraft.world.entity.animal.equine.AbstractHorse)) return;
        if (!PortalAvoid.applies(mob)) return;
        if (PortalAvoid.stepsIntoPortal(mob, strafeForwards, strafeRight)) {
            mob.setZza(0.0F);
            mob.setXxa(0.0F);
        }
    }
}
