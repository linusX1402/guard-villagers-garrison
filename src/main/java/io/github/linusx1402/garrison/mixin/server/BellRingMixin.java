package io.github.linusx1402.garrison.mixin.server;

import io.github.linusx1402.garrison.support.BellBuff;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Why: every ring (player, arrow, dispenser) ends in BellBlockEntity.onHit; the base mod's bell order is not touched. */
@Mixin(BellBlockEntity.class)
public abstract class BellRingMixin {
    @Inject(method = "onHit", at = @At("HEAD"))
    private void garrison$buffGuards(Direction clickDirection, CallbackInfo ci) {
        BellBlockEntity self = (BellBlockEntity) (Object) this;
        if (self.getLevel() instanceof ServerLevel level) BellBuff.onRing(level, self.getBlockPos());
    }
}
