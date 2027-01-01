package io.github.linusx1402.garrison.mixin.server;

import net.minecraft.world.entity.animal.equine.Horse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Lets the preview give its stand-in horse the colour and markings of the real one. */
@Mixin(Horse.class)
public interface HorseVariantAccessor {
    @Invoker("setTypeVariant")
    void garrison$setTypeVariant(int packed);
}
