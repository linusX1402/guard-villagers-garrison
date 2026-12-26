package io.github.linusx1402.garrison.mixin.server;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Why: a horse turns a new rider to its previous head rotation, which is still 0 before the horse has ticked. A guard put
 * on a horse at spawn or while both are loaded from a save would so lose its facing (and keep the 0 in the next save).
 * Only then is the guard's own rotation kept; mounting a horse that already lives in the world is left to vanilla.
 */
@Mixin(AbstractHorse.class)
public abstract class AbstractHorseMixin {
    @WrapMethod(method = "addPassenger")
    private void garrison$keepGuardFacing(Entity passenger, Operation<Void> original) {
        float yRot = passenger.getYRot();
        original.call(passenger);
        if (passenger instanceof Guard && ((Entity) (Object) this).tickCount == 0) {
            passenger.setYRot(yRot);
            passenger.yRotO = yRot;
        }
    }
}
