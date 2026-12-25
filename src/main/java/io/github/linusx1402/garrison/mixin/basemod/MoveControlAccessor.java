package io.github.linusx1402.garrison.mixin.basemod;

import net.minecraft.world.entity.ai.control.MoveControl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Why: {@code MoveControl.strafe} resets the speed modifier to 0.25, so a guard that backs off while facing its enemy
 * crawled; the spear guard sets the modifier again after strafing.
 */
@Mixin(MoveControl.class)
public interface MoveControlAccessor {
    @Accessor("speedModifier")
    void garrison$setSpeedModifier(double value);
}
