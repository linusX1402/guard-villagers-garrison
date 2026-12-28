package io.github.linusx1402.garrison.gametestselect.mixin;

import io.github.linusx1402.garrison.gametestselect.GameTestSelect;
import java.util.Collection;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestBatchFactory;
import net.minecraft.gametest.framework.GameTestInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The GameTest server hands every test of a run to this method. */
@Mixin(GameTestBatchFactory.class)
abstract class GameTestBatchFactoryMixin {
    @ModifyVariable(method = "divideIntoBatches", at = @At("HEAD"), argsOnly = true)
    private static Collection<Holder.Reference<GameTestInstance>> garrison$select(Collection<Holder.Reference<GameTestInstance>> tests) {
        return GameTestSelect.select(tests);
    }
}
